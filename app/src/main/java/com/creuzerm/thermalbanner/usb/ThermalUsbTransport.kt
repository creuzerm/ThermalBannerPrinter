package com.creuzerm.thermalbanner.usb

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.creuzerm.thermalbanner.protocol.M832Protocol
import com.creuzerm.thermalbanner.protocol.PhomemoM832Driver
import com.creuzerm.thermalbanner.protocol.ThermalProtocolDriver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException
import kotlin.math.min

data class UsbPrinterDevice(
    val deviceId: Int,
    val name: String,
    val vendorId: Int,
    val productId: Int,
    val hasPermission: Boolean
)

class ThermalUsbTransport(private val context: Context) {

    companion object {
        const val ACTION_USB_PERMISSION = "com.creuzerm.thermalbanner.USB_PERMISSION"
        private val KNOWN_VIDS = setOf(0x0483, 0x0493, 0x04B8, 0x0FE6, 0x28E9, 0x0416)
    }

    private val usbManager: UsbManager? =
        context.getSystemService(Context.USB_SERVICE) as? UsbManager

    fun listUsbPrinters(): List<UsbPrinterDevice> {
        val manager = usbManager ?: return emptyList()
        return manager.deviceList.values
            .filter { dev -> hasPrinterInterface(dev) || dev.vendorId in KNOWN_VIDS }
            .map { dev ->
                val label = dev.productName?.takeIf { it.isNotBlank() }
                    ?: dev.manufacturerName?.takeIf { it.isNotBlank() }
                    ?: "USB Printer (${"%04X".format(dev.vendorId)}:${"%04X".format(dev.productId)})"
                UsbPrinterDevice(
                    deviceId = dev.deviceId,
                    name = label,
                    vendorId = dev.vendorId,
                    productId = dev.productId,
                    hasPermission = manager.hasPermission(dev)
                )
            }
            .sortedBy { it.name }
    }

    fun requestPermission(deviceId: Int, onResult: (Boolean) -> Unit) {
        val manager = usbManager ?: return onResult(false)
        val device = manager.deviceList.values.firstOrNull { it.deviceId == deviceId } ?: return onResult(false)
        if (manager.hasPermission(device)) {
            onResult(true)
            return
        }

        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                if (intent?.action != ACTION_USB_PERMISSION) return
                runCatching { context.unregisterReceiver(this) }
                val granted = intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)
                onResult(granted)
            }
        }
        val filter = IntentFilter(ACTION_USB_PERMISSION)
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)

        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            PendingIntent.FLAG_MUTABLE
        } else {
            0
        }
        // The system must add the grant extras, so the PendingIntent is mutable. Target our own
        // package explicitly so no other app can receive it or fill it in (Android 14 also
        // rejects mutable PendingIntents that wrap an implicit Intent).
        val permissionIntent = Intent(ACTION_USB_PERMISSION).setPackage(context.packageName)
        val pi = PendingIntent.getBroadcast(context, deviceId, permissionIntent, flags)
        manager.requestPermission(device, pi)
    }

    fun resolveDeviceId(preferredDeviceId: Int?, vendorId: Int?, productId: Int?): Int? {
        val printers = listUsbPrinters()
        if (preferredDeviceId != null && printers.any { it.deviceId == preferredDeviceId }) {
            return preferredDeviceId
        }
        if (vendorId != null && productId != null) {
            return printers.firstOrNull { it.vendorId == vendorId && it.productId == productId }?.deviceId
        }
        return null
    }

    suspend fun queryStatus(
        deviceId: Int,
        driver: ThermalProtocolDriver = PhomemoM832Driver,
        onLog: (String) -> Unit
    ): M832Protocol.PrinterHardwareStatus =
        withContext(Dispatchers.IO) {
            val query = driver.buildStatusQuerySequence()
                ?: return@withContext M832Protocol.PrinterHardwareStatus(null, null, null, null, "(status query not supported)")
            val manager = usbManager ?: throw IOException("USB host not supported")
            val device = manager.deviceList.values.firstOrNull { it.deviceId == deviceId }
                ?: throw IOException("USB printer disconnected")
            if (!manager.hasPermission(device)) throw SecurityException("USB permission not granted")

            val (intf, epOut, epIn) = findEndpoints(device)
            val conn = manager.openDevice(device) ?: throw IOException("Unable to open USB device")
            try {
                if (!conn.claimInterface(intf, true)) {
                    throw IOException("Unable to claim USB printer interface")
                }
                val written = conn.bulkTransfer(epOut, query, query.size, 3000)
                if (written < 0) throw IOException("USB bulk write failed ($written)")
                val rx = ByteArrayOutputStream()
                if (epIn != null) {
                    val buf = ByteArray(128)
                    val read = conn.bulkTransfer(epIn, buf, buf.size, 1800)
                    if (read > 0) rx.write(buf, 0, read)
                }
                val parsed = driver.parseStatusResponse(rx.toByteArray())
                onLog("USB status reply: ${parsed.rawHex}")
                parsed
            } finally {
                runCatching { conn.releaseInterface(intf) }
                runCatching { conn.close() }
            }
        }

    suspend fun sendStream(
        deviceId: Int,
        totalEstimatedBytes: Long,
        pacingDelayMs: Long,
        onProgress: (bytesSent: Long, totalBytes: Long, kbPerSec: Float) -> Unit,
        onLog: (String) -> Unit,
        produceStream: suspend (writeChunk: suspend (ByteArray) -> Unit) -> Unit
    ) = withContext(Dispatchers.IO) {
        val manager = usbManager ?: throw IOException("USB host not supported")
        val device = manager.deviceList.values.firstOrNull { it.deviceId == deviceId }
            ?: throw IOException("USB printer disconnected")
        if (!manager.hasPermission(device)) throw SecurityException("USB permission not granted")

        val (intf, epOut, epIn) = findEndpoints(device)
        val conn = manager.openDevice(device) ?: throw IOException("Unable to open USB device")
        onLog("Connected via USB-C OTG (${device.productName ?: device.deviceName})")
        try {
            if (!conn.claimInterface(intf, true)) {
                throw IOException("Unable to claim USB printer interface")
            }

            val startMs = System.currentTimeMillis()
            var bytesSent = 0L
            val chunkCap = epOut.maxPacketSize.coerceIn(64, 16384).let { maxPkt ->
                maxOf(4096, maxPkt * 16)
            }

            produceStream { block ->
                var offset = 0
                while (offset < block.size) {
                    currentCoroutineContext().ensureActive()
                    val len = min(chunkCap, block.size - offset)
                    val slice = if (offset == 0 && len == block.size) block else block.copyOfRange(offset, offset + len)
                    val transferred = conn.bulkTransfer(epOut, slice, len, 10_000)
                    if (transferred <= 0) {
                        throw IOException("USB bulk transfer failed at $bytesSent bytes (code=$transferred)")
                    }
                    bytesSent += transferred
                    offset += transferred

                    val elapsedSec = ((System.currentTimeMillis() - startMs).coerceAtLeast(1L)) / 1000f
                    val kbPerSec = (bytesSent / 1024f) / elapsedSec
                    onProgress(bytesSent, totalEstimatedBytes, kbPerSec)

                    if (pacingDelayMs > 0L) {
                        delay(min(pacingDelayMs, 5L))
                    }
                }
            }

            if (epIn != null) {
                val buf = ByteArray(64)
                val read = conn.bulkTransfer(epIn, buf, buf.size, 1200)
                if (read > 0) {
                    val hex = buf.copyOf(read).joinToString(" ") { "%02X".format(it) }
                    onLog("USB RX: $hex")
                }
            }
            onLog("USB-C OTG transmission complete ($bytesSent bytes).")
        } finally {
            runCatching { conn.releaseInterface(intf) }
            runCatching { conn.close() }
        }
    }

    private fun hasPrinterInterface(device: UsbDevice): Boolean {
        for (i in 0 until device.interfaceCount) {
            if (device.getInterface(i).interfaceClass == UsbConstants.USB_CLASS_PRINTER) return true
        }
        return false
    }

    private fun findEndpoints(device: UsbDevice): Triple<UsbInterface, UsbEndpoint, UsbEndpoint?> {
        for (i in 0 until device.interfaceCount) {
            val intf = device.getInterface(i)
            var epOut: UsbEndpoint? = null
            var epIn: UsbEndpoint? = null
            for (j in 0 until intf.endpointCount) {
                val ep = intf.getEndpoint(j)
                if (ep.type == UsbConstants.USB_ENDPOINT_XFER_BULK) {
                    if (ep.direction == UsbConstants.USB_DIR_OUT && epOut == null) epOut = ep
                    if (ep.direction == UsbConstants.USB_DIR_IN && epIn == null) epIn = ep
                }
            }
            if (epOut != null) {
                return Triple(intf, epOut, epIn)
            }
        }
        throw IOException("No bulk OUT endpoint found on USB device")
    }
}
