package com.creuzerm.thermalbanner.printservice

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.pdf.PdfRenderer
import android.os.Build
import android.os.ParcelFileDescriptor
import android.print.PrintAttributes
import android.print.PrinterCapabilitiesInfo
import android.print.PrinterId
import android.print.PrinterInfo
import android.printservice.PrintJob
import android.printservice.PrintService
import android.printservice.PrinterDiscoverySession
import androidx.core.app.NotificationCompat
import com.creuzerm.thermalbanner.MainActivity
import com.creuzerm.thermalbanner.bluetooth.ThermalBluetoothTransport
import com.creuzerm.thermalbanner.bluetooth.TransportMode
import com.creuzerm.thermalbanner.data.CustomMediaPreset
import com.creuzerm.thermalbanner.data.DriverSettings
import com.creuzerm.thermalbanner.data.PrintMediaCache
import com.creuzerm.thermalbanner.data.PrinterPrefs
import com.creuzerm.thermalbanner.data.SavedPrinterProfile
import com.creuzerm.thermalbanner.protocol.DriverRegistry
import com.creuzerm.thermalbanner.protocol.M832Protocol
import com.creuzerm.thermalbanner.protocol.ProtocolFamily
import com.creuzerm.thermalbanner.render.ROLL_MEDIA_LENGTH_FEET
import com.creuzerm.thermalbanner.usb.ThermalUsbTransport
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Android system [PrintService] that exposes all saved and detected thermal printers
 * simultaneously with per-printer DPI, head width, media sizes, auto-cut, and drain timeouts.
 *
 * Queued print jobs are buffered safely (reading [PrintJob.document] on the main thread) and
 * handed off to [MainActivity] via [ThermalPrintJobBridge] so the user can interactively
 * size, scale, crop, preview, and print.
 */
class ThermalPrintService : PrintService() {

    internal data class MediaSizeSpec(
        val id: String,
        val label: String,
        val widthMils: Int,
        val heightMils: Int,
        val isDefault: Boolean
    )

    companion object {
        const val CHANNEL_ID = "thermal_print_handoff"
        const val HANDOFF_NOTIFICATION_ID = 4202
        const val EXTRA_FROM_PRINT_SERVICE = "from_print_service"

        internal fun extractMacFromLocalId(localId: String?): String? {
            val local = localId ?: return null
            return if (local.startsWith("bt:")) local.removePrefix("bt:") else null
        }

        internal fun extractUsbFromLocalId(localId: String?): Int? {
            val local = localId ?: return null
            return if (local.startsWith("usb:")) local.removePrefix("usb:").toIntOrNull() else null
        }

        /** Pages in a buffered job, or 0 when the file cannot be read (locked or damaged). */
        internal fun countPdfPages(file: File): Int = runCatching {
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { it.pageCount }
            }
        }.getOrDefault(0)

        internal fun buildMediaSizeSpecs(
            profile: SavedPrinterProfile,
            customPresets: List<CustomMediaPreset>
        ): List<MediaSizeSpec> {
            val dpi = profile.dpi.coerceIn(72, 600)
            val headWidthDots = profile.headWidthDots.coerceIn(64, 4096)
            val rollWidthDots = profile.activeRollWidthDots.coerceIn(64, maxOf(headWidthDots, profile.activeRollWidthDots))
            val rollInches = rollWidthDots / dpi.toFloat()
            val rollMils = (rollInches * 1000f).roundToInt().coerceIn(500, 9000)
            val capabilities = profile.capabilities
            val widthLabel = String.format(Locale.US, "%.2f\"", rollInches)

            return buildList {
                add(MediaSizeSpec("STD_LETTER", "Standard Page / Full Photo (8.5×11)", 8500, 11000, true))
                add(MediaSizeSpec("STD_PHOTO_4X6", "Photo 4×6 (2:3)", 4000, 6000, false))
                add(MediaSizeSpec("STD_SQUARE", "Square Photo (1:1)", 4000, 4000, false))

                if (rollInches >= 6.0f) {
                    add(MediaSizeSpec("BANNER_3FT", "$widthLabel × 3 ft Banner", rollMils, 36000, false))
                    add(MediaSizeSpec("BANNER_2FT", "$widthLabel × 2 ft Banner", rollMils, 24000, false))
                    add(MediaSizeSpec("BANNER_4FT", "$widthLabel × 4 ft Banner", rollMils, 48000, false))
                    add(MediaSizeSpec("BANNER_6FT", "$widthLabel × 6 ft Banner", rollMils, 72000, false))
                    add(MediaSizeSpec("BANNER_10FT", "$widthLabel × 10 ft Banner", rollMils, 120000, false))
                    add(MediaSizeSpec("BANNER_15FT", "$widthLabel × 15 ft Banner", rollMils, 180000, false))
                    add(MediaSizeSpec("BANNER_32FT", "$widthLabel × 32 ft Full Roll", rollMils, 384000, false))
                } else {
                    add(MediaSizeSpec("BANNER_1FT", "$widthLabel × 1 ft Roll", rollMils, 12000, false))
                    add(MediaSizeSpec("BANNER_6IN", "$widthLabel × 6\" Strip", rollMils, 6000, false))
                    add(MediaSizeSpec("BANNER_2FT", "$widthLabel × 2 ft Banner", rollMils, 24000, false))
                    add(MediaSizeSpec("BANNER_3FT", "$widthLabel × 3 ft Banner", rollMils, 36000, false))
                    add(MediaSizeSpec("BANNER_5FT", "$widthLabel × 5 ft Banner", rollMils, 60000, false))
                    add(MediaSizeSpec("BANNER_10FT", "$widthLabel × 10 ft Banner", rollMils, 120000, false))
                }

                capabilities.rollWidths.drop(1).forEach { roll ->
                    val rwMils = (roll.widthInches * 1000f).roundToInt().coerceIn(500, 9000)
                    add(MediaSizeSpec("ROLL_${roll.id}", "${roll.displayName} × 3 ft", rwMils, (ROLL_MEDIA_LENGTH_FEET * 12_000f).roundToInt(), false))
                }

                capabilities.paperProfiles
                    .filter { it.category != M832Protocol.MediaCategory.BANNER && it.pageHeightDots != null }
                    .forEach { p ->
                        val wMils = (p.widthInches * 1000f).roundToInt().coerceIn(500, 9000)
                        val hMils = ((p.heightInches ?: 3f) * 1000f).roundToInt().coerceIn(500, 384000)
                        add(MediaSizeSpec("PROFILE_${p.id}", p.displayName, wMils, hMils, false))
                    }

                val headInches = headWidthDots / dpi.toFloat()
                customPresets
                    .filter { it.widthInches <= headInches + 0.1f }
                    .forEach { custom ->
                        val wMils = (custom.widthInches * 1000f).roundToInt().coerceIn(500, 9000)
                        val hMils = (custom.heightInches * 1000f).roundToInt().coerceIn(500, 384000)
                        add(MediaSizeSpec("CUSTOM_${custom.id}", custom.name, wMils, hMils, false))
                    }
            }
        }
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var prefs: PrinterPrefs
    private lateinit var btTransport: ThermalBluetoothTransport
    private lateinit var usbTransport: ThermalUsbTransport

    override fun onCreate() {
        super.onCreate()
        prefs = PrinterPrefs(applicationContext)
        btTransport = ThermalBluetoothTransport(applicationContext)
        usbTransport = ThermalUsbTransport(applicationContext)
        ensureNotificationChannel()
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onCreatePrinterDiscoverySession(): PrinterDiscoverySession {
        return ThermalDiscoverySession()
    }

    override fun onRequestCancelPrintJob(printJob: PrintJob) {
        ThermalPrintJobBridge.onServiceCancelled(printJob, applicationContext)
        if (!printJob.isCompleted && !printJob.isFailed && !printJob.isCancelled) {
            printJob.cancel()
        }
    }

    override fun onPrintJobQueued(printJob: PrintJob) {
        // PrintJob.getDocument() and PrintJob.getInfo() enforce main-thread execution on Android.
        val dataFd = printJob.document.data
        if (dataFd == null) {
            printJob.fail("Print document has no PDF stream")
            return
        }

        val info = printJob.info
        val printerId = info.printerId
        val mediaSizeId = info.attributes.mediaSize?.id
        val copies = info.copies.coerceAtLeast(1)
        val label = info.label?.ifBlank { "Print Job" } ?: "Print Job"

        val settings = prefs.load()
        val resolvedProfile = resolveProfileForPrinterId(printerId, settings)
        val fallbackMac = extractMacFromPrinterId(printerId)
        val fallbackUsbId = extractUsbFromPrinterId(printerId)

        printJob.start()
        printJob.block("Open Thermal Banner Printer to size, scale & print")

        serviceScope.launch {
            val tempPdf = try {
                withContext(Dispatchers.IO) {
                    val file = PrintMediaCache.createStagedFile(
                        cacheDir,
                        prefix = "thermal_print_",
                        suffix = ".pdf"
                    )
                    dataFd.use { pfd ->
                        FileInputStream(pfd.fileDescriptor).use { input ->
                            FileOutputStream(file).use { output ->
                                input.copyTo(output)
                            }
                        }
                    }
                    PrintMediaCache.pruneCache(
                        cacheDir,
                        protectedPaths = setOfNotNull(
                            file.absolutePath,
                            ThermalPrintJobBridge.stagedJob.value?.pdfFile?.absolutePath
                        )
                    )
                    file
                }
            } catch (t: Throwable) {
                if (printJob.isBlocked || printJob.isStarted || printJob.isQueued) {
                    printJob.fail("Failed to buffer print document: ${t.message ?: "I/O error"}")
                }
                return@launch
            }

            val pageCount = withContext(Dispatchers.IO) { countPdfPages(tempPdf) }

            ThermalPrintJobBridge.register(
                printJob = printJob,
                pdfFile = tempPdf,
                label = label,
                targetProfileId = resolvedProfile?.id,
                fallbackMac = fallbackMac,
                fallbackUsbDeviceId = fallbackUsbId,
                mediaSizeId = mediaSizeId,
                copies = copies,
                pageCount = pageCount
            )

            val launchIntent = Intent(this@ThermalPrintService, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(EXTRA_FROM_PRINT_SERVICE, true)
            }

            postHandoffNotification(label, resolvedProfile?.name, launchIntent)
            runCatching { startActivity(launchIntent) }
        }
    }

    private fun ensureNotificationChannel() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    "Print Job Handoff",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "Opens Thermal Banner Printer to size, scale, and send queued system print jobs"
                }
            )
        }
    }

    private fun postHandoffNotification(jobLabel: String, printerName: String?, launchIntent: Intent) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val pi = PendingIntent.getActivity(
            this,
            HANDOFF_NOTIFICATION_ID,
            launchIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val targetNote = printerName?.let { " for $it" } ?: ""
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_upload_done)
            .setContentTitle("Size & Print: $jobLabel")
            .setContentText("Tap to open Thermal Banner Printer$targetNote")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()
        runCatching { nm.notify(HANDOFF_NOTIFICATION_ID, notification) }
    }

    private fun extractMacFromPrinterId(printerId: PrinterId?): String? =
        extractMacFromLocalId(printerId?.localId)

    private fun extractUsbFromPrinterId(printerId: PrinterId?): Int? =
        extractUsbFromLocalId(printerId?.localId)

    private fun resolveProfileForPrinterId(printerId: PrinterId?, settings: DriverSettings): SavedPrinterProfile? {
        val local = printerId?.localId ?: return settings.activePrinter
        if (local.startsWith("profile:")) {
            val id = local.removePrefix("profile:")
            return settings.savedPrinters.firstOrNull { it.id == id } ?: settings.activePrinter
        }
        if (local.startsWith("bt:")) {
            val mac = local.removePrefix("bt:")
            val existing = settings.savedPrinters.firstOrNull { it.bluetoothMac == mac }
            if (existing != null) return existing
            val paired = btTransport.getPairedDevices().firstOrNull { it.address == mac }
            val family = paired?.detectedProtocol ?: ProtocolFamily.ESC_POS_RASTER
            return SavedPrinterProfile(
                id = "bt_$mac",
                name = paired?.name ?: mac,
                protocolFamily = family,
                transportMode = TransportMode.AUTO,
                bluetoothMac = mac,
                bluetoothDeviceName = paired?.name
            )
        }
        if (local.startsWith("usb:")) {
            val devId = local.removePrefix("usb:").toIntOrNull()
            val usb = usbTransport.listUsbPrinters().firstOrNull { it.deviceId == devId }
            val existing = settings.savedPrinters.firstOrNull {
                (devId != null && it.usbDeviceId == devId) ||
                    (usb != null && it.usbVendorId == usb.vendorId && it.usbProductId == usb.productId)
            }
            if (existing != null) return existing
            val family = DriverRegistry.detectProtocolForUsb(usb?.name, usb?.vendorId)
            return SavedPrinterProfile(
                id = "usb_${devId ?: 0}",
                name = usb?.name ?: "USB Thermal Printer",
                protocolFamily = family,
                transportMode = TransportMode.USB_OTG,
                usbDeviceId = devId,
                usbVendorId = usb?.vendorId,
                usbProductId = usb?.productId,
                usbDeviceName = usb?.name
            )
        }
        return settings.activePrinter
    }

    private inner class ThermalDiscoverySession : PrinterDiscoverySession() {
        override fun onStartPrinterDiscovery(priorityList: MutableList<PrinterId>) {
            publishPrinters()
        }

        override fun onStopPrinterDiscovery() = Unit

        override fun onValidatePrinters(printerIds: MutableList<PrinterId>) {
            publishPrinters()
        }

        override fun onStartPrinterStateTracking(printerId: PrinterId) {
            publishPrinters()
        }

        override fun onStopPrinterStateTracking(printerId: PrinterId) = Unit

        override fun onDestroy() = Unit

        private fun publishPrinters() {
            val settings = prefs.load()
            val printers = mutableListOf<PrinterInfo>()
            val coveredMacs = mutableSetOf<String>()
            val coveredUsbPairs = mutableSetOf<String>()
            val usbAttached = usbTransport.listUsbPrinters()
            val btEnabled = btTransport.isBluetoothEnabled()

            settings.savedPrinters.forEach { profile ->
                profile.bluetoothMac?.let { coveredMacs.add(it) }
                if (profile.usbVendorId != null && profile.usbProductId != null) {
                    coveredUsbPairs.add("${profile.usbVendorId}:${profile.usbProductId}")
                }
                val id = generatePrinterId("profile:${profile.id}")
                val status = if (profile.transportMode == TransportMode.USB_OTG) {
                    val resolved = usbTransport.resolveDeviceId(profile.usbDeviceId, profile.usbVendorId, profile.usbProductId)
                    val usbDev = usbAttached.firstOrNull { it.deviceId == resolved }
                    if (usbDev != null && usbDev.hasPermission) PrinterInfo.STATUS_IDLE else PrinterInfo.STATUS_UNAVAILABLE
                } else if (!profile.bluetoothMac.isNullOrBlank()) {
                    if (btEnabled) PrinterInfo.STATUS_IDLE else PrinterInfo.STATUS_UNAVAILABLE
                } else {
                    PrinterInfo.STATUS_UNAVAILABLE
                }
                printers.add(buildPrinterInfo(id, profile, status, settings))
            }

            btTransport.getPairedDevices()
                .filter { it.isLikelyPrinter && it.address !in coveredMacs }
                .forEach { device ->
                    val family = device.detectedProtocol ?: ProtocolFamily.ESC_POS_RASTER
                    val tempProfile = SavedPrinterProfile(
                        id = "bt_${device.address}",
                        name = device.name,
                        protocolFamily = family,
                        transportMode = TransportMode.AUTO,
                        bluetoothMac = device.address,
                        bluetoothDeviceName = device.name
                    )
                    val id = generatePrinterId("bt:${device.address}")
                    val status = if (btEnabled) PrinterInfo.STATUS_IDLE else PrinterInfo.STATUS_UNAVAILABLE
                    printers.add(buildPrinterInfo(id, tempProfile, status, settings))
                }

            usbAttached.forEach { usb ->
                val pair = "${usb.vendorId}:${usb.productId}"
                if (pair !in coveredUsbPairs) {
                    val family = DriverRegistry.detectProtocolForUsb(usb.name, usb.vendorId)
                    val tempProfile = SavedPrinterProfile(
                        id = "usb_${usb.deviceId}",
                        name = "${usb.name} (USB)",
                        protocolFamily = family,
                        transportMode = TransportMode.USB_OTG,
                        usbDeviceId = usb.deviceId,
                        usbVendorId = usb.vendorId,
                        usbProductId = usb.productId,
                        usbDeviceName = usb.name
                    )
                    val id = generatePrinterId("usb:${usb.deviceId}")
                    val status = if (usb.hasPermission) PrinterInfo.STATUS_IDLE else PrinterInfo.STATUS_UNAVAILABLE
                    printers.add(buildPrinterInfo(id, tempProfile, status, settings))
                }
            }

            if (printers.isEmpty()) {
                val fallback = SavedPrinterProfile(
                    id = "unconfigured",
                    name = "Thermal Banner Printer (Add in App)",
                    protocolFamily = ProtocolFamily.PHOMEMO_M832
                )
                val id = generatePrinterId("unconfigured")
                printers.add(buildPrinterInfo(id, fallback, PrinterInfo.STATUS_UNAVAILABLE, settings))
            }
            addPrinters(printers)
        }

        private fun buildPrinterInfo(
            id: PrinterId,
            profile: SavedPrinterProfile,
            status: Int,
            settings: DriverSettings
        ): PrinterInfo {
            val dpi = profile.dpi.coerceIn(72, 600)
            val headWidthDots = profile.headWidthDots.coerceIn(64, 4096)
            val builder = PrinterCapabilitiesInfo.Builder(id)
                .addResolution(PrintAttributes.Resolution("${dpi}dpi", "$dpi DPI", dpi, dpi), true)
                .setColorModes(PrintAttributes.COLOR_MODE_MONOCHROME, PrintAttributes.COLOR_MODE_MONOCHROME)
                .setMinMargins(PrintAttributes.Margins(0, 0, 0, 0))

            buildMediaSizeSpecs(profile, settings.customPresets).forEach { spec ->
                builder.addMediaSize(
                    PrintAttributes.MediaSize(spec.id, spec.label, spec.widthMils, spec.heightMils),
                    spec.isDefault
                )
            }

            val headInches = headWidthDots / dpi.toFloat()

            val desc = "${profile.protocolFamily.displayName} • $dpi DPI • ${String.format(Locale.US, "%.2f\"", headInches)}"
            return PrinterInfo.Builder(id, profile.name, status)
                .setCapabilities(builder.build())
                .setDescription(desc)
                .build()
        }
    }
}
