package com.creuzerm.thermalbanner.data

import android.content.Context
import com.creuzerm.thermalbanner.bluetooth.BluetoothDrainPolicy
import com.creuzerm.thermalbanner.bluetooth.TransportMode
import com.creuzerm.thermalbanner.protocol.AutoCutMode
import com.creuzerm.thermalbanner.protocol.BitOrder
import com.creuzerm.thermalbanner.protocol.DriverRegistry
import com.creuzerm.thermalbanner.protocol.M832Protocol
import com.creuzerm.thermalbanner.protocol.M832Protocol.BlockMode
import com.creuzerm.thermalbanner.protocol.M832Protocol.Darkness
import com.creuzerm.thermalbanner.protocol.M832Protocol.DitherMode
import com.creuzerm.thermalbanner.protocol.M832Protocol.LabelAlignment
import com.creuzerm.thermalbanner.protocol.M832Protocol.MediaCategory
import com.creuzerm.thermalbanner.protocol.M832Protocol.MediaType
import com.creuzerm.thermalbanner.protocol.M832Protocol.RollWidth
import com.creuzerm.thermalbanner.protocol.PhomemoM832Driver
import com.creuzerm.thermalbanner.protocol.PrinterCapabilities
import com.creuzerm.thermalbanner.protocol.ProtocolFamily
import com.creuzerm.thermalbanner.protocol.ThermalProtocolDriver
import com.creuzerm.thermalbanner.render.SystemPrintLengthMode
import com.creuzerm.thermalbanner.render.TextPrintMode
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import kotlin.math.roundToInt

enum class CropPreset(val displayName: String) {
    AUTO_SMART("Auto Smart"),
    FULL_PAGE("Full Page"),
    TOP_HALF("Top 1/2"),
    BOTTOM_HALF("Bottom 1/2"),
    LEFT_HALF("Left 1/2"),
    RIGHT_HALF("Right 1/2"),
    MANUAL("Manual Box")
}

data class CustomMediaPreset(
    val id: String,
    val name: String,
    val widthMm: Float,
    val heightMm: Float,
    val category: MediaCategory = MediaCategory.LABEL,
    val mediaType: MediaType = MediaType.GAP_LABEL,
    val alignment: LabelAlignment = LabelAlignment.NATIVE_AUTO,
    val horizontalOffsetMm: Float = 0f,
    val darkness: Darkness = Darkness.DEFAULT
) {
    val widthDots: Int get() = widthDotsFor(M832Protocol.DPI, 2552)
    val heightDots: Int get() = heightDotsFor(M832Protocol.DPI)
    val widthInches: Float get() = widthMm / 25.4f
    val heightInches: Float get() = heightMm / 25.4f

    fun widthDotsFor(dpi: Int, maxWidthDots: Int = Int.MAX_VALUE): Int {
        val safeMax = maxWidthDots.coerceAtLeast(64)
        return (widthMm * dpi.coerceIn(72, 600) / 25.4f).roundToInt().coerceIn(64, safeMax)
    }

    fun heightDotsFor(dpi: Int): Int {
        val safeDpi = dpi.coerceIn(72, 600)
        return (heightMm * safeDpi / 25.4f).roundToInt().coerceIn(64, 32 * 12 * safeDpi)
    }

    companion object {
        fun listToJson(list: List<CustomMediaPreset>): String {
            val arr = JSONArray()
            for (p in list) {
                arr.put(
                    JSONObject().apply {
                        put("id", p.id)
                        put("name", p.name)
                        put("widthMm", p.widthMm.toDouble())
                        put("heightMm", p.heightMm.toDouble())
                        put("category", p.category.name)
                        put("mediaType", p.mediaType.name)
                        put("alignment", p.alignment.name)
                        put("offsetMm", p.horizontalOffsetMm.toDouble())
                        put("darkness", p.darkness.name)
                    }
                )
            }
            return arr.toString()
        }

        fun listFromJson(raw: String?): List<CustomMediaPreset> {
            if (raw.isNullOrBlank()) return emptyList()
            return runCatching {
                val arr = JSONArray(raw)
                buildList {
                    for (i in 0 until arr.length()) {
                        // One damaged entry is skipped instead of emptying the whole list.
                        runCatching {
                            val o = arr.getJSONObject(i)
                            add(
                                CustomMediaPreset(
                                    id = o.getString("id"),
                                    name = o.getString("name"),
                                    widthMm = o.getDouble("widthMm").toFloat(),
                                    heightMm = o.getDouble("heightMm").toFloat(),
                                    category = runCatching { MediaCategory.valueOf(o.getString("category")) }
                                        .getOrDefault(MediaCategory.LABEL),
                                    mediaType = runCatching { MediaType.valueOf(o.getString("mediaType")) }
                                        .getOrDefault(MediaType.GAP_LABEL),
                                    alignment = runCatching { LabelAlignment.valueOf(o.getString("alignment")) }
                                        .getOrDefault(LabelAlignment.NATIVE_AUTO),
                                    horizontalOffsetMm = o.optDouble("offsetMm", 0.0).toFloat(),
                                    darkness = runCatching { Darkness.valueOf(o.getString("darkness")) }
                                        .getOrDefault(Darkness.DEFAULT)
                                )
                            )
                        }
                    }
                }
            }.getOrDefault(emptyList())
        }
    }
}

data class SavedPrinterProfile(
    val id: String = UUID.randomUUID().toString().take(8),
    val name: String,
    val protocolFamily: ProtocolFamily = ProtocolFamily.PHOMEMO_M832,
    val transportMode: TransportMode = TransportMode.AUTO,
    val bluetoothMac: String? = null,
    val bluetoothDeviceName: String? = null,
    val usbDeviceId: Int? = null,
    val usbVendorId: Int? = null,
    val usbProductId: Int? = null,
    val usbDeviceName: String? = null,
    val dpi: Int = protocolFamily.defaultDpi,
    val headWidthDots: Int = protocolFamily.defaultHeadWidthDots,
    val activeRollWidthDots: Int = headWidthDots,
    val disconnectTimeoutSec: Int = protocolFamily.defaultDisconnectTimeoutSec,
    val autoDynamicDrain: Boolean = true,
    val estimatedSpeedMmPerSec: Int = protocolFamily.defaultEstimatedSpeedMmPerSec,
    val keepConnected: Boolean = false,
    val idleDisconnectMinutes: Int = 3,
    val autoCutMode: AutoCutMode = protocolFamily.defaultAutoCut,
    val bitOrderOverride: BitOrder? = null,
    val bleCharUuidHint: String? = null,
    val darkness: Darkness = Darkness.DEFAULT,
    val ditherMode: DitherMode = DitherMode.FLOYD_STEINBERG,
    val blockMode: BlockMode = protocolFamily.defaultBlockMode,
    val pacingDelayMs: Long = 4L,
    val tearFeedUnits: Int = 3,
    val cooldownEveryFeet: Int = 0,
    val cooldownSeconds: Int = 5,
    val fanFoldMediaType: MediaType = MediaType.BLACK_MARK,
    val labelMediaType: MediaType = MediaType.GAP_LABEL,
    val labelAlignment: LabelAlignment = LabelAlignment.NATIVE_AUTO,
    val labelHorizontalOffsetMm: Float = 0f,
    val fanFoldLengthTrimMm: Float = 0f,
    val labelPostFeedUnits: Int = 0
) {
    val hasEndpoint: Boolean
        get() = if (transportMode == TransportMode.USB_OTG) {
            usbDeviceId != null || (usbVendorId != null && usbProductId != null)
        } else {
            !bluetoothMac.isNullOrBlank() || usbDeviceId != null
        }

    val deviceLockKey: String
        get() = when {
            transportMode == TransportMode.USB_OTG && usbVendorId != null && usbProductId != null ->
                "usb:${"%04x".format(usbVendorId)}:${"%04x".format(usbProductId)}:${usbDeviceId ?: 0}"
            transportMode == TransportMode.USB_OTG && usbDeviceId != null ->
                "usb:$usbDeviceId"
            !bluetoothMac.isNullOrBlank() -> "bt:$bluetoothMac"
            else -> "profile:$id"
        }

    val effectiveRollWidthInches: Float
        get() = activeRollWidthDots.coerceAtLeast(64) / dpi.coerceIn(72, 600).toFloat()

    val bleCharHints: List<String>
        get() = buildList {
            bleCharUuidHint?.trim()?.takeIf { it.isNotBlank() }?.let { add(it.lowercase()) }
            addAll(protocolFamily.defaultBleCharHints)
        }.distinct()

    val driver: ThermalProtocolDriver
        get() = DriverRegistry.driverFor(protocolFamily)

    val capabilities: PrinterCapabilities
        get() = driver.capabilitiesFor(dpi, headWidthDots)

    companion object {
        fun fromTemplate(template: DriverRegistry.PrinterTemplate, customName: String? = null): SavedPrinterProfile {
            return SavedPrinterProfile(
                name = customName?.takeIf { it.isNotBlank() } ?: template.displayName,
                protocolFamily = template.protocolFamily,
                transportMode = template.preferredTransport,
                dpi = template.dpi,
                headWidthDots = template.headWidthDots,
                activeRollWidthDots = template.headWidthDots,
                disconnectTimeoutSec = template.disconnectTimeoutSec,
                autoDynamicDrain = true,
                estimatedSpeedMmPerSec = template.estimatedSpeedMmPerSec,
                keepConnected = false,
                idleDisconnectMinutes = 3,
                autoCutMode = template.autoCutMode,
                blockMode = template.blockMode
            )
        }

        fun listToJson(list: List<SavedPrinterProfile>): String {
            val arr = JSONArray()
            for (p in list) {
                arr.put(
                    JSONObject().apply {
                        put("id", p.id)
                        put("name", p.name)
                        put("protocolFamily", p.protocolFamily.name)
                        put("transportMode", p.transportMode.name)
                        put("bluetoothMac", p.bluetoothMac ?: JSONObject.NULL)
                        put("bluetoothDeviceName", p.bluetoothDeviceName ?: JSONObject.NULL)
                        put("usbDeviceId", p.usbDeviceId ?: JSONObject.NULL)
                        put("usbVendorId", p.usbVendorId ?: JSONObject.NULL)
                        put("usbProductId", p.usbProductId ?: JSONObject.NULL)
                        put("usbDeviceName", p.usbDeviceName ?: JSONObject.NULL)
                        put("dpi", p.dpi)
                        put("headWidthDots", p.headWidthDots)
                        put("activeRollWidthDots", p.activeRollWidthDots)
                        put("disconnectTimeoutSec", p.disconnectTimeoutSec)
                        put("autoDynamicDrain", p.autoDynamicDrain)
                        put("estimatedSpeedMmPerSec", p.estimatedSpeedMmPerSec)
                        put("keepConnected", p.keepConnected)
                        put("idleDisconnectMinutes", p.idleDisconnectMinutes)
                        put("autoCutMode", p.autoCutMode.name)
                        put("bitOrderOverride", p.bitOrderOverride?.name ?: JSONObject.NULL)
                        put("bleCharUuidHint", p.bleCharUuidHint ?: JSONObject.NULL)
                        put("darkness", p.darkness.name)
                        put("ditherMode", p.ditherMode.name)
                        put("blockMode", p.blockMode.name)
                        put("pacingDelayMs", p.pacingDelayMs)
                        put("tearFeedUnits", p.tearFeedUnits)
                        put("cooldownEveryFeet", p.cooldownEveryFeet)
                        put("cooldownSeconds", p.cooldownSeconds)
                        put("fanFoldMediaType", p.fanFoldMediaType.name)
                        put("labelMediaType", p.labelMediaType.name)
                        put("labelAlignment", p.labelAlignment.name)
                        put("labelHorizontalOffsetMm", p.labelHorizontalOffsetMm.toDouble())
                        put("fanFoldLengthTrimMm", p.fanFoldLengthTrimMm.toDouble())
                        put("labelPostFeedUnits", p.labelPostFeedUnits)
                    }
                )
            }
            return arr.toString()
        }

        fun listFromJson(raw: String?): List<SavedPrinterProfile> {
            if (raw.isNullOrBlank()) return emptyList()
            return runCatching {
                val arr = JSONArray(raw)
                buildList {
                    for (i in 0 until arr.length()) {
                        // One damaged entry is skipped instead of emptying the whole list.
                        runCatching {
                            val o = arr.getJSONObject(i)
                            val family = runCatching { ProtocolFamily.valueOf(o.getString("protocolFamily")) }
                                .getOrDefault(ProtocolFamily.PHOMEMO_M832)
                            val dpi = o.optInt("dpi", family.defaultDpi).coerceIn(72, 600)
                            val headDots = o.optInt("headWidthDots", family.defaultHeadWidthDots).coerceIn(64, 4096)
                            val rollDots = o.optInt("activeRollWidthDots", headDots).coerceIn(64, 4096)
                            add(
                                SavedPrinterProfile(
                                    id = o.getString("id"),
                                    name = o.getString("name"),
                                    protocolFamily = family,
                                    transportMode = runCatching { TransportMode.valueOf(o.optString("transportMode")) }
                                        .getOrDefault(TransportMode.AUTO),
                                    bluetoothMac = o.optString("bluetoothMac", "").takeIf { it.isNotBlank() && it != "null" },
                                    bluetoothDeviceName = o.optString("bluetoothDeviceName", "").takeIf { it.isNotBlank() && it != "null" },
                                    usbDeviceId = if (o.isNull("usbDeviceId")) null else o.optInt("usbDeviceId", -1).takeIf { it >= 0 },
                                    usbVendorId = if (o.isNull("usbVendorId")) null else o.optInt("usbVendorId", -1).takeIf { it >= 0 },
                                    usbProductId = if (o.isNull("usbProductId")) null else o.optInt("usbProductId", -1).takeIf { it >= 0 },
                                    usbDeviceName = o.optString("usbDeviceName", "").takeIf { it.isNotBlank() && it != "null" },
                                    dpi = dpi,
                                    headWidthDots = headDots,
                                    activeRollWidthDots = rollDots,
                                    disconnectTimeoutSec = o.optInt("disconnectTimeoutSec", family.defaultDisconnectTimeoutSec)
                                        .coerceIn(0, BluetoothDrainPolicy.MAX_MANUAL_DRAIN_SEC),
                                    autoDynamicDrain = o.optBoolean("autoDynamicDrain", true),
                                    estimatedSpeedMmPerSec = o.optInt("estimatedSpeedMmPerSec", family.defaultEstimatedSpeedMmPerSec)
                                        .coerceIn(BluetoothDrainPolicy.MIN_SPEED_MM_PER_SEC, BluetoothDrainPolicy.MAX_SPEED_MM_PER_SEC),
                                    keepConnected = o.optBoolean("keepConnected", false),
                                    idleDisconnectMinutes = o.optInt("idleDisconnectMinutes", 3)
                                        .coerceIn(BluetoothDrainPolicy.MIN_IDLE_MINUTES, BluetoothDrainPolicy.MAX_IDLE_MINUTES),
                                    autoCutMode = runCatching { AutoCutMode.valueOf(o.optString("autoCutMode")) }
                                        .getOrDefault(family.defaultAutoCut),
                                    bitOrderOverride = o.optString("bitOrderOverride", "").takeIf { it.isNotBlank() && it != "null" }?.let { rawOrder ->
                                        runCatching { BitOrder.valueOf(rawOrder) }.getOrNull()
                                    },
                                    bleCharUuidHint = o.optString("bleCharUuidHint", "").takeIf { it.isNotBlank() && it != "null" },
                                    darkness = runCatching { Darkness.valueOf(o.optString("darkness")) }
                                        .getOrDefault(Darkness.DEFAULT),
                                    ditherMode = runCatching { DitherMode.valueOf(o.optString("ditherMode")) }
                                        .getOrDefault(DitherMode.FLOYD_STEINBERG),
                                    blockMode = runCatching { BlockMode.valueOf(o.optString("blockMode")) }
                                        .getOrDefault(family.defaultBlockMode),
                                    pacingDelayMs = o.optLong("pacingDelayMs", 4L).coerceIn(0L, 30L),
                                    tearFeedUnits = o.optInt("tearFeedUnits", 3).coerceIn(0, 10),
                                    cooldownEveryFeet = o.optInt("cooldownEveryFeet", 0).coerceIn(0, 10),
                                    cooldownSeconds = o.optInt("cooldownSeconds", 5).coerceIn(2, 15),
                                    fanFoldMediaType = runCatching { MediaType.valueOf(o.optString("fanFoldMediaType")) }
                                        .getOrDefault(MediaType.BLACK_MARK),
                                    labelMediaType = runCatching { MediaType.valueOf(o.optString("labelMediaType")) }
                                        .getOrDefault(MediaType.GAP_LABEL),
                                    labelAlignment = runCatching { LabelAlignment.valueOf(o.optString("labelAlignment")) }
                                        .getOrDefault(LabelAlignment.NATIVE_AUTO),
                                    labelHorizontalOffsetMm = o.optDouble("labelHorizontalOffsetMm", 0.0).toFloat().coerceIn(-15f, 15f),
                                    fanFoldLengthTrimMm = o.optDouble("fanFoldLengthTrimMm", 0.0).toFloat().coerceIn(-10f, 10f),
                                    labelPostFeedUnits = o.optInt("labelPostFeedUnits", 0).coerceIn(0, 6)
                                )
                            )
                        }
                    }
                }
            }.getOrDefault(emptyList())
        }
    }
}

data class DriverSettings(
    val printerMac: String? = null,
    val printerName: String? = null,
    val selectedUsbDeviceId: Int? = null,
    val transportMode: TransportMode = TransportMode.AUTO,
    val rollWidth: RollWidth = RollWidth.LETTER_SAFE,
    val darkness: Darkness = Darkness.DEFAULT,
    val ditherMode: DitherMode = DitherMode.FLOYD_STEINBERG,
    val blockMode: BlockMode = BlockMode.SEAMLESS,
    val pacingDelayMs: Long = 4L,
    val tearFeedUnits: Int = 3,
    val drainSeconds: Int = 8,
    val autoDynamicDrain: Boolean = true,
    val estimatedSpeedMmPerSec: Int = 18,
    val keepConnected: Boolean = false,
    val idleDisconnectMinutes: Int = 3,
    val cooldownEveryFeet: Int = 0,
    val cooldownSeconds: Int = 5,
    val pdfStitchTrimMargins: Boolean = true,
    val pdfAutoRotateLandscape: Boolean = false,
    // Fan-fold & Label settings
    val fanFoldMediaType: MediaType = MediaType.BLACK_MARK,
    val labelMediaType: MediaType = MediaType.GAP_LABEL,
    val labelAlignment: LabelAlignment = LabelAlignment.NATIVE_AUTO,
    val labelHorizontalOffsetMm: Float = 0f,
    val fanFoldLengthTrimMm: Float = 0f,
    val smartCropLabels: Boolean = true,
    val cropMode: CropPreset = CropPreset.AUTO_SMART,
    val crispBarcodeMode: Boolean = true,
    val labelPostFeedUnits: Int = 0,
    val customPresets: List<CustomMediaPreset> = emptyList(),
    val sharedTextDefaultMode: TextPrintMode = TextPrintMode.BANNER,
    /** Banner length for jobs from Android's Print dialog. */
    val systemPrintLengthMode: SystemPrintLengthMode = SystemPrintLengthMode.KEEP_SHAPE,
    val showHelpHints: Boolean = true,
    /** False = Easy Mode (default): plain wording, everyday controls only. */
    val advancedMode: Boolean = false,
    // Multi-printer roster
    val savedPrinters: List<SavedPrinterProfile> = emptyList(),
    val activePrinterId: String? = null
) {
    val activePrinter: SavedPrinterProfile?
        get() = savedPrinters.firstOrNull { it.id == activePrinterId } ?: savedPrinters.firstOrNull()

    val effectiveDpi: Int
        get() = activePrinter?.dpi ?: M832Protocol.DPI

    val effectiveHeadWidthDots: Int
        get() = activePrinter?.headWidthDots ?: M832Protocol.FULL_HEAD_WIDTH_DOTS

    val effectiveRollWidthDots: Int
        get() = activePrinter?.activeRollWidthDots ?: rollWidth.widthDots

    val effectiveRollWidthInches: Float
        get() = effectiveRollWidthDots / effectiveDpi.toFloat()

    val effectiveDriver: ThermalProtocolDriver
        get() = activePrinter?.driver ?: PhomemoM832Driver

    val effectiveCapabilities: PrinterCapabilities
        get() = effectiveDriver.capabilitiesFor(effectiveDpi, effectiveHeadWidthDots)

    val effectiveDarkness: Darkness
        get() = activePrinter?.darkness ?: darkness

    val effectiveDitherMode: DitherMode
        get() = activePrinter?.ditherMode ?: ditherMode

    val effectiveBlockMode: BlockMode
        get() = activePrinter?.blockMode ?: blockMode

    val effectivePacingDelayMs: Long
        get() = activePrinter?.pacingDelayMs ?: pacingDelayMs

    val effectiveTearFeedUnits: Int
        get() = activePrinter?.tearFeedUnits ?: tearFeedUnits

    val effectiveDisconnectTimeoutSec: Int
        get() = activePrinter?.disconnectTimeoutSec ?: drainSeconds

    val effectiveAutoDynamicDrain: Boolean
        get() = activePrinter?.autoDynamicDrain ?: autoDynamicDrain

    val effectiveEstimatedSpeedMmPerSec: Int
        get() = activePrinter?.estimatedSpeedMmPerSec ?: estimatedSpeedMmPerSec

    val effectiveKeepConnected: Boolean
        get() = activePrinter?.keepConnected ?: keepConnected

    val effectiveIdleDisconnectMinutes: Int
        get() = activePrinter?.idleDisconnectMinutes ?: idleDisconnectMinutes

    val effectiveAutoCutMode: AutoCutMode
        get() = activePrinter?.autoCutMode ?: AutoCutMode.DISABLED

    val effectiveBitOrderOverride: BitOrder?
        get() = activePrinter?.bitOrderOverride

    val effectiveCooldownEveryFeet: Int
        get() = activePrinter?.cooldownEveryFeet ?: cooldownEveryFeet

    val effectiveCooldownSeconds: Int
        get() = activePrinter?.cooldownSeconds ?: cooldownSeconds

    val effectiveFanFoldMediaType: MediaType
        get() = activePrinter?.fanFoldMediaType ?: fanFoldMediaType

    val effectiveLabelMediaType: MediaType
        get() = activePrinter?.labelMediaType ?: labelMediaType

    val effectiveLabelAlignment: LabelAlignment
        get() = activePrinter?.labelAlignment ?: labelAlignment

    val effectiveLabelHorizontalOffsetMm: Float
        get() = activePrinter?.labelHorizontalOffsetMm ?: labelHorizontalOffsetMm

    val effectiveFanFoldLengthTrimMm: Float
        get() = activePrinter?.fanFoldLengthTrimMm ?: fanFoldLengthTrimMm

    val effectiveLabelPostFeedUnits: Int
        get() = activePrinter?.labelPostFeedUnits ?: labelPostFeedUnits
}

class PrinterPrefs(context: Context) {
    private val prefs = context.getSharedPreferences("thermal_banner_prefs", Context.MODE_PRIVATE)

    fun load(): DriverSettings {
        val usbId = if (prefs.contains("selected_usb_id")) prefs.getInt("selected_usb_id", -1).takeIf { it >= 0 } else null
        val printerMac = prefs.getString("printer_mac", null)
        val printerName = prefs.getString("printer_name", null)
        val transportMode = enumValueOrDefault(prefs.getString("transport_mode", null), TransportMode.AUTO)
        val rollWidth = enumValueOrDefault(prefs.getString("roll_width", null), RollWidth.LETTER_SAFE)
        val darkness = enumValueOrDefault(prefs.getString("darkness", null), Darkness.DEFAULT)
        val ditherMode = enumValueOrDefault(prefs.getString("dither_mode", null), DitherMode.FLOYD_STEINBERG)
        val blockMode = enumValueOrDefault(prefs.getString("block_mode", null), BlockMode.SEAMLESS)
        val pacingDelayMs = prefs.getLong("pacing_delay_ms", 4L).coerceIn(0L, 30L)
        val tearFeedUnits = prefs.getInt("tear_feed_units", 3).coerceIn(0, 10)
        val drainSeconds = prefs.getInt("drain_seconds", 8).coerceIn(0, BluetoothDrainPolicy.MAX_MANUAL_DRAIN_SEC)
        val autoDynamicDrain = prefs.getBoolean("auto_dynamic_drain", true)
        val estimatedSpeedMmPerSec = prefs.getInt("est_speed_mm_s", 18)
            .coerceIn(BluetoothDrainPolicy.MIN_SPEED_MM_PER_SEC, BluetoothDrainPolicy.MAX_SPEED_MM_PER_SEC)
        val keepConnected = prefs.getBoolean("keep_connected", false)
        val idleDisconnectMinutes = prefs.getInt("idle_disconnect_min", 3)
            .coerceIn(BluetoothDrainPolicy.MIN_IDLE_MINUTES, BluetoothDrainPolicy.MAX_IDLE_MINUTES)
        val cooldownEveryFeet = prefs.getInt("cooldown_every_feet", 0).coerceIn(0, 10)
        val cooldownSeconds = prefs.getInt("cooldown_seconds", 5).coerceIn(2, 15)
        val fanFoldMediaType = enumValueOrDefault(prefs.getString("fanfold_media_type", null), MediaType.BLACK_MARK)
        val labelMediaType = enumValueOrDefault(prefs.getString("label_media_type", null), MediaType.GAP_LABEL)
        val labelAlignment = enumValueOrDefault(prefs.getString("label_alignment", null), LabelAlignment.NATIVE_AUTO)
        val labelHorizontalOffsetMm = prefs.getFloat("label_h_offset_mm", 0f).coerceIn(-15f, 15f)
        val fanFoldLengthTrimMm = prefs.getFloat("fanfold_trim_mm", 0f).coerceIn(-10f, 10f)
        val labelPostFeedUnits = prefs.getInt("label_post_feed_units", 0).coerceIn(0, 6)

        val rawSaved = prefs.getString("saved_printers_json", null)
        var savedPrinters = SavedPrinterProfile.listFromJson(rawSaved)
        var activePrinterId = prefs.getString("active_printer_id", null)

        if (rawSaved.isNullOrBlank() && (!printerMac.isNullOrBlank() || usbId != null)) {
            val detected = DriverRegistry.detectProtocolForBluetoothName(printerName) ?: ProtocolFamily.PHOMEMO_M832
            val headDots = if (detected == ProtocolFamily.PHOMEMO_M832) 2352 else detected.defaultHeadWidthDots
            val rollDots = if (detected == ProtocolFamily.PHOMEMO_M832) rollWidth.widthDots else headDots
            val migrated = SavedPrinterProfile(
                name = printerName?.takeIf { it.isNotBlank() } ?: detected.displayName,
                protocolFamily = detected,
                transportMode = transportMode,
                bluetoothMac = printerMac,
                bluetoothDeviceName = printerName,
                usbDeviceId = usbId,
                dpi = detected.defaultDpi,
                headWidthDots = headDots,
                activeRollWidthDots = rollDots,
                disconnectTimeoutSec = drainSeconds,
                autoDynamicDrain = autoDynamicDrain,
                estimatedSpeedMmPerSec = estimatedSpeedMmPerSec,
                keepConnected = keepConnected,
                idleDisconnectMinutes = idleDisconnectMinutes,
                autoCutMode = detected.defaultAutoCut,
                darkness = darkness,
                ditherMode = ditherMode,
                blockMode = blockMode,
                pacingDelayMs = pacingDelayMs,
                tearFeedUnits = tearFeedUnits,
                cooldownEveryFeet = cooldownEveryFeet,
                cooldownSeconds = cooldownSeconds,
                fanFoldMediaType = fanFoldMediaType,
                labelMediaType = labelMediaType,
                labelAlignment = labelAlignment,
                labelHorizontalOffsetMm = labelHorizontalOffsetMm,
                fanFoldLengthTrimMm = fanFoldLengthTrimMm,
                labelPostFeedUnits = labelPostFeedUnits
            )
            savedPrinters = listOf(migrated)
            activePrinterId = migrated.id
        } else if (savedPrinters.isNotEmpty() && savedPrinters.none { it.id == activePrinterId }) {
            activePrinterId = savedPrinters.first().id
        }

        return DriverSettings(
            printerMac = printerMac,
            printerName = printerName,
            selectedUsbDeviceId = usbId,
            transportMode = transportMode,
            rollWidth = rollWidth,
            darkness = darkness,
            ditherMode = ditherMode,
            blockMode = blockMode,
            pacingDelayMs = pacingDelayMs,
            tearFeedUnits = tearFeedUnits,
            drainSeconds = drainSeconds,
            autoDynamicDrain = autoDynamicDrain,
            estimatedSpeedMmPerSec = estimatedSpeedMmPerSec,
            keepConnected = keepConnected,
            idleDisconnectMinutes = idleDisconnectMinutes,
            cooldownEveryFeet = cooldownEveryFeet,
            cooldownSeconds = cooldownSeconds,
            pdfStitchTrimMargins = prefs.getBoolean("pdf_stitch_trim", true),
            pdfAutoRotateLandscape = prefs.getBoolean("pdf_auto_rotate", false),
            fanFoldMediaType = fanFoldMediaType,
            labelMediaType = labelMediaType,
            labelAlignment = labelAlignment,
            labelHorizontalOffsetMm = labelHorizontalOffsetMm,
            fanFoldLengthTrimMm = fanFoldLengthTrimMm,
            smartCropLabels = prefs.getBoolean("smart_crop_labels", true),
            cropMode = enumValueOrDefault(prefs.getString("crop_mode", null), CropPreset.AUTO_SMART),
            crispBarcodeMode = prefs.getBoolean("crisp_barcode_mode", true),
            labelPostFeedUnits = labelPostFeedUnits,
            customPresets = CustomMediaPreset.listFromJson(prefs.getString("custom_presets_json", null)),
            sharedTextDefaultMode = enumValueOrDefault(
                prefs.getString("shared_text_default_mode", null),
                TextPrintMode.BANNER
            ),
            systemPrintLengthMode = enumValueOrDefault(
                prefs.getString("system_print_length_mode", null),
                SystemPrintLengthMode.KEEP_SHAPE
            ),
            showHelpHints = prefs.getBoolean("show_help_hints", true),
            advancedMode = prefs.getBoolean("advanced_mode", false),
            savedPrinters = savedPrinters,
            activePrinterId = activePrinterId
        )
    }

    fun save(settings: DriverSettings) {
        val active = settings.activePrinter
        prefs.edit()
            .putString("printer_mac", active?.bluetoothMac ?: settings.printerMac)
            .putString("printer_name", active?.name ?: settings.printerName)
            .putInt("selected_usb_id", active?.usbDeviceId ?: settings.selectedUsbDeviceId ?: -1)
            .putString("transport_mode", (active?.transportMode ?: settings.transportMode).name)
            .putString("roll_width", settings.rollWidth.name)
            .putString("darkness", (active?.darkness ?: settings.darkness).name)
            .putString("dither_mode", (active?.ditherMode ?: settings.ditherMode).name)
            .putString("block_mode", (active?.blockMode ?: settings.blockMode).name)
            .putLong("pacing_delay_ms", active?.pacingDelayMs ?: settings.pacingDelayMs)
            .putInt("tear_feed_units", active?.tearFeedUnits ?: settings.tearFeedUnits)
            .putInt("drain_seconds", active?.disconnectTimeoutSec ?: settings.drainSeconds)
            .putBoolean("auto_dynamic_drain", active?.autoDynamicDrain ?: settings.autoDynamicDrain)
            .putInt("est_speed_mm_s", active?.estimatedSpeedMmPerSec ?: settings.estimatedSpeedMmPerSec)
            .putBoolean("keep_connected", active?.keepConnected ?: settings.keepConnected)
            .putInt("idle_disconnect_min", active?.idleDisconnectMinutes ?: settings.idleDisconnectMinutes)
            .putInt("cooldown_every_feet", active?.cooldownEveryFeet ?: settings.cooldownEveryFeet)
            .putInt("cooldown_seconds", active?.cooldownSeconds ?: settings.cooldownSeconds)
            .putBoolean("pdf_stitch_trim", settings.pdfStitchTrimMargins)
            .putBoolean("pdf_auto_rotate", settings.pdfAutoRotateLandscape)
            .putString("fanfold_media_type", (active?.fanFoldMediaType ?: settings.fanFoldMediaType).name)
            .putString("label_media_type", (active?.labelMediaType ?: settings.labelMediaType).name)
            .putString("label_alignment", (active?.labelAlignment ?: settings.labelAlignment).name)
            .putFloat("label_h_offset_mm", active?.labelHorizontalOffsetMm ?: settings.labelHorizontalOffsetMm)
            .putFloat("fanfold_trim_mm", active?.fanFoldLengthTrimMm ?: settings.fanFoldLengthTrimMm)
            .putBoolean("smart_crop_labels", settings.smartCropLabels)
            .putString("crop_mode", settings.cropMode.name)
            .putBoolean("crisp_barcode_mode", settings.crispBarcodeMode)
            .putInt("label_post_feed_units", active?.labelPostFeedUnits ?: settings.labelPostFeedUnits)
            .putString("custom_presets_json", CustomMediaPreset.listToJson(settings.customPresets))
            .putString("shared_text_default_mode", settings.sharedTextDefaultMode.name)
            .putString("system_print_length_mode", settings.systemPrintLengthMode.name)
            .putBoolean("show_help_hints", settings.showHelpHints)
            .putBoolean("advanced_mode", settings.advancedMode)
            .putString("saved_printers_json", SavedPrinterProfile.listToJson(settings.savedPrinters))
            .putString("active_printer_id", settings.activePrinterId)
            .apply()
    }

    private inline fun <reified T : Enum<T>> enumValueOrDefault(raw: String?, default: T): T {
        if (raw == null) return default
        return runCatching { enumValueOf<T>(raw) }.getOrDefault(default)
    }
}
