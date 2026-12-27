package com.creuzerm.thermalbanner.bluetooth

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothSocket
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.creuzerm.thermalbanner.protocol.DriverRegistry
import com.creuzerm.thermalbanner.protocol.FlowControlSignal
import com.creuzerm.thermalbanner.protocol.M832Protocol
import com.creuzerm.thermalbanner.protocol.PhomemoM832Driver
import com.creuzerm.thermalbanner.protocol.ProtocolFamily
import com.creuzerm.thermalbanner.protocol.ThermalProtocolDriver
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.min

enum class TransportMode(val displayName: String) {
    AUTO("Auto (SPP -> BLE)"),
    CLASSIC_SPP("Bluetooth Classic (SPP)"),
    BLE_GATT("Bluetooth Low Energy (BLE)"),
    USB_OTG("USB-C OTG Cable")
}

data class BtDeviceItem(
    val name: String,
    val address: String,
    val isPaired: Boolean,
    val detectedProtocol: ProtocolFamily? = null
) {
    val isLikelyPrinter: Boolean get() = detectedProtocol != null
}

data class ActiveBtSessionInfo(
    val macAddress: String,
    val deviceName: String,
    val linkType: String,
    val idleTimeoutSec: Int
)

class ThermalBluetoothTransport(private val context: Context) {

    companion object {
        val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
        private val CCCD_UUID: UUID = UUID.fromString("00002902-0000-1000-8000-00805F9B34FB")

        fun requiredPermissions(): Array<String> {
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                buildList {
                    add(Manifest.permission.BLUETOOTH_CONNECT)
                    add(Manifest.permission.BLUETOOTH_SCAN)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        add(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }.toTypedArray()
            } else {
                arrayOf(
                    Manifest.permission.BLUETOOTH,
                    Manifest.permission.BLUETOOTH_ADMIN,
                    Manifest.permission.ACCESS_FINE_LOCATION
                )
            }
        }
    }

    private class BleSessionState(
        val onDisconnected: (BleSessionState) -> Unit
    ) {
        val alive = AtomicBoolean(true)
        val writeDeferred = AtomicReference<CompletableDeferred<Int>?>(null)
        val rxHandler = AtomicReference<((ByteArray) -> Unit)?>(null)
        val logHandler = AtomicReference<((String) -> Unit)?>(null)
    }

    private sealed class HeldSession {
        abstract val macAddress: String
        abstract val deviceName: String
        abstract val linkType: String
        abstract val alive: AtomicBoolean

        /** When the printer should have printed all it was sent, on the [System.nanoTime] clock. */
        @Volatile
        var drainedAtNanos: Long = System.nanoTime()
        abstract fun close()

        class Spp(
            override val macAddress: String,
            override val deviceName: String,
            val socket: BluetoothSocket,
            val readerJob: Job,
            val rxHandler: AtomicReference<((ByteArray) -> Unit)?>,
            val logHandler: AtomicReference<((String) -> Unit)?>,
            override val alive: AtomicBoolean
        ) : HeldSession() {
            override val linkType: String = "Classic SPP"

            override fun close() {
                alive.set(false)
                rxHandler.set(null)
                logHandler.set(null)
                readerJob.cancel()
                runCatching { socket.close() }
            }
        }

        class Ble(
            override val macAddress: String,
            override val deviceName: String,
            val gatt: BluetoothGatt,
            val targetChar: BluetoothGattCharacteristic,
            val writeType: Int,
            val maxPayload: Int,
            val preferredHintsKey: String,
            val state: BleSessionState
        ) : HeldSession() {
            override val linkType: String = "BLE GATT"
            override val alive: AtomicBoolean get() = state.alive

            @SuppressLint("MissingPermission")
            override fun close() {
                state.alive.set(false)
                state.rxHandler.set(null)
                state.logHandler.set(null)
                state.writeDeferred.getAndSet(null)
                    ?.takeIf { !it.isCompleted }
                    ?.completeExceptionally(IOException("BLE session closed"))
                runCatching { gatt.disconnect() }
                runCatching { gatt.close() }
            }
        }
    }

    private class StreamRxCoordinator(
        private val driver: ThermalProtocolDriver?,
        private val onFlowPauseChanged: ((Boolean) -> Unit)?,
        private val onLog: (String) -> Unit
    ) {
        private val postStreamRx = ByteArrayOutputStream()
        private val acceptingFenceRx = AtomicBoolean(false)
        private val flowPaused = AtomicBoolean(false)
        private val resumeDeferred = AtomicReference<CompletableDeferred<Unit>?>(null)

        fun onRx(bytes: ByteArray) {
            if (acceptingFenceRx.get()) {
                synchronized(postStreamRx) { postStreamRx.write(bytes) }
            }
            when (driver?.parseFlowControlSignal(bytes)) {
                FlowControlSignal.PAUSE -> {
                    if (flowPaused.compareAndSet(false, true)) {
                        resumeDeferred.set(CompletableDeferred())
                        onFlowPauseChanged?.invoke(true)
                        onLog("Printer signaled flow-control PAUSE (buffer full / cooling)...")
                    }
                }
                FlowControlSignal.RESUME -> {
                    if (flowPaused.compareAndSet(true, false)) {
                        resumeDeferred.getAndSet(null)?.complete(Unit)
                        onFlowPauseChanged?.invoke(false)
                        onLog("Printer signaled flow-control RESUME.")
                    }
                }
                null -> Unit
            }
        }

        suspend fun awaitIfPaused() {
            while (flowPaused.get()) {
                currentCoroutineContext().ensureActive()
                val waiter = resumeDeferred.get() ?: break
                val resumed = withTimeoutOrNull(BluetoothDrainPolicy.MAX_FLOW_PAUSE_MS) { waiter.await() }
                if (resumed == null) {
                    if (flowPaused.compareAndSet(true, false)) {
                        resumeDeferred.set(null)
                        onFlowPauseChanged?.invoke(false)
                        onLog("Flow-control pause timed out after 15s; resuming stream.")
                    }
                    break
                }
            }
        }

        fun beginFenceCapture() {
            synchronized(postStreamRx) { postStreamRx.reset() }
            acceptingFenceRx.set(true)
        }

        fun isFenceConfirmed(): Boolean {
            val snapshot = synchronized(postStreamRx) { postStreamRx.toByteArray() }
            return driver?.isCompletionFenceReply(snapshot) == true
        }

        fun isFlowPaused(): Boolean = flowPaused.get()

        fun clearPauseIfNeeded() {
            if (flowPaused.compareAndSet(true, false)) {
                resumeDeferred.getAndSet(null)?.complete(Unit)
                onFlowPauseChanged?.invoke(false)
            }
        }
    }

    private val bluetoothManager: BluetoothManager? =
        context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager

    private val adapter: BluetoothAdapter?
        get() = bluetoothManager?.adapter

    private val sessionScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val heldSessions = ConcurrentHashMap<String, HeldSession>()
    private val idleDisconnectJobs = ConcurrentHashMap<String, Job>()
    private val _activeSessions = MutableStateFlow<Map<String, ActiveBtSessionInfo>>(emptyMap())
    val activeSessions: StateFlow<Map<String, ActiveBtSessionInfo>> = _activeSessions.asStateFlow()

    fun disconnect(macAddress: String) {
        idleDisconnectJobs.remove(macAddress)?.cancel()
        val session = heldSessions.remove(macAddress)
        _activeSessions.update { it - macAddress }
        session?.close()
    }

    fun disconnectAll() {
        val keys = (heldSessions.keys + idleDisconnectJobs.keys + _activeSessions.value.keys).toSet()
        for (mac in keys) {
            disconnect(mac)
        }
    }

    /** How long the printers on held links may still be printing what they were sent. */
    fun heldDrainRemainingMs(): Long =
        heldSessions.values.maxOfOrNull { (it.drainedAtNanos - System.nanoTime()) / 1_000_000L }?.coerceAtLeast(0L) ?: 0L

    private fun cancelIdleTimer(macAddress: String) {
        idleDisconnectJobs.remove(macAddress)?.cancel()
    }

    private fun evictAndClose(session: HeldSession) {
        if (heldSessions.remove(session.macAddress, session)) {
            idleDisconnectJobs.remove(session.macAddress)?.cancel()
            _activeSessions.update { it - session.macAddress }
        }
        session.close()
    }

    private fun scheduleIdleDisconnect(session: HeldSession, holdSeconds: Int) {
        val safeHoldSec = holdSeconds.coerceAtLeast(1)
        cancelIdleTimer(session.macAddress)
        val previous = heldSessions.put(session.macAddress, session)
        if (previous != null && previous !== session) {
            previous.close()
        }
        _activeSessions.update {
            it + (
                session.macAddress to ActiveBtSessionInfo(
                    macAddress = session.macAddress,
                    deviceName = session.deviceName,
                    linkType = session.linkType,
                    idleTimeoutSec = safeHoldSec
                )
            )
        }
        val job = sessionScope.launch {
            delay(safeHoldSec * 1000L)
            if (heldSessions.remove(session.macAddress, session)) {
                idleDisconnectJobs.remove(session.macAddress)
                _activeSessions.update { it - session.macAddress }
                session.close()
            }
        }
        idleDisconnectJobs[session.macAddress] = job
    }

    private fun isSessionCompatible(
        session: HeldSession,
        transportMode: TransportMode,
        hintsKey: String
    ): Boolean {
        if (!session.alive.get()) return false
        return when (session) {
            is HeldSession.Spp ->
                session.socket.isConnected && transportMode != TransportMode.BLE_GATT
            is HeldSession.Ble ->
                transportMode != TransportMode.CLASSIC_SPP && session.preferredHintsKey == hintsKey
        }
    }

    fun hasConnectPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH) ==
                PackageManager.PERMISSION_GRANTED
        }
    }

    fun hasScanPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_SCAN) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED
        }
    }

    fun isBluetoothEnabled(): Boolean = adapter?.isEnabled == true

    @SuppressLint("MissingPermission")
    fun getPairedDevices(): List<BtDeviceItem> {
        val btAdapter = adapter ?: return emptyList()
        if (!hasConnectPermission()) return emptyList()
        return btAdapter.bondedDevices
            .orEmpty()
            .map { device ->
                val name = runCatching { device.name }.getOrNull().orEmpty().ifBlank { "Unnamed Device" }
                BtDeviceItem(
                    name = name,
                    address = device.address,
                    isPaired = true,
                    detectedProtocol = DriverRegistry.detectProtocolForBluetoothName(name)
                )
            }
            .sortedWith(compareByDescending<BtDeviceItem> { it.isLikelyPrinter }.thenBy { it.name })
    }

    @SuppressLint("MissingPermission")
    fun scanDevices(durationMs: Long = 8000L): Flow<BtDeviceItem> = callbackFlow {
        val btAdapter = adapter
        if (btAdapter == null || !btAdapter.isEnabled || !hasScanPermission() || !hasConnectPermission()) {
            close()
            return@callbackFlow
        }

        val seen = mutableSetOf<String>()
        getPairedDevices().forEach { item ->
            seen.add(item.address)
            trySend(item)
        }

        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                if (intent?.action != BluetoothDevice.ACTION_FOUND) return
                val device: BluetoothDevice? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                }
                if (device != null && seen.add(device.address)) {
                    val name = runCatching { device.name }.getOrNull().orEmpty().ifBlank { "BT Device" }
                    trySend(
                        BtDeviceItem(
                            name = name,
                            address = device.address,
                            isPaired = device.bondState == BluetoothDevice.BOND_BONDED,
                            detectedProtocol = DriverRegistry.detectProtocolForBluetoothName(name)
                        )
                    )
                }
            }
        }

        val bleScanner = btAdapter.bluetoothLeScanner
        val leCallback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val device = result.device ?: return
                if (seen.add(device.address)) {
                    val name = result.scanRecord?.deviceName
                        ?: runCatching { device.name }.getOrNull()
                        ?: "BLE Device"
                    trySend(
                        BtDeviceItem(
                            name = name,
                            address = device.address,
                            isPaired = device.bondState == BluetoothDevice.BOND_BONDED,
                            detectedProtocol = DriverRegistry.detectProtocolForBluetoothName(name)
                        )
                    )
                }
            }
        }

        val filter = IntentFilter(BluetoothDevice.ACTION_FOUND)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
        } else {
            context.registerReceiver(receiver, filter)
        }

        runCatching {
            if (btAdapter.isDiscovering) btAdapter.cancelDiscovery()
            btAdapter.startDiscovery()
        }
        runCatching {
            bleScanner?.startScan(
                null,
                ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(),
                leCallback
            )
        }

        val timeoutJob = launch {
            delay(durationMs)
            close()
        }

        awaitClose {
            timeoutJob.cancel()
            runCatching { context.unregisterReceiver(receiver) }
            runCatching { if (btAdapter.isDiscovering) btAdapter.cancelDiscovery() }
            runCatching { bleScanner?.stopScan(leCallback) }
        }
    }

    @SuppressLint("MissingPermission")
    suspend fun queryStatus(
        macAddress: String,
        transportMode: TransportMode,
        driver: ThermalProtocolDriver = PhomemoM832Driver,
        preferredBleCharHints: List<String> = driver.family.defaultBleCharHints,
        onLog: (String) -> Unit
    ): M832Protocol.PrinterHardwareStatus = withContext(Dispatchers.IO) {
        val rx = ByteArrayOutputStream()
        val queryBytes = driver.buildStatusQuerySequence()
            ?: return@withContext M832Protocol.PrinterHardwareStatus(null, null, null, null, "(status query not supported)")
        val btAdapter = adapter ?: throw IOException("Bluetooth adapter not available")
        if (!btAdapter.isEnabled) throw IOException("Bluetooth is turned off")
        if (!hasConnectPermission()) throw SecurityException("Missing BLUETOOTH_CONNECT permission")

        cancelIdleTimer(macAddress)
        val hintsKey = preferredBleCharHints.joinToString(",") { it.lowercase() }
        val existing = heldSessions[macAddress]
        if (existing != null && isSessionCompatible(existing, transportMode, hintsKey)) {
            val prevTimeoutSec = _activeSessions.value[macAddress]?.idleTimeoutSec ?: 180
            try {
                when (existing) {
                    is HeldSession.Spp -> {
                        existing.logHandler.set(onLog)
                        existing.rxHandler.set { bytes -> synchronized(rx) { rx.write(bytes) } }
                        onLog("Reusing held Classic SPP link for status query...")
                        val out = existing.socket.outputStream
                        out.write(queryBytes)
                        out.flush()
                        delay(2200L)
                        existing.rxHandler.set(null)
                        existing.logHandler.set(null)
                    }
                    is HeldSession.Ble -> {
                        existing.state.logHandler.set(onLog)
                        existing.state.rxHandler.set { bytes -> synchronized(rx) { rx.write(bytes) } }
                        onLog("Reusing held BLE GATT link for status query...")
                        writeBleBytes(existing, queryBytes, 4L) {}
                        delay(2000L)
                        existing.state.rxHandler.set(null)
                        existing.state.logHandler.set(null)
                    }
                }
                if (existing.alive.get()) {
                    scheduleIdleDisconnect(existing, prevTimeoutSec)
                } else {
                    evictAndClose(existing)
                }
            } catch (t: Throwable) {
                evictAndClose(existing)
                throw t
            }
            val raw = synchronized(rx) { rx.toByteArray() }
            val parsed = driver.parseStatusResponse(raw)
            onLog("Status reply: ${parsed.rawHex}")
            return@withContext parsed
        } else if (existing != null) {
            evictAndClose(existing)
        }

        val device = btAdapter.getRemoteDevice(macAddress)
        val deviceLabel = runCatching { device.name }.getOrNull().orEmpty().ifBlank { macAddress }
        if (hasScanPermission()) {
            runCatching { if (btAdapter.isDiscovering) btAdapter.cancelDiscovery() }
        }

        val useSppFirst = transportMode == TransportMode.CLASSIC_SPP ||
            transportMode == TransportMode.AUTO ||
            transportMode == TransportMode.USB_OTG
        val socket = if (useSppFirst) runCatching { connectSppSocket(device, onLog) }.getOrNull() else null

        if (socket != null) {
            val session = createSppSession(macAddress, deviceLabel, socket)
            try {
                session.logHandler.set(onLog)
                session.rxHandler.set { bytes -> synchronized(rx) { rx.write(bytes) } }
                val out = session.socket.outputStream
                out.write(queryBytes)
                out.flush()
                delay(2200L)
            } finally {
                session.close()
            }
        } else {
            val bleSession = openBleSession(macAddress, deviceLabel, device, preferredBleCharHints, hintsKey, onLog)
            try {
                bleSession.state.logHandler.set(onLog)
                bleSession.state.rxHandler.set { bytes -> synchronized(rx) { rx.write(bytes) } }
                writeBleBytes(bleSession, queryBytes, 4L) {}
                delay(2000L)
            } finally {
                bleSession.close()
            }
        }

        val raw = synchronized(rx) { rx.toByteArray() }
        val parsed = driver.parseStatusResponse(raw)
        onLog("Status reply: ${parsed.rawHex}")
        parsed
    }

    /**
     * Connects to [macAddress] using [transportMode] (or reuses a compatible held session) and streams
     * chunks produced by [produceStream] with optional flow control, completion fence probing,
     * dynamic length-scaled drain, and persistent idle-timeout session holding.
     */
    @SuppressLint("MissingPermission")
    suspend fun sendStream(
        macAddress: String,
        transportMode: TransportMode,
        totalEstimatedBytes: Long,
        chunkBytes: Int = 512,
        pacingDelayMs: Long = 4L,
        drainSeconds: Int = 8,
        preferredBleCharHints: List<String> = listOf("ff02", "ae01"),
        driver: ThermalProtocolDriver? = null,
        paperLengthMm: Float = 0f,
        autoDynamicDrain: Boolean = true,
        estimatedSpeedMmPerSec: Int = 15,
        keepConnected: Boolean = false,
        idleDisconnectMinutes: Int = 3,
        enableCompletionFence: Boolean = true,
        skipDrainSignal: CompletableDeferred<Unit>? = null,
        onFlowPauseChanged: ((Boolean) -> Unit)? = null,
        onDrainStatus: ((DrainStatusUpdate) -> Unit)? = null,
        onProgress: (bytesSent: Long, totalBytes: Long, kbPerSec: Float) -> Unit,
        onLog: (String) -> Unit,
        produceStream: suspend (writeChunk: suspend (ByteArray) -> Unit) -> Unit
    ) = withContext(Dispatchers.IO) {
        val btAdapter = adapter ?: throw IOException("Bluetooth adapter not available")
        if (!btAdapter.isEnabled) throw IOException("Bluetooth is turned off")
        if (!hasConnectPermission()) throw SecurityException("Missing BLUETOOTH_CONNECT permission")

        val device = btAdapter.getRemoteDevice(macAddress)
        val deviceLabel = runCatching { device.name }.getOrNull().orEmpty().ifBlank { macAddress }
        val hintsKey = preferredBleCharHints.joinToString(",") { it.lowercase() }

        if (hasScanPermission()) {
            runCatching { if (btAdapter.isDiscovering) btAdapter.cancelDiscovery() }
        }

        cancelIdleTimer(macAddress)

        val existing = heldSessions[macAddress]
        if (existing != null && !isSessionCompatible(existing, transportMode, hintsKey)) {
            evictAndClose(existing)
        }

        val reusable = heldSessions[macAddress]?.takeIf { isSessionCompatible(it, transportMode, hintsKey) }
        if (reusable != null) {
            val bytesSentRef = AtomicLong(0L)
            try {
                onLog("Reusing active ${reusable.linkType} session on $deviceLabel ($macAddress)...")
                streamOnSession(
                    session = reusable,
                    totalEstimatedBytes = totalEstimatedBytes,
                    chunkBytes = chunkBytes,
                    pacingDelayMs = pacingDelayMs,
                    drainSeconds = drainSeconds,
                    driver = driver,
                    paperLengthMm = paperLengthMm,
                    autoDynamicDrain = autoDynamicDrain,
                    estimatedSpeedMmPerSec = estimatedSpeedMmPerSec,
                    keepConnected = keepConnected,
                    idleDisconnectMinutes = idleDisconnectMinutes,
                    enableCompletionFence = enableCompletionFence,
                    skipDrainSignal = skipDrainSignal,
                    onFlowPauseChanged = onFlowPauseChanged,
                    onDrainStatus = onDrainStatus,
                    bytesSentRef = bytesSentRef,
                    onProgress = onProgress,
                    onLog = onLog,
                    produceStream = produceStream
                )
                return@withContext
            } catch (io: IOException) {
                evictAndClose(reusable)
                if (bytesSentRef.get() > 0L) {
                    throw io
                }
                onLog("Held Bluetooth link was closed by printer; reconnecting...")
            }
        }

        val fresh = openSessionForMode(
            macAddress = macAddress,
            deviceLabel = deviceLabel,
            device = device,
            transportMode = transportMode,
            preferredBleCharHints = preferredBleCharHints,
            hintsKey = hintsKey,
            onLog = onLog
        )
        streamOnSession(
            session = fresh,
            totalEstimatedBytes = totalEstimatedBytes,
            chunkBytes = chunkBytes,
            pacingDelayMs = pacingDelayMs,
            drainSeconds = drainSeconds,
            driver = driver,
            paperLengthMm = paperLengthMm,
            autoDynamicDrain = autoDynamicDrain,
            estimatedSpeedMmPerSec = estimatedSpeedMmPerSec,
            keepConnected = keepConnected,
            idleDisconnectMinutes = idleDisconnectMinutes,
            enableCompletionFence = enableCompletionFence,
            skipDrainSignal = skipDrainSignal,
            onFlowPauseChanged = onFlowPauseChanged,
            onDrainStatus = onDrainStatus,
            bytesSentRef = AtomicLong(0L),
            onProgress = onProgress,
            onLog = onLog,
            produceStream = produceStream
        )
    }

    private suspend fun openSessionForMode(
        macAddress: String,
        deviceLabel: String,
        device: BluetoothDevice,
        transportMode: TransportMode,
        preferredBleCharHints: List<String>,
        hintsKey: String,
        onLog: (String) -> Unit
    ): HeldSession {
        return when (transportMode) {
            TransportMode.CLASSIC_SPP -> {
                onLog("Connecting to $deviceLabel ($macAddress) via Classic SPP...")
                val socket = connectSppSocket(device, onLog)
                createSppSession(macAddress, deviceLabel, socket)
            }

            TransportMode.BLE_GATT -> {
                onLog("Connecting to $deviceLabel ($macAddress) via BLE GATT...")
                openBleSession(macAddress, deviceLabel, device, preferredBleCharHints, hintsKey, onLog)
            }

            TransportMode.AUTO, TransportMode.USB_OTG -> {
                onLog("AUTO: trying Classic SPP on $deviceLabel ($macAddress)...")
                val socket = runCatching { connectSppSocket(device, onLog) }.getOrNull()
                if (socket != null) {
                    createSppSession(macAddress, deviceLabel, socket)
                } else {
                    onLog("Classic SPP unavailable; falling back to BLE GATT...")
                    openBleSession(macAddress, deviceLabel, device, preferredBleCharHints, hintsKey, onLog)
                }
            }
        }
    }

    private suspend fun streamOnSession(
        session: HeldSession,
        totalEstimatedBytes: Long,
        chunkBytes: Int,
        pacingDelayMs: Long,
        drainSeconds: Int,
        driver: ThermalProtocolDriver?,
        paperLengthMm: Float,
        autoDynamicDrain: Boolean,
        estimatedSpeedMmPerSec: Int,
        keepConnected: Boolean,
        idleDisconnectMinutes: Int,
        enableCompletionFence: Boolean,
        skipDrainSignal: CompletableDeferred<Unit>?,
        onFlowPauseChanged: ((Boolean) -> Unit)?,
        onDrainStatus: ((DrainStatusUpdate) -> Unit)?,
        bytesSentRef: AtomicLong,
        onProgress: (bytesSent: Long, totalBytes: Long, kbPerSec: Float) -> Unit,
        onLog: (String) -> Unit,
        produceStream: suspend (writeChunk: suspend (ByteArray) -> Unit) -> Unit
    ) {
        val coord = StreamRxCoordinator(driver, onFlowPauseChanged, onLog)
        val startMs = System.currentTimeMillis()
        val pace = PrintPaceMeter()
        try {
            when (session) {
                is HeldSession.Spp -> {
                    session.logHandler.set(onLog)
                    session.rxHandler.set { bytes -> coord.onRx(bytes) }
                    val out = session.socket.outputStream
                    val safeChunk = chunkBytes.coerceIn(64, 4096)

                    produceStream { block ->
                        var offset = 0
                        while (offset < block.size) {
                            currentCoroutineContext().ensureActive()
                            val writeStartMs = elapsedMs()
                            coord.awaitIfPaused()
                            val len = min(safeChunk, block.size - offset)
                            out.write(block, offset, len)
                            pace.onWrite(bytesSentRef.get(), writeStartMs, elapsedMs())
                            val sent = bytesSentRef.addAndGet(len.toLong())
                            offset += len

                            val elapsedSec = ((System.currentTimeMillis() - startMs).coerceAtLeast(1L)) / 1000f
                            val kbPerSec = (sent / 1024f) / elapsedSec
                            onProgress(sent, totalEstimatedBytes, kbPerSec)

                            if (pacingDelayMs > 0L) {
                                delay(pacingDelayMs)
                            }
                        }
                    }

                    out.flush()
                    coord.beginFenceCapture()
                    if (enableCompletionFence) {
                        driver?.buildCompletionFenceSequence()?.takeIf { it.isNotEmpty() }?.let { fence ->
                            runCatching {
                                out.write(fence)
                                out.flush()
                                onLog("Sent end-of-job completion probe (${fence.size} B).")
                            }
                        }
                    }
                }

                is HeldSession.Ble -> {
                    session.state.logHandler.set(onLog)
                    session.state.rxHandler.set { bytes -> coord.onRx(bytes) }

                    var writeStartMs = 0L
                    produceStream { block ->
                        writeBleBytes(
                            session = session,
                            block = block,
                            pacingDelayMs = pacingDelayMs,
                            beforePacket = {
                                writeStartMs = elapsedMs()
                                coord.awaitIfPaused()
                            }
                        ) { len ->
                            pace.onWrite(bytesSentRef.get(), writeStartMs, elapsedMs())
                            val sent = bytesSentRef.addAndGet(len.toLong())
                            val elapsedSec = ((System.currentTimeMillis() - startMs).coerceAtLeast(1L)) / 1000f
                            val kbPerSec = (sent / 1024f) / elapsedSec
                            onProgress(sent, totalEstimatedBytes, kbPerSec)
                        }
                    }

                    coord.beginFenceCapture()
                    if (enableCompletionFence) {
                        driver?.buildCompletionFenceSequence()?.takeIf { it.isNotEmpty() }?.let { fence ->
                            runCatching {
                                writeBleBytes(session, fence, pacingDelayMs) {}
                                onLog("Sent end-of-job completion probe (${fence.size} B).")
                            }
                        }
                    }
                }
            }

            val bytesSent = bytesSentRef.get()
            val elapsedStreamMs = (System.currentTimeMillis() - startMs).coerceAtLeast(0L)
            val measuredSpeed = pace.measuredSpeedMmPerSec(bytesSent, paperLengthMm)
            if (measuredSpeed != null) {
                onLog("Measured print speed: ${"%.1f".format(Locale.US, measuredSpeed)} mm/s (setting: $estimatedSpeedMmPerSec mm/s).")
            }
            val drainPlan = BluetoothDrainPolicy.computeDrainPlan(
                baseDrainSeconds = drainSeconds,
                autoDynamicDrain = autoDynamicDrain,
                paperLengthMm = paperLengthMm,
                estimatedSpeedMmPerSec = estimatedSpeedMmPerSec,
                elapsedStreamMs = elapsedStreamMs,
                measuredSpeedMmPerSec = measuredSpeed
            )

            if (keepConnected) {
                val drainStartNanos = System.nanoTime()
                var confirmed = false
                for (attempt in 0 until 8) {
                    currentCoroutineContext().ensureActive()
                    if (skipDrainSignal?.isCompleted == true) break
                    if (coord.isFenceConfirmed() && !coord.isFlowPaused()) {
                        confirmed = true
                        onLog("Printer confirmed end-of-job fence.")
                        break
                    }
                    if (skipDrainSignal != null) {
                        withTimeoutOrNull(250L) { skipDrainSignal.await() }
                    } else {
                        delay(250L)
                    }
                }
                coord.clearPauseIfNeeded()
                detachHandlers(session)
                if (session.alive.get()) {
                    session.drainedAtNanos = when {
                        skipDrainSignal?.isCompleted == true -> System.nanoTime()
                        confirmed -> drainStartNanos + (drainPlan.remainingPhysicalSeconds + BluetoothDrainPolicy.FENCE_TAIL_GRACE_SEC) * 1_000_000_000L
                        else -> drainStartNanos + drainPlan.targetDrainSeconds * 1_000_000_000L
                    }
                    val holdSec = BluetoothDrainPolicy.computePersistentIdleHoldSec(idleDisconnectMinutes, drainPlan)
                    scheduleIdleDisconnect(session, holdSec)
                    val note = if (confirmed) " (printer confirmed finish)" else ""
                    onLog("Stream complete ($bytesSent bytes)$note. Keeping Bluetooth link open (${holdSec}s idle timeout).")
                } else {
                    evictAndClose(session)
                    onLog("Stream complete ($bytesSent bytes). Printer closed Bluetooth link.")
                }
            } else {
                if (drainPlan.usedDynamicEstimate) {
                    onLog(
                        "Stream flushed ($bytesSent bytes). Auto-scaled drain: ${drainPlan.targetDrainSeconds}s " +
                            "(est. ${drainPlan.expectedPhysicalSeconds}s physical - ${drainPlan.elapsedStreamSeconds}s streamed + " +
                            "${drainPlan.marginSeconds}s margin)..."
                    )
                } else {
                    onLog("Stream flushed ($bytesSent bytes). Holding connection ${drainPlan.targetDrainSeconds}s for printhead drain...")
                }
                BluetoothDrainPolicy.awaitSmartDrain(
                    targetDrainSeconds = drainPlan.targetDrainSeconds,
                    isFenceConfirmed = coord::isFenceConfirmed,
                    isFlowPaused = coord::isFlowPaused,
                    skipSignal = skipDrainSignal,
                    minPhysicalSeconds = drainPlan.remainingPhysicalSeconds,
                    onTick = { update -> onDrainStatus?.invoke(update) },
                    onLog = onLog
                )
                coord.clearPauseIfNeeded()
                evictAndClose(session)
                onLog("Print transmission complete.")
            }
        } catch (t: Throwable) {
            coord.clearPauseIfNeeded()
            evictAndClose(session)
            throw t
        }
    }

    /** A clock that never jumps, for timing writes. */
    private fun elapsedMs(): Long = System.nanoTime() / 1_000_000L

    private fun detachHandlers(session: HeldSession) {
        when (session) {
            is HeldSession.Spp -> {
                session.rxHandler.set(null)
                session.logHandler.set(null)
            }
            is HeldSession.Ble -> {
                session.state.rxHandler.set(null)
                session.state.logHandler.set(null)
            }
        }
    }

    private fun createSppSession(
        macAddress: String,
        deviceLabel: String,
        socket: BluetoothSocket
    ): HeldSession.Spp {
        val rxHandler = AtomicReference<((ByteArray) -> Unit)?>(null)
        val logHandler = AtomicReference<((String) -> Unit)?>(null)
        val alive = AtomicBoolean(true)
        val sessionRef = AtomicReference<HeldSession.Spp?>(null)
        val readerJob = sessionScope.launch(Dispatchers.IO) {
            val input = socket.inputStream
            val buf = ByteArray(128)
            try {
                while (alive.get() && socket.isConnected) {
                    val read = runCatching { input.read(buf) }.getOrDefault(-1)
                    if (read <= 0) break
                    val chunk = buf.copyOf(read)
                    rxHandler.get()?.invoke(chunk)
                    val hex = chunk.joinToString(" ") { "%02X".format(it) }
                    logHandler.get()?.invoke("Printer RX: $hex")
                }
            } finally {
                alive.set(false)
                val current = sessionRef.get()
                if (current != null && heldSessions.remove(macAddress, current)) {
                    idleDisconnectJobs.remove(macAddress)?.cancel()
                    _activeSessions.update { it - macAddress }
                    runCatching { socket.close() }
                }
            }
        }
        val session = HeldSession.Spp(
            macAddress = macAddress,
            deviceName = deviceLabel,
            socket = socket,
            readerJob = readerJob,
            rxHandler = rxHandler,
            logHandler = logHandler,
            alive = alive
        )
        sessionRef.set(session)
        return session
    }

    @SuppressLint("MissingPermission")
    private fun connectSppSocket(device: BluetoothDevice, onLog: (String) -> Unit): BluetoothSocket {
        val attempts: List<Pair<String, () -> BluetoothSocket>> = listOf(
            "Secure RFCOMM (SPP)" to { device.createRfcommSocketToServiceRecord(SPP_UUID) },
            "Insecure RFCOMM (SPP)" to { device.createInsecureRfcommSocketToServiceRecord(SPP_UUID) },
            "Fallback RFCOMM ch 1" to {
                @Suppress("DiscouragedPrivateApi")
                val m = device.javaClass.getMethod("createRfcommSocket", Int::class.javaPrimitiveType)
                m.invoke(device, 1) as BluetoothSocket
            }
        )
        var lastError: Throwable? = null
        for ((label, factory) in attempts) {
            var socket: BluetoothSocket? = null
            try {
                socket = factory()
                socket.connect()
                onLog("Connected via $label")
                return socket
            } catch (t: Throwable) {
                lastError = t
                onLog("$label failed: ${t.message}")
                runCatching { socket?.close() }
            }
        }
        throw IOException("Could not open SPP connection: ${lastError?.message}", lastError)
    }

    @SuppressLint("MissingPermission")
    private suspend fun openBleSession(
        macAddress: String,
        deviceLabel: String,
        device: BluetoothDevice,
        preferredBleCharHints: List<String>,
        hintsKey: String,
        onLog: (String) -> Unit
    ): HeldSession.Ble {
        val connectedDeferred = CompletableDeferred<Unit>()
        val mtuDeferred = CompletableDeferred<Int>()
        val servicesDeferred = CompletableDeferred<List<BluetoothGattCharacteristic>>()
        var negotiatedMtu = 23

        val state = BleSessionState(
            onDisconnected = { disconnectedState ->
                val current = heldSessions[macAddress]
                if (current is HeldSession.Ble && current.state === disconnectedState) {
                    if (heldSessions.remove(macAddress, current)) {
                        idleDisconnectJobs.remove(macAddress)?.cancel()
                        _activeSessions.update { it - macAddress }
                    }
                    runCatching { current.gatt.close() }
                }
            }
        )
        state.logHandler.set(onLog)

        val gattCallback = object : BluetoothGattCallback() {
            override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
                if (newState == BluetoothProfile.STATE_CONNECTED && status == BluetoothGatt.GATT_SUCCESS) {
                    if (!connectedDeferred.isCompleted) connectedDeferred.complete(Unit)
                } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                    state.alive.set(false)
                    val err = IOException("BLE disconnected (status=$status)")
                    if (!connectedDeferred.isCompleted) connectedDeferred.completeExceptionally(err)
                    state.writeDeferred.getAndSet(null)?.takeIf { !it.isCompleted }?.completeExceptionally(err)
                    state.onDisconnected(state)
                }
            }

            override fun onMtuChanged(gatt: BluetoothGatt, mtu: Int, status: Int) {
                negotiatedMtu = if (status == BluetoothGatt.GATT_SUCCESS) mtu else 23
                if (!mtuDeferred.isCompleted) mtuDeferred.complete(negotiatedMtu)
            }

            override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
                if (status != BluetoothGatt.GATT_SUCCESS) {
                    servicesDeferred.completeExceptionally(IOException("GATT service discovery failed ($status)"))
                    return
                }
                val writable = mutableListOf<BluetoothGattCharacteristic>()
                for (service in gatt.services) {
                    val svcUuid = service.uuid.toString().lowercase()
                    if (svcUuid.startsWith("00001800") || svcUuid.startsWith("00001801")) continue
                    for (char in service.characteristics) {
                        val props = char.properties
                        if ((props and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0 ||
                            (props and BluetoothGattCharacteristic.PROPERTY_WRITE) != 0
                        ) {
                            writable.add(char)
                        }
                        if ((props and BluetoothGattCharacteristic.PROPERTY_NOTIFY) != 0 ||
                            (props and BluetoothGattCharacteristic.PROPERTY_INDICATE) != 0
                        ) {
                            runCatching {
                                gatt.setCharacteristicNotification(char, true)
                                char.getDescriptor(CCCD_UUID)?.let { desc ->
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                        gatt.writeDescriptor(desc, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
                                    } else {
                                        @Suppress("DEPRECATION")
                                        desc.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                                        @Suppress("DEPRECATION")
                                        gatt.writeDescriptor(desc)
                                    }
                                }
                            }
                        }
                    }
                }
                servicesDeferred.complete(writable)
            }

            override fun onCharacteristicWrite(
                gatt: BluetoothGatt,
                characteristic: BluetoothGattCharacteristic,
                status: Int
            ) {
                state.writeDeferred.get()?.takeIf { !it.isCompleted }?.complete(status)
            }

            @Deprecated("Deprecated in API 33")
            override fun onCharacteristicChanged(
                gatt: BluetoothGatt,
                characteristic: BluetoothGattCharacteristic
            ) {
                @Suppress("DEPRECATION")
                val bytes = characteristic.value ?: return
                state.rxHandler.get()?.invoke(bytes)
                val hex = bytes.joinToString(" ") { "%02X".format(it) }
                state.logHandler.get()?.invoke("BLE RX: $hex")
            }

            override fun onCharacteristicChanged(
                gatt: BluetoothGatt,
                characteristic: BluetoothGattCharacteristic,
                value: ByteArray
            ) {
                state.rxHandler.get()?.invoke(value)
                val hex = value.joinToString(" ") { "%02X".format(it) }
                state.logHandler.get()?.invoke("BLE RX: $hex")
            }
        }

        val gatt = device.connectGatt(context, false, gattCallback, BluetoothDevice.TRANSPORT_LE)
            ?: throw IOException("connectGatt returned null")

        return try {
            withTimeout(12_000L) { connectedDeferred.await() }
            onLog("BLE GATT connected. Requesting MTU 512...")
            gatt.requestMtu(512)
            val mtu = withTimeoutOrNull(3_000L) { mtuDeferred.await() } ?: 23
            val maxPayload = (mtu - 3).coerceIn(20, 509)
            onLog("BLE MTU=$mtu (chunk=${maxPayload}B). Discovering services...")

            gatt.discoverServices()
            val writableChars = withTimeout(10_000L) { servicesDeferred.await() }
            if (writableChars.isEmpty()) {
                throw IOException("No writable BLE GATT characteristic found on printer")
            }

            val hints = preferredBleCharHints.map { it.lowercase() }
            val targetChar = hints.firstNotNullOfOrNull { hint ->
                writableChars.firstOrNull { it.uuid.toString().lowercase().contains(hint) }
            } ?: writableChars.first()

            val writeType = if ((targetChar.properties and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0) {
                BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
            } else {
                BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
            }
            onLog("Using BLE characteristic ${targetChar.uuid} (writeType=$writeType)")

            HeldSession.Ble(
                macAddress = macAddress,
                deviceName = deviceLabel,
                gatt = gatt,
                targetChar = targetChar,
                writeType = writeType,
                maxPayload = maxPayload,
                preferredHintsKey = hintsKey,
                state = state
            )
        } catch (t: Throwable) {
            state.alive.set(false)
            runCatching { gatt.disconnect() }
            runCatching { gatt.close() }
            throw t
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun writeBleBytes(
        session: HeldSession.Ble,
        block: ByteArray,
        pacingDelayMs: Long,
        beforePacket: (suspend () -> Unit)? = null,
        onPacketWritten: (len: Int) -> Unit
    ) {
        var offset = 0
        while (offset < block.size) {
            currentCoroutineContext().ensureActive()
            beforePacket?.invoke()
            val len = min(session.maxPayload, block.size - offset)
            val packet = block.copyOfRange(offset, offset + len)
            val deferred = CompletableDeferred<Int>()
            session.state.writeDeferred.set(deferred)

            val initiated = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                session.gatt.writeCharacteristic(session.targetChar, packet, session.writeType) ==
                    android.bluetooth.BluetoothStatusCodes.SUCCESS
            } else {
                @Suppress("DEPRECATION")
                session.targetChar.writeType = session.writeType
                @Suppress("DEPRECATION")
                session.targetChar.value = packet
                @Suppress("DEPRECATION")
                session.gatt.writeCharacteristic(session.targetChar)
            }
            if (!initiated) {
                throw IOException("BLE writeCharacteristic returned false at offset $offset")
            }
            val status = withTimeout(5_000L) { deferred.await() }
            if (status != BluetoothGatt.GATT_SUCCESS) {
                throw IOException("BLE characteristic write failed with status=$status")
            }

            offset += len
            onPacketWritten(len)

            if (pacingDelayMs > 0L) {
                delay(pacingDelayMs)
            }
        }
    }
}
