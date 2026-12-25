package com.creuzerm.thermalbanner.ui

import com.creuzerm.thermalbanner.data.CropPreset
import com.creuzerm.thermalbanner.icons.IconThermalStyle
import com.creuzerm.thermalbanner.protocol.DriverRegistry
import com.creuzerm.thermalbanner.protocol.M832Protocol
import com.creuzerm.thermalbanner.render.BannerTextStyle
import com.creuzerm.thermalbanner.render.LabelTemplate
import com.creuzerm.thermalbanner.render.SystemPrintLengthMode
import com.creuzerm.thermalbanner.render.TextPrintMode

/** Everyday names for choices shown in Easy Mode. Advanced Mode keeps each option's `displayName`. */
object EasyLabels {

    fun of(mode: TextPrintMode): String = when (mode) {
        TextPrintMode.BANNER -> "Banner"
        TextPrintMode.NOTE -> "Note or list"
    }

    fun of(mode: SystemPrintLengthMode): String = when (mode) {
        SystemPrintLengthMode.KEEP_SHAPE -> "Keep the page's shape"
        SystemPrintLengthMode.PICKED_LENGTH -> "Use the length I picked"
    }

    fun of(style: BannerTextStyle): String = when (style) {
        BannerTextStyle.SOLID -> "Solid"
        BannerTextStyle.OUTLINE -> "Outline"
        BannerTextStyle.DOUBLE_OUTLINE -> "Double outline"
    }

    fun of(category: M832Protocol.MediaCategory): String = when (category) {
        M832Protocol.MediaCategory.BANNER -> "Long roll"
        M832Protocol.MediaCategory.FANFOLD -> "Folded sheets"
        M832Protocol.MediaCategory.LABEL -> "Stickers"
    }

    fun of(type: M832Protocol.MediaType): String = when (type) {
        M832Protocol.MediaType.CONTINUOUS -> "Continuous (no gaps)"
        M832Protocol.MediaType.GAP_LABEL -> "Gap (most stickers)"
        M832Protocol.MediaType.BLACK_MARK -> "Black mark on the back"
        M832Protocol.MediaType.CUT_SHEET -> "Plain back"
    }

    fun of(style: IconThermalStyle): String = when (style) {
        IconThermalStyle.SOLID -> "Solid"
        IconThermalStyle.OUTLINE -> "Outline"
        IconThermalStyle.INVERT -> "White on black"
    }

    fun of(darkness: M832Protocol.Darkness): String = when (darkness) {
        M832Protocol.Darkness.DEFAULT -> "Normal"
        M832Protocol.Darkness.LIGHT -> "Light"
        M832Protocol.Darkness.MEDIUM -> "Medium"
        M832Protocol.Darkness.DARK -> "Dark"
    }

    fun of(crop: CropPreset): String = when (crop) {
        CropPreset.AUTO_SMART -> "Auto trim"
        CropPreset.FULL_PAGE -> "All of it"
        CropPreset.TOP_HALF -> "Top half"
        CropPreset.BOTTOM_HALF -> "Bottom half"
        CropPreset.LEFT_HALF -> "Left half"
        CropPreset.RIGHT_HALF -> "Right half"
        CropPreset.MANUAL -> "My own box"
    }

    fun of(template: LabelTemplate): String = when (template) {
        LabelTemplate.QR_TEXT -> "QR code"
        LabelTemplate.WIFI_QR -> "Wi-Fi"
        LabelTemplate.BARCODE_128 -> "Barcode"
        LabelTemplate.STORAGE_BIN -> "Box label"
        LabelTemplate.ADDRESS -> "Address"
    }

    fun of(template: DriverRegistry.PrinterTemplate): String = when (template.id) {
        "wide_85in_300dpi" -> "Wide printer (8.5\" paper)"
        "generic_58mm_escpos" -> "Pocket printer, type A"
        "pocket_57mm_ble" -> "Pocket printer, type B"
        "generic_80mm_escpos" -> "Receipt printer (80 mm)"
        "generic_4in_escpos" -> "Label printer (4\")"
        else -> template.displayName
    }

    /** Headline for a job that is running. */
    fun progressTitle(status: PrintStatus): String = when {
        status.isDraining && status.drainConfirmedByPrinter -> "Almost done"
        status.isDraining -> "Finishing up"
        status.isFlowPaused -> "Waiting for the printer to catch up"
        status.totalBytes > 0L && status.bytesSent > 0L -> "Printing"
        else -> "Getting ready to print"
    }

    /** One-line explanation under the progress bar. */
    fun progressDetail(status: PrintStatus): String = when {
        status.isDraining && status.drainConfirmedByPrinter -> "The printer says it has finished."
        status.isDraining ->
            "The printer is still printing what we sent it. If the paper has stopped moving, tap Finish Now."
        status.isFlowPaused -> "Its memory is full, so we are giving it a moment."
        else -> "${(status.progress * 100f).toInt().coerceIn(0, 100)}% sent. Keep the printer close by."
    }

    /** Message shown when nothing is printing, or null when there is nothing to say. */
    fun idleMessage(message: String): String? = when {
        message == "Ready" -> null
        message.startsWith("Failed:") || message.startsWith("Error:") ->
            printFailure(message.substringAfter(':').trim())
        message == "No printer linked" ->
            "This printer is not connected yet. Open the Printer tab and tap its name under Find a printer."
        message == "No USB printer connected" ->
            "The app cannot see the printer. Check that the cable is plugged in at both ends."
        message == MainViewModel.BLUETOOTH_OFF -> BLUETOOTH_OFF
        message == MainViewModel.BLUETOOTH_STILL_OFF ->
            "Bluetooth is still off. The printer needs it unless you plug in a cable. Turn it on, then try again."
        message == MainViewModel.BLUETOOTH_NOW_ON -> "Bluetooth is on. You can print now."
        message == "Bluetooth permission needed" -> BLUETOOTH_NOT_ALLOWED
        message == "Cancelled" -> "Printing stopped."
        message.endsWith(" complete") -> "All done!"
        else -> message
    }

    /**
     * A failed print in everyday words. The technical [detail] picks the advice but is never shown:
     * it stays in Advanced Mode and the diagnostic log.
     */
    private fun printFailure(detail: String): String = when {
        detail.contains("Bluetooth is turned off") -> BLUETOOTH_OFF
        detail.contains("BLUETOOTH_CONNECT") -> BLUETOOTH_NOT_ALLOWED
        detail.contains(FILE_GONE) -> mediaError(detail)
        detail.contains("USB") ->
            "That did not print. Check that the printer is on and the cable is plugged in at both ends, then try again."
        else -> "That did not print. Check that the printer is on, close by, and has paper, then try again."
    }

    /** A picture or PDF that would not load, in everyday words. */
    fun mediaError(detail: String): String =
        if (detail.contains(FILE_GONE)) "The app no longer has that file. Choose it again, then print."
        else "That file could not be opened. Try again, or choose another one."

    private const val FILE_GONE = "no longer available"
    private const val BLUETOOTH_OFF =
        "Bluetooth is off, so the app cannot reach the printer. Turn it on, then try again."
    private const val BLUETOOTH_NOT_ALLOWED = "The app needs your OK to use Bluetooth. Tap Allow, then try again."

    /** Printer health in everyday words; only includes what the printer actually reported. */
    fun statusLines(status: M832Protocol.PrinterHardwareStatus): List<String> {
        val lines = buildList {
            status.batteryPercent?.let { add("Battery: $it%") }
            status.paperOk?.let { add(if (it) "Paper is loaded" else "Out of paper") }
            status.coverClosed?.let { add(if (it) "Lid is closed" else "Lid is open. Close it to print.") }
            status.overheat?.let { add(if (it) "Too hot. Let it rest for a few minutes." else "Temperature is fine") }
        }
        return lines.ifEmpty { listOf("The printer did not say. Try a test print instead.") }
    }
}
