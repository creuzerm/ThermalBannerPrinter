package com.creuzerm.thermalbanner.protocol

import com.creuzerm.thermalbanner.bluetooth.TransportMode

object DriverRegistry {

    data class PrinterTemplate(
        val id: String,
        val displayName: String,
        val subtitle: String,
        val protocolFamily: ProtocolFamily,
        val dpi: Int,
        val headWidthDots: Int,
        val disconnectTimeoutSec: Int,
        val autoCutMode: AutoCutMode,
        val preferredTransport: TransportMode,
        val blockMode: M832Protocol.BlockMode,
        val estimatedSpeedMmPerSec: Int = protocolFamily.defaultEstimatedSpeedMmPerSec
    )

    val templates: List<PrinterTemplate> = listOf(
        PrinterTemplate(
            id = "wide_85in_300dpi",
            displayName = "8.5\" Wide Thermal (300 DPI)",
            subtitle = "300 DPI • 8.5\" (2352px) • 1F 11 + GS v 0",
            protocolFamily = ProtocolFamily.PHOMEMO_M832,
            dpi = 300,
            headWidthDots = 2352,
            disconnectTimeoutSec = 8,
            autoCutMode = AutoCutMode.DISABLED,
            preferredTransport = TransportMode.AUTO,
            blockMode = M832Protocol.BlockMode.SEAMLESS,
            estimatedSpeedMmPerSec = 18
        ),
        PrinterTemplate(
            id = "generic_58mm_escpos",
            displayName = "57–58mm Pocket / Receipt (ESC/POS)",
            subtitle = "203 DPI • 57–58mm (384px) • 30s Drain",
            protocolFamily = ProtocolFamily.ESC_POS_RASTER,
            dpi = 203,
            headWidthDots = 384,
            disconnectTimeoutSec = 30,
            autoCutMode = AutoCutMode.DISABLED,
            preferredTransport = TransportMode.AUTO,
            blockMode = M832Protocol.BlockMode.CHUNKED_255,
            estimatedSpeedMmPerSec = 15
        ),
        PrinterTemplate(
            id = "pocket_57mm_ble",
            displayName = "57mm Pocket BLE (51 78)",
            subtitle = "203 DPI • 57mm (384px) • 30s Drain",
            protocolFamily = ProtocolFamily.CAT_BLE_5178,
            dpi = 203,
            headWidthDots = 384,
            disconnectTimeoutSec = 30,
            autoCutMode = AutoCutMode.DISABLED,
            preferredTransport = TransportMode.BLE_GATT,
            blockMode = M832Protocol.BlockMode.CHUNKED_255,
            estimatedSpeedMmPerSec = 12
        ),
        PrinterTemplate(
            id = "generic_80mm_escpos",
            displayName = "80mm Receipt Printer (ESC/POS)",
            subtitle = "203 DPI • 80mm (576px) • Partial Cut",
            protocolFamily = ProtocolFamily.ESC_POS_RASTER,
            dpi = 203,
            headWidthDots = 576,
            disconnectTimeoutSec = 15,
            autoCutMode = AutoCutMode.PARTIAL,
            preferredTransport = TransportMode.AUTO,
            blockMode = M832Protocol.BlockMode.CHUNKED_255,
            estimatedSpeedMmPerSec = 50
        ),
        PrinterTemplate(
            id = "generic_4in_escpos",
            displayName = "4\" Label Printer (ESC/POS)",
            subtitle = "203 DPI • 4\" (812px) • Label / Roll",
            protocolFamily = ProtocolFamily.ESC_POS_RASTER,
            dpi = 203,
            headWidthDots = 812,
            disconnectTimeoutSec = 15,
            autoCutMode = AutoCutMode.DISABLED,
            preferredTransport = TransportMode.AUTO,
            blockMode = M832Protocol.BlockMode.CHUNKED_255,
            estimatedSpeedMmPerSec = 40
        )
    )

    fun driverFor(family: ProtocolFamily): ThermalProtocolDriver = when (family) {
        ProtocolFamily.PHOMEMO_M832 -> PhomemoM832Driver
        ProtocolFamily.ESC_POS_RASTER -> EscPosRasterDriver
        ProtocolFamily.CAT_BLE_5178 -> CatBleProtocolDriver
    }

    fun detectProtocolForBluetoothName(name: String?): ProtocolFamily? {
        if (name.isNullOrBlank()) return null
        val upper = name.uppercase()
        return when {
            listOf("PHOMEMO", "MR.IN").any { upper.contains(it) } ||
                listOf("M832", "M83", "PR20", "M08", "M02", "M110", "M220").any { startsWord(upper, it) } ->
                ProtocolFamily.PHOMEMO_M832
            listOf("WALKPRINT", "FUNPRINT").any { upper.contains(it) } ||
                listOf("MX0", "MX1", "GB0", "GT0", "YT0").any { startsWord(upper, it) } ||
                isWord(upper, "CAT") ->
                ProtocolFamily.CAT_BLE_5178
            listOf("EPSON", "RONGTA", "MUNBYN").any { upper.contains(it) } ||
                listOf("CTP500", "CTP-500", "MPT", "RPP", "MTP", "THERMAL", "ZJ-", "PT-").any { startsWord(upper, it) } ||
                listOf("CORE", "POS", "STAR").any { isWord(upper, it) } ->
                ProtocolFamily.ESC_POS_RASTER
            else -> null
        }
    }

    /**
     * [code] starts a word of [upper] ("RPP02N", "MX06-9911"), so a model code hidden inside another
     * word does not count.
     */
    private fun startsWord(upper: String, code: String): Boolean =
        Regex("(?<![A-Z0-9])" + Regex.escape(code)).containsMatchIn(upper)

    /**
     * A short everyday [word] ("CORE", "CAT", "POS", "STAR") counts only as a word of its own, or before
     * digits or "PRINT" ("POS-58", "POS58", "CorePrint"), so "Soundcore", "Catalina" and "Starlink" are
     * not taken for printers.
     */
    private fun isWord(upper: String, word: String): Boolean =
        Regex("(?<![A-Z0-9])" + Regex.escape(word) + "(?=$|[^A-Z]|PRINT)").containsMatchIn(upper)

    /** USB vendor IDs whose unnamed printers speak the M832-style protocol. */
    private val M832_USB_VENDOR_IDS = setOf(0x0483, 0x0493)

    /**
     * Default protocol for a USB printer that has not been saved yet. The app and the Android
     * print service both use this, so the same printer gets the same protocol in both.
     */
    fun detectProtocolForUsb(name: String?, vendorId: Int?): ProtocolFamily =
        detectProtocolForBluetoothName(name)
            ?: if (vendorId != null && vendorId in M832_USB_VENDOR_IDS) ProtocolFamily.PHOMEMO_M832
            else ProtocolFamily.ESC_POS_RASTER

    fun isLikelyThermalPrinter(name: String?): Boolean = detectProtocolForBluetoothName(name) != null
}
