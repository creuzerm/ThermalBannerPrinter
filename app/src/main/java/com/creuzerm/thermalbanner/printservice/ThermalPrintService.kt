package com.creuzerm.thermalbanner.printservice

import android.os.ParcelFileDescriptor
import android.print.PrintAttributes
import android.print.PrintJobId
import android.print.PrinterCapabilitiesInfo
import android.print.PrinterId
import android.print.PrinterInfo
import android.printservice.PrintJob
import android.printservice.PrintService
import android.printservice.PrinterDiscoverySession
import com.creuzerm.thermalbanner.bluetooth.ThermalBluetoothTransport
import com.creuzerm.thermalbanner.bluetooth.TransportLockManager
import com.creuzerm.thermalbanner.bluetooth.TransportMode
import com.creuzerm.thermalbanner.data.CropPreset
import com.creuzerm.thermalbanner.data.DriverSettings
import com.creuzerm.thermalbanner.data.PrinterPrefs
import com.creuzerm.thermalbanner.data.SavedPrinterProfile
import com.creuzerm.thermalbanner.protocol.DriverRegistry
import com.creuzerm.thermalbanner.protocol.M832Protocol
import com.creuzerm.thermalbanner.protocol.ProtocolFamily
import com.creuzerm.thermalbanner.render.PageGeometry
import com.creuzerm.thermalbanner.render.PagedPdfSource
import com.creuzerm.thermalbanner.render.PdfBannerSource
import com.creuzerm.thermalbanner.render.streamToRaster
import com.creuzerm.thermalbanner.usb.ThermalUsbTransport
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt

/**
 * Android system [PrintService] that exposes all saved and detected thermal printers
 * simultaneously with per-printer DPI, head width, media sizes, auto-cut, and drain timeouts.
 */
class ThermalPrintService : PrintService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val activeJobs = ConcurrentHashMap<PrintJobId, Job>()
    private lateinit var prefs: PrinterPrefs
    private lateinit var btTransport: ThermalBluetoothTransport
    private lateinit var usbTransport: ThermalUsbTransport

    override fun onCreate() {
        super.onCreate()
        prefs = PrinterPrefs(applicationContext)
        btTransport = ThermalBluetoothTransport(applicationContext)
        usbTransport = ThermalUsbTransport(applicationContext)
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onCreatePrinterDiscoverySession(): PrinterDiscoverySession {
        return ThermalDiscoverySession()
    }

    override fun onRequestCancelPrintJob(printJob: PrintJob) {
        activeJobs.remove(printJob.id)?.cancel()
        if (!printJob.isCompleted && !printJob.isFailed && !printJob.isCancelled) {
            printJob.cancel()
        }
    }

    override fun onPrintJobQueued(printJob: PrintJob) {
        val settings = prefs.load()
        val profile = resolveProfileForPrinterId(printJob.info.printerId, settings)

        if (profile == null) {
            printJob.fail("No thermal printer configured. Open Thermal Banner Printer app to add a printer.")
            return
        }

        val useUsb = profile.transportMode == TransportMode.USB_OTG ||
            (profile.bluetoothMac.isNullOrBlank() && (profile.usbDeviceId != null || profile.usbVendorId != null))
        val resolvedUsbId = if (useUsb) {
            usbTransport.resolveDeviceId(profile.usbDeviceId, profile.usbVendorId, profile.usbProductId)
        } else {
            null
        }
        val mac = profile.bluetoothMac

        if (useUsb) {
            if (resolvedUsbId == null) {
                printJob.fail("USB printer \"${profile.name}\" is not connected. Plug it in and grant USB access in the app.")
                return
            }
        } else {
            if (mac.isNullOrBlank()) {
                printJob.fail("No Bluetooth address set for \"${profile.name}\". Open Thermal Banner Printer app to link it.")
                return
            }
            if (!btTransport.hasConnectPermission()) {
                printJob.fail("Bluetooth permission required. Open Thermal Banner Printer app to grant Bluetooth access.")
                return
            }
            if (!btTransport.isBluetoothEnabled()) {
                printJob.fail("Bluetooth is turned off.")
                return
            }
        }

        printJob.start()

        val job = serviceScope.launch {
            var tempPdf: File? = null
            var bannerSource: PdfBannerSource? = null
            var pagedSource: PagedPdfSource? = null
            try {
                tempPdf = withContext(Dispatchers.IO) {
                    val dataFd = printJob.document.data
                        ?: throw IllegalStateException("Print document has no PDF stream")
                    val file = File.createTempFile("thermal_print_", ".pdf", cacheDir)
                    dataFd.use { pfd ->
                        FileInputStream(pfd.fileDescriptor).use { input ->
                            FileOutputStream(file).use { output ->
                                input.copyTo(output)
                            }
                        }
                    }
                    file
                }

                val mediaId = printJob.info.attributes.mediaSize?.id
                val copies = printJob.info.copies.coerceAtLeast(1)
                val driver = profile.driver
                val capabilities = profile.capabilities
                val dpi = profile.dpi
                val headWidthDots = profile.headWidthDots

                val customPreset = mediaId?.removePrefix("CUSTOM_")?.let { id ->
                    settings.customPresets.firstOrNull { it.id == id }
                }
                val profileOption = mediaId?.removePrefix("PROFILE_")?.let { id ->
                    capabilities.paperProfiles.firstOrNull { it.id == id }
                } ?: capabilities.paperProfiles.firstOrNull { it.id == mediaId }

                val pfd = withContext(Dispatchers.IO) {
                    ParcelFileDescriptor.open(tempPdf, ParcelFileDescriptor.MODE_READ_ONLY)
                }

                if (customPreset != null && customPreset.category != M832Protocol.MediaCategory.BANNER) {
                    val isLabel = customPreset.category == M832Protocol.MediaCategory.LABEL
                    val paged = withContext(Dispatchers.IO) {
                        PagedPdfSource(
                            geometry = PageGeometry.fromCustomPreset(customPreset, dpi, headWidthDots),
                            pfd = pfd,
                            cropPreset = if (isLabel) settings.cropMode else CropPreset.FULL_PAGE,
                            alignment = customPreset.alignment,
                            horizontalOffsetMm = customPreset.horizontalOffsetMm,
                            headWidthDots = headWidthDots
                        )
                    }
                    pagedSource = paged
                    val dither = if (isLabel && settings.crispBarcodeMode) M832Protocol.DitherMode.THRESHOLD else profile.ditherMode
                    val perPageFeed = if (isLabel) profile.labelPostFeedUnits else 0
                    val totalEstimated = driver.estimatePagedJobBytes(
                        widthDots = paged.outputWidthDots,
                        pageHeightDots = paged.pageHeightDots,
                        pageCount = paged.pageCount * copies,
                        darkness = customPreset.darkness,
                        mediaType = customPreset.mediaType,
                        perPageFeedUnits = perPageFeed,
                        autoCutMode = profile.autoCutMode
                    )
                    TransportLockManager.withDeviceLock(profile.deviceLockKey) {
                        streamWithProgress(useUsb, resolvedUsbId, mac, profile, totalEstimated, printJob) { writeChunk ->
                            paged.streamToRaster(
                                mediaType = customPreset.mediaType,
                                darkness = customPreset.darkness,
                                ditherMode = dither,
                                perPageFeedUnits = perPageFeed,
                                copies = copies,
                                driver = driver,
                                autoCutMode = profile.autoCutMode,
                                bitOrderOverride = profile.bitOrderOverride
                            ) { bytes, _ -> writeChunk(bytes) }
                        }
                    }
                } else if (profileOption != null && profileOption.category != M832Protocol.MediaCategory.BANNER) {
                    val isLabel = profileOption.category == M832Protocol.MediaCategory.LABEL
                    val paged = withContext(Dispatchers.IO) {
                        PagedPdfSource(
                            geometry = PageGeometry.fromProfileOption(profileOption),
                            pfd = pfd,
                            cropPreset = if (isLabel) {
                                if (settings.smartCropLabels) settings.cropMode else CropPreset.FULL_PAGE
                            } else CropPreset.FULL_PAGE,
                            alignment = if (isLabel) profile.labelAlignment else M832Protocol.LabelAlignment.NATIVE_AUTO,
                            horizontalOffsetMm = if (isLabel) profile.labelHorizontalOffsetMm else 0f,
                            sheetLengthTrimMm = if (!isLabel) profile.fanFoldLengthTrimMm else 0f,
                            headWidthDots = headWidthDots
                        )
                    }
                    pagedSource = paged

                    val mediaType = if (isLabel) profile.labelMediaType else profile.fanFoldMediaType
                    val dither = if (isLabel && settings.crispBarcodeMode) M832Protocol.DitherMode.THRESHOLD else profile.ditherMode
                    val perPageFeed = if (isLabel) profile.labelPostFeedUnits else 0
                    val totalEstimated = driver.estimatePagedJobBytes(
                        widthDots = paged.outputWidthDots,
                        pageHeightDots = paged.pageHeightDots,
                        pageCount = paged.pageCount * copies,
                        darkness = profile.darkness,
                        mediaType = mediaType,
                        perPageFeedUnits = perPageFeed,
                        autoCutMode = profile.autoCutMode
                    )
                    TransportLockManager.withDeviceLock(profile.deviceLockKey) {
                        streamWithProgress(useUsb, resolvedUsbId, mac, profile, totalEstimated, printJob) { writeChunk ->
                            paged.streamToRaster(
                                mediaType = mediaType,
                                darkness = profile.darkness,
                                ditherMode = dither,
                                perPageFeedUnits = perPageFeed,
                                copies = copies,
                                driver = driver,
                                autoCutMode = profile.autoCutMode,
                                bitOrderOverride = profile.bitOrderOverride
                            ) { bytes, _ -> writeChunk(bytes) }
                        }
                    }
                } else {
                    val rollOverride = mediaId?.removePrefix("ROLL_")?.let { rId ->
                        capabilities.rollWidths.firstOrNull { it.id == rId }?.widthDots
                    }
                    val targetWidthDots = customPreset?.widthDotsFor(dpi, headWidthDots)
                        ?: rollOverride
                        ?: profile.activeRollWidthDots.coerceIn(64, maxOf(headWidthDots, profile.activeRollWidthDots))

                    val banner = withContext(Dispatchers.IO) {
                        PdfBannerSource(
                            widthDots = targetWidthDots,
                            pfd = pfd,
                            seamlessStitch = settings.pdfStitchTrimMargins,
                            autoRotateLandscapePages = settings.pdfAutoRotateLandscape,
                            dpi = dpi
                        )
                    }
                    bannerSource = banner

                    val totalEstimated = driver.estimateJobBytes(
                        widthDots = banner.widthDots,
                        totalHeightDots = banner.totalHeightDots,
                        blockMode = profile.blockMode,
                        darkness = profile.darkness,
                        tearFeedUnits = profile.tearFeedUnits,
                        autoCutMode = profile.autoCutMode
                    )
                    val cooldownLines = profile.cooldownEveryFeet * 12 * dpi
                    TransportLockManager.withDeviceLock(profile.deviceLockKey) {
                        streamWithProgress(useUsb, resolvedUsbId, mac, profile, totalEstimated, printJob) { writeChunk ->
                            banner.streamToRaster(
                                darkness = profile.darkness,
                                blockMode = profile.blockMode,
                                ditherMode = profile.ditherMode,
                                tearFeedUnits = profile.tearFeedUnits,
                                cooldownEveryLines = cooldownLines,
                                cooldownSeconds = profile.cooldownSeconds,
                                onCooldownPause = { sec -> delay(sec * 1000L) },
                                driver = driver,
                                autoCutMode = profile.autoCutMode,
                                bitOrderOverride = profile.bitOrderOverride
                            ) { bytes, _ -> writeChunk(bytes) }
                        }
                    }
                }

                if (printJob.isStarted) {
                    printJob.complete()
                }
            } catch (t: Throwable) {
                if (t is kotlinx.coroutines.CancellationException) {
                    if (!printJob.isCancelled) printJob.cancel()
                } else {
                    if (printJob.isStarted || printJob.isQueued) {
                        printJob.fail(t.message ?: "Print failed")
                    }
                }
            } finally {
                activeJobs.remove(printJob.id)
                bannerSource?.close()
                pagedSource?.close()
                tempPdf?.delete()
            }
        }
        activeJobs[printJob.id] = job
    }

    private suspend fun streamWithProgress(
        useUsb: Boolean,
        usbDeviceId: Int?,
        mac: String?,
        profile: SavedPrinterProfile,
        totalEstimated: Long,
        printJob: PrintJob,
        produceStream: suspend (writeChunk: suspend (ByteArray) -> Unit) -> Unit
    ) {
        var lastUiProgress = -1f
        val progressCb: (Long, Long, Float) -> Unit = { sent, total, _ ->
            val fraction = (sent.toFloat() / total.coerceAtLeast(1L).toFloat()).coerceIn(0f, 1f)
            if (fraction - lastUiProgress >= 0.02f || fraction >= 0.99f) {
                lastUiProgress = fraction
                serviceScope.launch {
                    if (printJob.isStarted) {
                        printJob.setProgress(fraction)
                    }
                }
            }
        }
        if (useUsb && usbDeviceId != null) {
            usbTransport.sendStream(
                deviceId = usbDeviceId,
                totalEstimatedBytes = totalEstimated,
                pacingDelayMs = profile.pacingDelayMs,
                onProgress = progressCb,
                onLog = {},
                produceStream = produceStream
            )
        } else if (!mac.isNullOrBlank()) {
            btTransport.sendStream(
                macAddress = mac,
                transportMode = profile.transportMode,
                totalEstimatedBytes = totalEstimated,
                pacingDelayMs = profile.pacingDelayMs,
                drainSeconds = profile.disconnectTimeoutSec,
                preferredBleCharHints = profile.bleCharHints,
                onProgress = progressCb,
                onLog = {},
                produceStream = produceStream
            )
        }
    }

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
            val family = DriverRegistry.detectProtocolForBluetoothName(usb?.name) ?: ProtocolFamily.PHOMEMO_M832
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
                    val family = DriverRegistry.detectProtocolForBluetoothName(usb.name) ?: ProtocolFamily.PHOMEMO_M832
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
            val rollWidthDots = profile.activeRollWidthDots.coerceIn(64, maxOf(headWidthDots, profile.activeRollWidthDots))
            val rollInches = rollWidthDots / dpi.toFloat()
            val rollMils = (rollInches * 1000f).roundToInt().coerceIn(500, 9000)
            val capabilities = profile.capabilities

            val builder = PrinterCapabilitiesInfo.Builder(id)
                .addResolution(PrintAttributes.Resolution("${dpi}dpi", "$dpi DPI", dpi, dpi), true)
                .setColorModes(PrintAttributes.COLOR_MODE_MONOCHROME, PrintAttributes.COLOR_MODE_MONOCHROME)
                .setMinMargins(PrintAttributes.Margins(0, 0, 0, 0))

            if (rollInches >= 6.0f) {
                builder
                    .addMediaSize(PrintAttributes.MediaSize("BANNER_3FT", "${String.format(Locale.US, "%.2f\"", rollInches)} × 3 ft Banner", rollMils, 36000), true)
                    .addMediaSize(PrintAttributes.MediaSize("BANNER_2FT", "${String.format(Locale.US, "%.2f\"", rollInches)} × 2 ft Banner", rollMils, 24000), false)
                    .addMediaSize(PrintAttributes.MediaSize("BANNER_4FT", "${String.format(Locale.US, "%.2f\"", rollInches)} × 4 ft Banner", rollMils, 48000), false)
                    .addMediaSize(PrintAttributes.MediaSize("BANNER_6FT", "${String.format(Locale.US, "%.2f\"", rollInches)} × 6 ft Banner", rollMils, 72000), false)
                    .addMediaSize(PrintAttributes.MediaSize("BANNER_10FT", "${String.format(Locale.US, "%.2f\"", rollInches)} × 10 ft Banner", rollMils, 120000), false)
                    .addMediaSize(PrintAttributes.MediaSize("BANNER_15FT", "${String.format(Locale.US, "%.2f\"", rollInches)} × 15 ft Banner", rollMils, 180000), false)
                    .addMediaSize(PrintAttributes.MediaSize("BANNER_32FT", "${String.format(Locale.US, "%.2f\"", rollInches)} × 32 ft Full Roll", rollMils, 384000), false)
            } else {
                builder
                    .addMediaSize(PrintAttributes.MediaSize("BANNER_1FT", "${String.format(Locale.US, "%.2f\"", rollInches)} × 1 ft Roll", rollMils, 12000), true)
                    .addMediaSize(PrintAttributes.MediaSize("BANNER_6IN", "${String.format(Locale.US, "%.2f\"", rollInches)} × 6\" Strip", rollMils, 6000), false)
                    .addMediaSize(PrintAttributes.MediaSize("BANNER_2FT", "${String.format(Locale.US, "%.2f\"", rollInches)} × 2 ft Banner", rollMils, 24000), false)
                    .addMediaSize(PrintAttributes.MediaSize("BANNER_3FT", "${String.format(Locale.US, "%.2f\"", rollInches)} × 3 ft Banner", rollMils, 36000), false)
                    .addMediaSize(PrintAttributes.MediaSize("BANNER_5FT", "${String.format(Locale.US, "%.2f\"", rollInches)} × 5 ft Banner", rollMils, 60000), false)
                    .addMediaSize(PrintAttributes.MediaSize("BANNER_10FT", "${String.format(Locale.US, "%.2f\"", rollInches)} × 10 ft Banner", rollMils, 120000), false)
            }

            capabilities.rollWidths.drop(1).forEach { roll ->
                val rwMils = (roll.widthInches * 1000f).roundToInt().coerceIn(500, 9000)
                builder.addMediaSize(
                    PrintAttributes.MediaSize("ROLL_${roll.id}", "${roll.displayName} × 3 ft", rwMils, 36000),
                    false
                )
            }

            capabilities.paperProfiles
                .filter { it.category != M832Protocol.MediaCategory.BANNER && it.pageHeightDots != null }
                .forEach { p ->
                    val wMils = (p.widthInches * 1000f).roundToInt().coerceIn(500, 9000)
                    val hMils = ((p.heightInches ?: 3f) * 1000f).roundToInt().coerceIn(500, 384000)
                    builder.addMediaSize(
                        PrintAttributes.MediaSize("PROFILE_${p.id}", p.displayName, wMils, hMils),
                        false
                    )
                }

            val headInches = headWidthDots / dpi.toFloat()
            settings.customPresets
                .filter { it.widthInches <= headInches + 0.1f }
                .forEach { custom ->
                    val wMils = (custom.widthInches * 1000f).roundToInt().coerceIn(500, 9000)
                    val hMils = (custom.heightInches * 1000f).roundToInt().coerceIn(500, 384000)
                    builder.addMediaSize(
                        PrintAttributes.MediaSize("CUSTOM_${custom.id}", custom.name, wMils, hMils),
                        false
                    )
                }

            val desc = "${profile.protocolFamily.displayName} • $dpi DPI • ${String.format(Locale.US, "%.2f\"", headInches)}"
            return PrinterInfo.Builder(id, profile.name, status)
                .setCapabilities(builder.build())
                .setDescription(desc)
                .build()
        }
    }
}
