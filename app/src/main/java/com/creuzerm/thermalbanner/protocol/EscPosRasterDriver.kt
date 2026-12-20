package com.creuzerm.thermalbanner.protocol

import java.io.ByteArrayOutputStream
import java.util.Locale
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Standard Epson ESC/POS raster driver (`ESC @` + `GS v 0` + `ESC d` + optional `GS V` auto-cut).
 * Supports generic 58mm / 80mm receipt printers and Classic SPP Core Innovations CTP500 printers.
 */
object EscPosRasterDriver : ThermalProtocolDriver {
    override val family: ProtocolFamily = ProtocolFamily.ESC_POS_RASTER

    private const val ESC: Byte = 0x1B
    private const val GS: Byte = 0x1D
    private const val DLE: Byte = 0x10
    private const val EOT: Byte = 0x04

    fun buildInitHeader(): ByteArray = byteArrayOf(ESC, '@'.code.toByte())

    fun buildFeedBytes(units: Int): ByteArray {
        val clamped = units.coerceIn(0, 255)
        if (clamped == 0) return ByteArray(0)
        return byteArrayOf(ESC, 'd'.code.toByte(), clamped.toByte())
    }

    override fun capabilitiesFor(dpi: Int, headWidthDots: Int): PrinterCapabilities {
        val safeDpi = dpi.coerceIn(72, 600)
        val safeHead = headWidthDots.coerceIn(64, 4096)
        val fullInches = safeHead / safeDpi.toFloat()

        val rolls = buildList {
            add(
                RollWidthOption(
                    id = "FULL_HEAD",
                    displayName = "Full Roll (${String.format(Locale.US, "%.2f\"", fullInches)} / ${safeHead}px)",
                    widthDots = safeHead,
                    dpi = safeDpi
                )
            )
            val w80 = (80f * safeDpi / 25.4f).roundToInt().coerceAtLeast(64)
            if (w80 < safeHead) {
                add(RollWidthOption("ROLL_80MM", "80mm Roll (${w80}px)", w80, safeDpi))
            }
            val w57 = (48f * safeDpi / 25.4f).roundToInt().coerceAtLeast(64)
            if (w57 < safeHead) {
                add(RollWidthOption("ROLL_57MM", "57mm Printable (${w57}px)", w57, safeDpi))
            }
        }

        val profiles = buildList {
            add(
                PaperProfileOption(
                    id = "BANNER_CONTINUOUS",
                    displayName = "Continuous Roll (${String.format(Locale.US, "%.2f\"", fullInches)})",
                    widthDots = safeHead,
                    pageHeightDots = null,
                    dpi = safeDpi,
                    category = M832Protocol.MediaCategory.BANNER,
                    defaultMediaType = M832Protocol.MediaType.CONTINUOUS
                )
            )
            add(
                PaperProfileOption(
                    id = "STRIP_2X3",
                    displayName = "Pocket Strip (${String.format(Locale.US, "%.2f\"", fullInches)} × 3\")",
                    widthDots = safeHead,
                    pageHeightDots = safeDpi * 3,
                    dpi = safeDpi,
                    category = M832Protocol.MediaCategory.LABEL,
                    defaultMediaType = M832Protocol.MediaType.CONTINUOUS
                )
            )
            val twoByOneW = (2f * safeDpi).roundToInt().coerceAtMost(safeHead)
            add(
                PaperProfileOption(
                    id = "LABEL_2X1",
                    displayName = "2\" × 1\" Label",
                    widthDots = twoByOneW,
                    pageHeightDots = safeDpi,
                    dpi = safeDpi,
                    category = M832Protocol.MediaCategory.LABEL,
                    defaultMediaType = M832Protocol.MediaType.GAP_LABEL
                )
            )
            if (safeHead >= (3f * safeDpi).roundToInt()) {
                add(
                    PaperProfileOption(
                        id = "LABEL_3X2",
                        displayName = "3\" × 2\" Label",
                        widthDots = (3f * safeDpi).roundToInt(),
                        pageHeightDots = safeDpi * 2,
                        dpi = safeDpi,
                        category = M832Protocol.MediaCategory.LABEL,
                        defaultMediaType = M832Protocol.MediaType.GAP_LABEL
                    )
                )
            }
            if (safeHead >= (4f * safeDpi).roundToInt()) {
                add(
                    PaperProfileOption(
                        id = "LABEL_4X4",
                        displayName = "4\" × 4\" Label",
                        widthDots = safeDpi * 4,
                        pageHeightDots = safeDpi * 4,
                        dpi = safeDpi,
                        category = M832Protocol.MediaCategory.LABEL,
                        defaultMediaType = M832Protocol.MediaType.GAP_LABEL
                    )
                )
                add(
                    PaperProfileOption(
                        id = "LABEL_4X6",
                        displayName = "4\" × 6\" Shipping Label",
                        widthDots = safeDpi * 4,
                        pageHeightDots = safeDpi * 6,
                        dpi = safeDpi,
                        category = M832Protocol.MediaCategory.LABEL,
                        defaultMediaType = M832Protocol.MediaType.GAP_LABEL
                    )
                )
            }
            if (safeHead >= (7.5f * safeDpi).roundToInt()) {
                add(
                    PaperProfileOption(
                        id = "FANFOLD_LETTER",
                        displayName = "8.5\" × 11\" Fan-Fold Letter",
                        widthDots = safeHead,
                        pageHeightDots = safeDpi * 11,
                        dpi = safeDpi,
                        category = M832Protocol.MediaCategory.FANFOLD,
                        defaultMediaType = M832Protocol.MediaType.BLACK_MARK
                    )
                )
            }
        }

        return PrinterCapabilities(
            family = family,
            dpi = safeDpi,
            headWidthDots = safeHead,
            supportsGapSensor = false,
            supportsBlackMark = false,
            supportsStatusQuery = true,
            supportsAutoCut = true,
            rollWidths = rolls,
            paperProfiles = profiles
        )
    }

    override fun estimateJobBytes(
        widthDots: Int,
        totalHeightDots: Int,
        blockMode: M832Protocol.BlockMode,
        darkness: M832Protocol.Darkness,
        tearFeedUnits: Int,
        autoCutMode: AutoCutMode
    ): Long {
        if (totalHeightDots <= 0) return 0L
        val bytesPerLine = (widthDots + 7) / 8
        val headerLen = buildInitHeader().size.toLong()
        val blockCount = (totalHeightDots.toLong() + blockMode.maxLinesPerBlock - 1) / blockMode.maxLinesPerBlock
        val rasterBytes = bytesPerLine.toLong() * totalHeightDots.toLong()
        val feedLen = buildFeedBytes(tearFeedUnits).size.toLong()
        val cutLen = autoCutMode.escPosBytes.size.toLong()
        return headerLen + (blockCount * 8L) + rasterBytes + feedLen + cutLen
    }

    override fun estimatePagedJobBytes(
        widthDots: Int,
        pageHeightDots: Int,
        pageCount: Int,
        darkness: M832Protocol.Darkness,
        mediaType: M832Protocol.MediaType,
        perPageFeedUnits: Int,
        autoCutMode: AutoCutMode
    ): Long {
        if (pageHeightDots <= 0 || pageCount <= 0) return 0L
        val bytesPerLine = (widthDots + 7) / 8
        val headerLen = buildInitHeader().size.toLong()
        val blockCountPerPage = (pageHeightDots.toLong() + 255L - 1L) / 255L
        val feedLen = buildFeedBytes(perPageFeedUnits).size.toLong()
        val cutLen = autoCutMode.escPosBytes.size.toLong()
        val perPageBytes = (blockCountPerPage * 8L) + (bytesPerLine.toLong() * pageHeightDots.toLong()) + feedLen + cutLen
        return headerLen + (perPageBytes * pageCount.toLong())
    }

    override fun buildFeedOnly(lines: Int, mediaType: M832Protocol.MediaType): ByteArray {
        val clamped = lines.coerceIn(1, 255)
        val out = ByteArrayOutputStream(5)
        out.write(buildInitHeader())
        out.write(buildFeedBytes(clamped))
        return out.toByteArray()
    }

    override fun buildStatusQuerySequence(): ByteArray = byteArrayOf(DLE, EOT, 0x04)

    override fun parseStatusResponse(bytes: ByteArray): M832Protocol.PrinterHardwareStatus {
        val rawHex = if (bytes.isEmpty()) "(no reply)" else bytes.joinToString(" ") { "%02X".format(it) }
        var paperOk: Boolean? = null
        for (raw in bytes) {
            val b = raw.toInt() and 0xFF
            if ((b and 0x93) == 0x12) {
                paperOk = (b and 0x60) == 0
                break
            }
        }
        return M832Protocol.PrinterHardwareStatus(
            batteryPercent = null,
            paperOk = paperOk,
            coverClosed = null,
            overheat = null,
            rawHex = rawHex
        )
    }

    override fun buildCompletionFenceSequence(): ByteArray = byteArrayOf(GS, 'r'.code.toByte(), 0x01)

    override fun isCompletionFenceReply(accumulatedPostStreamRx: ByteArray): Boolean {
        return accumulatedPostStreamRx.any { raw ->
            val b = raw.toInt() and 0xFF
            ((b and 0x90) == 0x00) || ((b and 0x93) == 0x12)
        }
    }

    override suspend fun streamRasterJob(
        widthDots: Int,
        totalHeightDots: Int,
        darkness: M832Protocol.Darkness,
        blockMode: M832Protocol.BlockMode,
        tearFeedUnits: Int,
        autoCutMode: AutoCutMode,
        bitOrderOverride: BitOrder?,
        bandHeight: Int,
        ditherMode: M832Protocol.DitherMode,
        adjustments: M832Protocol.ImageAdjustments,
        cooldownEveryLines: Int,
        cooldownSeconds: Int,
        onCooldownPause: (suspend (seconds: Int) -> Unit)?,
        renderBandLuma: (startY: Int, rows: Int) -> IntArray,
        emitBytes: suspend (bytes: ByteArray, progress: Float) -> Unit
    ) {
        require(widthDots > 0) { "widthDots must be > 0" }
        require(totalHeightDots > 0) { "totalHeightDots must be > 0" }
        require(bandHeight > 0) { "bandHeight must be > 0" }

        val bitOrder = bitOrderOverride ?: family.defaultBitOrder
        val bytesPerLine = (widthDots + 7) / 8
        val encoder = StreamingMonochromeEncoder(widthDots, ditherMode, adjustments.threshold, bitOrder)
        val totalEstimated = estimateJobBytes(
            widthDots = widthDots,
            totalHeightDots = totalHeightDots,
            blockMode = blockMode,
            darkness = darkness,
            tearFeedUnits = tearFeedUnits,
            autoCutMode = autoCutMode
        ).coerceAtLeast(1L)
        var bytesEmitted = 0L
        var linesSinceCooldown = 0

        suspend fun send(chunk: ByteArray) {
            if (chunk.isEmpty()) return
            bytesEmitted += chunk.size
            val progress = (bytesEmitted.toDouble() / totalEstimated.toDouble()).toFloat().coerceIn(0f, 1f)
            emitBytes(chunk, progress)
        }

        send(buildInitHeader())

        var y = 0
        while (y < totalHeightDots) {
            val blockLines = min(totalHeightDots - y, blockMode.maxLinesPerBlock)
            send(M832Protocol.buildRasterBlockHeader(bytesPerLine, blockLines))

            var blockOffset = 0
            while (blockOffset < blockLines) {
                val rows = min(bandHeight, blockLines - blockOffset)
                val bandLuma = renderBandLuma(y + blockOffset, rows)
                require(bandLuma.size >= rows * widthDots) {
                    "renderBandLuma returned ${bandLuma.size} pixels, expected at least ${rows * widthDots}"
                }

                val packedBand = ByteArray(rows * bytesPerLine)
                val rowSlice = IntArray(widthDots)
                for (r in 0 until rows) {
                    System.arraycopy(bandLuma, r * widthDots, rowSlice, 0, widthDots)
                    if (!adjustments.isLumaIdentity) {
                        for (x in 0 until widthDots) {
                            rowSlice[x] = M832Protocol.adjustLuma(rowSlice[x], adjustments)
                        }
                    }
                    if (adjustments.mirrorHorizontal) {
                        M832Protocol.mirrorLumaRow(rowSlice, widthDots)
                    }
                    val packedRow = encoder.encodeLumaRow(rowSlice)
                    System.arraycopy(packedRow, 0, packedBand, r * bytesPerLine, bytesPerLine)
                }
                send(packedBand)
                blockOffset += rows
                linesSinceCooldown += rows

                if (cooldownEveryLines > 0 && cooldownSeconds > 0 &&
                    linesSinceCooldown >= cooldownEveryLines &&
                    (y + blockOffset) < totalHeightDots
                ) {
                    linesSinceCooldown = 0
                    onCooldownPause?.invoke(cooldownSeconds)
                }
            }
            y += blockLines
        }

        send(buildFeedBytes(tearFeedUnits))
        if (autoCutMode.escPosBytes.isNotEmpty()) {
            send(autoCutMode.escPosBytes)
        }
    }

    override suspend fun streamPagedJob(
        widthDots: Int,
        pageHeightDots: Int,
        pageCount: Int,
        darkness: M832Protocol.Darkness,
        mediaType: M832Protocol.MediaType,
        perPageFeedUnits: Int,
        autoCutMode: AutoCutMode,
        bitOrderOverride: BitOrder?,
        bandHeight: Int,
        ditherMode: M832Protocol.DitherMode,
        adjustments: M832Protocol.ImageAdjustments,
        renderPageBandLuma: (pageIndex: Int, startY: Int, rows: Int) -> IntArray,
        emitBytes: suspend (bytes: ByteArray, progress: Float) -> Unit
    ) {
        require(widthDots > 0) { "widthDots must be > 0" }
        require(pageHeightDots > 0) { "pageHeightDots must be > 0" }
        require(pageCount > 0) { "pageCount must be > 0" }
        require(bandHeight > 0) { "bandHeight must be > 0" }

        val bitOrder = bitOrderOverride ?: family.defaultBitOrder
        val bytesPerLine = (widthDots + 7) / 8
        val totalEstimated = estimatePagedJobBytes(
            widthDots = widthDots,
            pageHeightDots = pageHeightDots,
            pageCount = pageCount,
            darkness = darkness,
            mediaType = mediaType,
            perPageFeedUnits = perPageFeedUnits,
            autoCutMode = autoCutMode
        ).coerceAtLeast(1L)
        var bytesEmitted = 0L

        suspend fun send(chunk: ByteArray) {
            if (chunk.isEmpty()) return
            bytesEmitted += chunk.size
            val progress = (bytesEmitted.toDouble() / totalEstimated.toDouble()).toFloat().coerceIn(0f, 1f)
            emitBytes(chunk, progress)
        }

        send(buildInitHeader())
        val feedBytes = buildFeedBytes(perPageFeedUnits)

        for (pageIndex in 0 until pageCount) {
            val encoder = StreamingMonochromeEncoder(widthDots, ditherMode, adjustments.threshold, bitOrder)
            var y = 0
            while (y < pageHeightDots) {
                val blockLines = min(pageHeightDots - y, 255)
                send(M832Protocol.buildRasterBlockHeader(bytesPerLine, blockLines))

                var blockOffset = 0
                while (blockOffset < blockLines) {
                    val rows = min(bandHeight, blockLines - blockOffset)
                    val bandLuma = renderPageBandLuma(pageIndex, y + blockOffset, rows)
                    require(bandLuma.size >= rows * widthDots) {
                        "renderPageBandLuma returned ${bandLuma.size} pixels, expected at least ${rows * widthDots}"
                    }

                    val packedBand = ByteArray(rows * bytesPerLine)
                    val rowSlice = IntArray(widthDots)
                    for (r in 0 until rows) {
                        System.arraycopy(bandLuma, r * widthDots, rowSlice, 0, widthDots)
                        if (!adjustments.isLumaIdentity) {
                            for (x in 0 until widthDots) {
                                rowSlice[x] = M832Protocol.adjustLuma(rowSlice[x], adjustments)
                            }
                        }
                        if (adjustments.mirrorHorizontal) {
                            M832Protocol.mirrorLumaRow(rowSlice, widthDots)
                        }
                        val packedRow = encoder.encodeLumaRow(rowSlice)
                        System.arraycopy(packedRow, 0, packedBand, r * bytesPerLine, bytesPerLine)
                    }
                    send(packedBand)
                    blockOffset += rows
                }
                y += blockLines
            }
            if (feedBytes.isNotEmpty()) {
                send(feedBytes)
            }
            if (autoCutMode.escPosBytes.isNotEmpty()) {
                send(autoCutMode.escPosBytes)
            }
        }
    }
}
