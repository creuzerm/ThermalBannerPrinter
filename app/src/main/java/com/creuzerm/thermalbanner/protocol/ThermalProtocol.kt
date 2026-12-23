package com.creuzerm.thermalbanner.protocol

enum class BitOrder(val displayName: String) {
    MSB_FIRST("MSB First"),
    LSB_FIRST("LSB First")
}

enum class AutoCutMode(val displayName: String, val escPosBytes: ByteArray) {
    DISABLED("Disabled", ByteArray(0)),
    PARTIAL("Partial Cut", byteArrayOf(0x1D, 0x56, 0x01)),
    FULL("Full Cut", byteArrayOf(0x1D, 0x56, 0x00)),
    FEED_AND_PARTIAL("Feed + Partial Cut", byteArrayOf(0x1D, 0x56, 0x42, 0x03))
}

enum class FlowControlSignal {
    PAUSE,
    RESUME
}

enum class ProtocolFamily(
    val displayName: String,
    val defaultDpi: Int,
    val defaultHeadWidthDots: Int,
    val defaultBitOrder: BitOrder,
    val defaultDisconnectTimeoutSec: Int,
    val defaultEstimatedSpeedMmPerSec: Int,
    val defaultAutoCut: AutoCutMode,
    val defaultBlockMode: M832Protocol.BlockMode,
    val defaultBleCharHints: List<String>
) {
    PHOMEMO_M832(
        displayName = "Wide 300 DPI Raster (1F 11 + GS v 0)",
        defaultDpi = 300,
        defaultHeadWidthDots = 2352,
        defaultBitOrder = BitOrder.MSB_FIRST,
        defaultDisconnectTimeoutSec = 8,
        defaultEstimatedSpeedMmPerSec = 18,
        defaultAutoCut = AutoCutMode.DISABLED,
        defaultBlockMode = M832Protocol.BlockMode.SEAMLESS,
        defaultBleCharHints = listOf("ff02", "ae01")
    ),
    ESC_POS_RASTER(
        displayName = "ESC/POS Raster (GS v 0)",
        defaultDpi = 203,
        defaultHeadWidthDots = 384,
        defaultBitOrder = BitOrder.MSB_FIRST,
        defaultDisconnectTimeoutSec = 30,
        defaultEstimatedSpeedMmPerSec = 15,
        defaultAutoCut = AutoCutMode.DISABLED,
        defaultBlockMode = M832Protocol.BlockMode.CHUNKED_255,
        defaultBleCharHints = listOf("ff02", "ae01", "2af1", "bef8d6c9")
    ),
    CAT_BLE_5178(
        displayName = "Pocket BLE Framed (51 78)",
        defaultDpi = 203,
        defaultHeadWidthDots = 384,
        defaultBitOrder = BitOrder.LSB_FIRST,
        defaultDisconnectTimeoutSec = 30,
        defaultEstimatedSpeedMmPerSec = 12,
        defaultAutoCut = AutoCutMode.DISABLED,
        defaultBlockMode = M832Protocol.BlockMode.CHUNKED_255,
        defaultBleCharHints = listOf("ae01", "ff02")
    )
}

data class RollWidthOption(
    val id: String,
    val displayName: String,
    val widthDots: Int,
    val dpi: Int
) {
    val bytesPerLine: Int get() = (widthDots + 7) / 8
    val widthInches: Float get() = widthDots / dpi.coerceAtLeast(72).toFloat()
}

data class PaperProfileOption(
    val id: String,
    val displayName: String,
    val widthDots: Int,
    val pageHeightDots: Int?,
    val dpi: Int,
    val category: M832Protocol.MediaCategory,
    val defaultMediaType: M832Protocol.MediaType
) {
    val bytesPerLine: Int get() = (widthDots + 7) / 8
    val widthInches: Float get() = widthDots / dpi.coerceAtLeast(72).toFloat()
    val heightInches: Float? get() = pageHeightDots?.let { it / dpi.coerceAtLeast(72).toFloat() }
}

/**
 * The size that will really print: the chosen one, else the same-named size, else the first that fits.
 * Screens and print jobs both use this, so the highlighted size is always the one on paper.
 */
fun List<PaperProfileOption>.resolveSelected(
    category: M832Protocol.MediaCategory,
    selectedId: String?,
    fallbackId: String
): PaperProfileOption? {
    val fitting = filter { it.category == category }
    return fitting.firstOrNull { it.id == selectedId }
        ?: fitting.firstOrNull { it.id == fallbackId }
        ?: fitting.firstOrNull()
}

data class PrinterCapabilities(
    val family: ProtocolFamily,
    val dpi: Int,
    val headWidthDots: Int,
    val supportsGapSensor: Boolean,
    val supportsBlackMark: Boolean,
    val supportsStatusQuery: Boolean,
    val supportsAutoCut: Boolean,
    val rollWidths: List<RollWidthOption>,
    val paperProfiles: List<PaperProfileOption>
)

interface ThermalProtocolDriver {
    val family: ProtocolFamily

    fun capabilitiesFor(dpi: Int, headWidthDots: Int): PrinterCapabilities

    fun estimateJobBytes(
        widthDots: Int,
        totalHeightDots: Int,
        blockMode: M832Protocol.BlockMode,
        darkness: M832Protocol.Darkness,
        tearFeedUnits: Int,
        autoCutMode: AutoCutMode = AutoCutMode.DISABLED
    ): Long

    fun estimatePagedJobBytes(
        widthDots: Int,
        pageHeightDots: Int,
        pageCount: Int,
        darkness: M832Protocol.Darkness,
        mediaType: M832Protocol.MediaType,
        perPageFeedUnits: Int,
        autoCutMode: AutoCutMode = AutoCutMode.DISABLED
    ): Long

    fun buildFeedOnly(
        lines: Int = 4,
        mediaType: M832Protocol.MediaType = M832Protocol.MediaType.CONTINUOUS
    ): ByteArray

    fun buildStatusQuerySequence(): ByteArray?

    fun parseStatusResponse(bytes: ByteArray): M832Protocol.PrinterHardwareStatus

    fun parseFlowControlSignal(rxChunk: ByteArray): FlowControlSignal? = null

    fun buildCompletionFenceSequence(): ByteArray? = null

    fun isCompletionFenceReply(accumulatedPostStreamRx: ByteArray): Boolean = false

    suspend fun streamRasterJob(
        widthDots: Int,
        totalHeightDots: Int,
        darkness: M832Protocol.Darkness,
        blockMode: M832Protocol.BlockMode,
        tearFeedUnits: Int,
        autoCutMode: AutoCutMode = AutoCutMode.DISABLED,
        bitOrderOverride: BitOrder? = null,
        bandHeight: Int = M832Protocol.DEFAULT_BAND_HEIGHT,
        ditherMode: M832Protocol.DitherMode,
        adjustments: M832Protocol.ImageAdjustments = M832Protocol.ImageAdjustments(),
        cooldownEveryLines: Int = 0,
        cooldownSeconds: Int = 0,
        onCooldownPause: (suspend (seconds: Int) -> Unit)? = null,
        renderBandLuma: (startY: Int, rows: Int) -> IntArray,
        emitBytes: suspend (bytes: ByteArray, progress: Float) -> Unit
    )

    suspend fun streamPagedJob(
        widthDots: Int,
        pageHeightDots: Int,
        pageCount: Int,
        darkness: M832Protocol.Darkness,
        mediaType: M832Protocol.MediaType,
        perPageFeedUnits: Int,
        autoCutMode: AutoCutMode = AutoCutMode.DISABLED,
        bitOrderOverride: BitOrder? = null,
        bandHeight: Int = M832Protocol.DEFAULT_BAND_HEIGHT,
        ditherMode: M832Protocol.DitherMode,
        adjustments: M832Protocol.ImageAdjustments = M832Protocol.ImageAdjustments(),
        renderPageBandLuma: (pageIndex: Int, startY: Int, rows: Int) -> IntArray,
        emitBytes: suspend (bytes: ByteArray, progress: Float) -> Unit
    )
}
