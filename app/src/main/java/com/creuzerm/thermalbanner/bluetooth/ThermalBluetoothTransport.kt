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
import com.creuzerm.thermalbanner.protocol.M832Protocol
import com.creuzerm.thermalbanner.protocol.PhomemoM832Driver
import com.creuzerm.thermalbanner.protocol.ProtocolFamily
import com.creuzerm.thermalbanner.protocol.ThermalProtocolDriver
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.UUID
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

    private val bluetoothManager: BluetoothManager? =
        context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager

    private val adapter: BluetoothAdapter?
        get() = bluetoothManager?.adapter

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

        val device = btAdapter.getRemoteDevice(macAddress)
        if (hasScanPermission()) {
            runCatching { if (btAdapter.isDiscovering) btAdapter.cancelDiscovery() }
        }

        val useSppFirst = transportMode == TransportMode.CLASSIC_SPP || transportMode == TransportMode.AUTO || transportMode == TransportMode.USB_OTG
        val socket = if (useSppFirst) runCatching { connectSppSocket(device, onLog) }.getOrNull() else null

        if (socket != null) {
            try {
                val out = socket.outputStream
                val input = socket.inputStream
                val reader = launch(Dispatchers.IO) {
                    val buf = ByteArray(128)
                    while (socket.isConnected) {
                        val read = runCatching { input.read(buf) }.getOrDefault(-1)
                        if (read <= 0) break
                        synchronized(rx) { rx.write(buf, 0, read) }
                    }
                }
                out.write(queryBytes)
                out.flush()
                delay(2200L)
                reader.cancel()
            } finally {
                runCatching { socket.close() }
            }
        } else {
            // Fall back to BLE GATT status query
            streamOverBle(
                device = device,
                totalEstimatedBytes = queryBytes.size.toLong(),
                pacingDelayMs = 4L,
                drainSeconds = 2,
                preferredBleCharHints = preferredBleCharHints,
                onProgress = { _, _, _ -> },
                onLog = { msg ->
                    onLog(msg)
                },
                onRxBytes = { bytes -> synchronized(rx) { rx.write(bytes) } },
                produceStream = { writeChunk -> writeChunk(queryBytes) }
            )
        }

        val raw = synchronized(rx) { rx.toByteArray() }
        val parsed = driver.parseStatusResponse(raw)
        onLog("Status reply: ${parsed.rawHex}")
        parsed
    }

    /**
     * Connects to [macAddress] using [transportMode] and streams chunks produced by [produceStream].
     * In [TransportMode.AUTO], Classic SPP is tried first; if socket connection fails, BLE GATT
     * is tried automatically before any raster bytes are generated.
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
        onProgress: (bytesSent: Long, totalBytes: Long, kbPerSec: Float) -> Unit,
        onLog: (String) -> Unit,
        produceStream: suspend (writeChunk: suspend (ByteArray) -> Unit) -> Unit
    ) = withContext(Dispatchers.IO) {
        val btAdapter = adapter ?: throw IOException("Bluetooth adapter not available")
        if (!btAdapter.isEnabled) throw IOException("Bluetooth is turned off")
        if (!hasConnectPermission()) throw SecurityException("Missing BLUETOOTH_CONNECT permission")

        val device = btAdapter.getRemoteDevice(macAddress)
        val deviceLabel = runCatching { device.name }.getOrNull().orEmpty().ifBlank { macAddress }

        if (hasScanPermission()) {
            runCatching { if (btAdapter.isDiscovering) btAdapter.cancelDiscovery() }
        }

        when (transportMode) {
            TransportMode.CLASSIC_SPP -> {
                onLog("Connecting to $deviceLabel ($macAddress) via Classic SPP...")
                val socket = connectSppSocket(device, onLog)
                streamOverSpp(
                    socket = socket,
                    totalEstimatedBytes = totalEstimatedBytes,
                    chunkBytes = chunkBytes,
                    pacingDelayMs = pacingDelayMs,
                    drainSeconds = drainSeconds,
                    onProgress = onProgress,
                    onLog = onLog,
                    produceStream = produceStream
                )
            }

            TransportMode.BLE_GATT -> {
                onLog("Connecting to $deviceLabel ($macAddress) via BLE GATT...")
                streamOverBle(
                    device = device,
                    totalEstimatedBytes = totalEstimatedBytes,
                    pacingDelayMs = pacingDelayMs,
                    drainSeconds = drainSeconds,
                    preferredBleCharHints = preferredBleCharHints,
                    onProgress = onProgress,
                    onLog = onLog,
                    produceStream = produceStream
                )
            }

            TransportMode.AUTO, TransportMode.USB_OTG -> {
                onLog("AUTO: trying Classic SPP on $deviceLabel ($macAddress)...")
                val socket = runCatching { connectSppSocket(device, onLog) }.getOrNull()
                if (socket != null) {
                    streamOverSpp(
                        socket = socket,
                        totalEstimatedBytes = totalEstimatedBytes,
                        chunkBytes = chunkBytes,
                        pacingDelayMs = pacingDelayMs,
                        drainSeconds = drainSeconds,
                        onProgress = onProgress,
                        onLog = onLog,
                        produceStream = produceStream
                    )
                } else {
                    onLog("Classic SPP unavailable; falling back to BLE GATT...")
                    streamOverBle(
                        device = device,
                        totalEstimatedBytes = totalEstimatedBytes,
                        pacingDelayMs = pacingDelayMs,
                        drainSeconds = drainSeconds,
                        preferredBleCharHints = preferredBleCharHints,
                        onProgress = onProgress,
                        onLog = onLog,
                        produceStream = produceStream
                    )
                }
            }
        }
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

    private suspend fun streamOverSpp(
        socket: BluetoothSocket,
        totalEstimatedBytes: Long,
        chunkBytes: Int,
        pacingDelayMs: Long,
        drainSeconds: Int,
        onProgress: (bytesSent: Long, totalBytes: Long, kbPerSec: Float) -> Unit,
        onLog: (String) -> Unit,
        produceStream: suspend (writeChunk: suspend (ByteArray) -> Unit) -> Unit
    ) {
        val scope = CoroutineScope(currentCoroutineContext())
        var readerJob: Job? = null
        try {
            val out = socket.outputStream
            val input = socket.inputStream
            val startMs = System.currentTimeMillis()
            var bytesSent = 0L

            readerJob = scope.launch(Dispatchers.IO) {
                val buf = ByteArray(128)
                while (socket.isConnected) {
                    val read = runCatching { input.read(buf) }.getOrDefault(-1)
                    if (read <= 0) break
                    val hex = buf.copyOf(read).joinToString(" ") { "%02X".format(it) }
                    onLog("Printer RX: $hex")
                }
            }

            produceStream { block ->
                var offset = 0
                val safeChunk = chunkBytes.coerceIn(64, 4096)
                while (offset < block.size) {
                    currentCoroutineContext().ensureActive()
                    val len = min(safeChunk, block.size - offset)
                    out.write(block, offset, len)
                    bytesSent += len
                    offset += len

                    val elapsedSec = ((System.currentTimeMillis() - startMs).coerceAtLeast(1L)) / 1000f
                    val kbPerSec = (bytesSent / 1024f) / elapsedSec
                    onProgress(bytesSent, totalEstimatedBytes, kbPerSec)

                    if (pacingDelayMs > 0L) {
                        delay(pacingDelayMs)
                    }
                }
            }

            out.flush()
            onLog("Stream flushed ($bytesSent bytes). Holding connection ${drainSeconds}s for printhead drain...")
            if (drainSeconds > 0) {
                delay(drainSeconds * 1000L)
            }
            onLog("Print transmission complete.")
        } finally {
            readerJob?.cancel()
            runCatching { socket.close() }
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun streamOverBle(
        device: BluetoothDevice,
        totalEstimatedBytes: Long,
        pacingDelayMs: Long,
        drainSeconds: Int,
        preferredBleCharHints: List<String> = listOf("ff02", "ae01"),
        onProgress: (bytesSent: Long, totalBytes: Long, kbPerSec: Float) -> Unit,
        onLog: (String) -> Unit,
        onRxBytes: ((ByteArray) -> Unit)? = null,
        produceStream: suspend (writeChunk: suspend (ByteArray) -> Unit) -> Unit
    ) {
        val connectedDeferred = CompletableDeferred<Unit>()
        val mtuDeferred = CompletableDeferred<Int>()
        val servicesDeferred = CompletableDeferred<List<BluetoothGattCharacteristic>>()
        var writeDeferred: CompletableDeferred<Int>? = null
        var negotiatedMtu = 23

        val gattCallback = object : BluetoothGattCallback() {
            override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
                if (newState == BluetoothProfile.STATE_CONNECTED && status == BluetoothGatt.GATT_SUCCESS) {
                    if (!connectedDeferred.isCompleted) connectedDeferred.complete(Unit)
                } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                    val err = IOException("BLE disconnected (status=$status)")
                    if (!connectedDeferred.isCompleted) connectedDeferred.completeExceptionally(err)
                    writeDeferred?.takeIf { !it.isCompleted }?.completeExceptionally(err)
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
                writeDeferred?.takeIf { !it.isCompleted }?.complete(status)
            }

            @Deprecated("Deprecated in API 33")
            override fun onCharacteristicChanged(
                gatt: BluetoothGatt,
                characteristic: BluetoothGattCharacteristic
            ) {
                @Suppress("DEPRECATION")
                val bytes = characteristic.value ?: return
                onRxBytes?.invoke(bytes)
                val hex = bytes.joinToString(" ") { "%02X".format(it) }
                onLog("BLE RX: $hex")
            }

            override fun onCharacteristicChanged(
                gatt: BluetoothGatt,
                characteristic: BluetoothGattCharacteristic,
                value: ByteArray
            ) {
                onRxBytes?.invoke(value)
                val hex = value.joinToString(" ") { "%02X".format(it) }
                onLog("BLE RX: $hex")
            }
        }

        val gatt = device.connectGatt(context, false, gattCallback, BluetoothDevice.TRANSPORT_LE)
            ?: throw IOException("connectGatt returned null")

        try {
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

            val startMs = System.currentTimeMillis()
            var bytesSent = 0L

            produceStream { block ->
                var offset = 0
                while (offset < block.size) {
                    currentCoroutineContext().ensureActive()
                    val len = min(maxPayload, block.size - offset)
                    val packet = block.copyOfRange(offset, offset + len)
                    val deferred = CompletableDeferred<Int>()
                    writeDeferred = deferred

                    val initiated = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        gatt.writeCharacteristic(targetChar, packet, writeType) ==
                            android.bluetooth.BluetoothStatusCodes.SUCCESS
                    } else {
                        @Suppress("DEPRECATION")
                        targetChar.writeType = writeType
                        @Suppress("DEPRECATION")
                        targetChar.value = packet
                        @Suppress("DEPRECATION")
                        gatt.writeCharacteristic(targetChar)
                    }
                    if (!initiated) {
                        throw IOException("BLE writeCharacteristic returned false at offset $bytesSent")
                    }
                    val status = withTimeout(5_000L) { deferred.await() }
                    if (status != BluetoothGatt.GATT_SUCCESS) {
                        throw IOException("BLE characteristic write failed with status=$status")
                    }

                    bytesSent += len
                    offset += len

                    val elapsedSec = ((System.currentTimeMillis() - startMs).coerceAtLeast(1L)) / 1000f
                    val kbPerSec = (bytesSent / 1024f) / elapsedSec
                    onProgress(bytesSent, totalEstimatedBytes, kbPerSec)

                    if (pacingDelayMs > 0L) {
                        delay(pacingDelayMs)
                    }
                }
            }

            val bleedSec = drainSeconds.coerceIn(0, 60)
            onLog("BLE stream finished ($bytesSent bytes). Holding ${bleedSec}s...")
            if (bleedSec > 0) {
                delay(bleedSec * 1000L)
            }
        } finally {
            runCatching { gatt.disconnect() }
            runCatching { gatt.close() }
        }
    }
}
