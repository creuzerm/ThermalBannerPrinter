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
        val blockMode: M832Protocol.BlockMode
    )

    val templates: List<PrinterTemplate> = listOf(
        PrinterTemplate(
            id = "phomemo_m832",
            displayName = "Phomemo M832 / M832D",
            subtitle = "300 DPI • 8.5\" (2352px) • 8s Drain",
            protocolFamily = ProtocolFamily.PHOMEMO_M832,
            dpi = 300,
            headWidthDots = 2352,
            disconnectTimeoutSec = 8,
            autoCutMode = AutoCutMode.DISABLED,
            preferredTransport = TransportMode.AUTO,
            blockMode = M832Protocol.BlockMode.SEAMLESS
        ),
        PrinterTemplate(
            id = "core_ctp500_escpos",
            displayName = "Core Innovations CTP500 (ESC/POS)",
            subtitle = "203 DPI • 57mm (384px) • 30s Drain • No Cut",
            protocolFamily = ProtocolFamily.ESC_POS_RASTER,
            dpi = 203,
            headWidthDots = 384,
            disconnectTimeoutSec = 30,
            autoCutMode = AutoCutMode.DISABLED,
            preferredTransport = TransportMode.AUTO,
            blockMode = M832Protocol.BlockMode.CHUNKED_255
        ),
        PrinterTemplate(
            id = "core_ctp500_ble",
            displayName = "Core / Pocket BLE (51 78)",
            subtitle = "203 DPI • 57mm (384px) • 30s Drain • Cat BLE",
            protocolFamily = ProtocolFamily.CAT_BLE_5178,
            dpi = 203,
            headWidthDots = 384,
            disconnectTimeoutSec = 30,
            autoCutMode = AutoCutMode.DISABLED,
            preferredTransport = TransportMode.BLE_GATT,
            blockMode = M832Protocol.BlockMode.CHUNKED_255
        ),
        PrinterTemplate(
            id = "generic_58mm_escpos",
            displayName = "Generic 58mm ESC/POS",
            subtitle = "203 DPI • 58mm (384px) • 30s Drain",
            protocolFamily = ProtocolFamily.ESC_POS_RASTER,
            dpi = 203,
            headWidthDots = 384,
            disconnectTimeoutSec = 30,
            autoCutMode = AutoCutMode.DISABLED,
            preferredTransport = TransportMode.AUTO,
            blockMode = M832Protocol.BlockMode.CHUNKED_255
        ),
        PrinterTemplate(
            id = "generic_80mm_escpos",
            displayName = "Generic 80mm ESC/POS Receipt",
            subtitle = "203 DPI • 80mm (576px) • 15s Drain • Partial Cut",
            protocolFamily = ProtocolFamily.ESC_POS_RASTER,
            dpi = 203,
            headWidthDots = 576,
            disconnectTimeoutSec = 15,
            autoCutMode = AutoCutMode.PARTIAL,
            preferredTransport = TransportMode.AUTO,
            blockMode = M832Protocol.BlockMode.CHUNKED_255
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
            listOf("M832", "M83", "PHOMEMO", "PR20", "MR.IN", "M08", "M02", "M110", "M220").any { upper.contains(it) } ->
                ProtocolFamily.PHOMEMO_M832
            listOf("MX0", "MX1", "GB0", "GT0", "YT0", "WALKPRINT", "FUNPRINT", "CAT").any { upper.contains(it) } ->
                ProtocolFamily.CAT_BLE_5178
            listOf("CTP500", "CTP-500", "CORE", "POS", "MPT", "RPP", "MTP", "THERMAL", "EPSON", "STAR", "RONGTA", "MUNBYN", "ZJ-", "PT-").any { upper.contains(it) } ->
                ProtocolFamily.ESC_POS_RASTER
            else -> null
        }
    }

    fun isLikelyThermalPrinter(name: String?): Boolean = detectProtocolForBluetoothName(name) != null
}
