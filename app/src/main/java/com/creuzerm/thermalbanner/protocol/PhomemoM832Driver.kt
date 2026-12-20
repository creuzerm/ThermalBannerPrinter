package com.creuzerm.thermalbanner.protocol

import java.util.Locale
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Protocol driver for Phomemo M832 / M832D / M08F / sibling QuYin printers (`1F 11` + `GS v 0`).
 */
object PhomemoM832Driver : ThermalProtocolDriver {
    override val family: ProtocolFamily = ProtocolFamily.PHOMEMO_M832

    override fun capabilitiesFor(dpi: Int, headWidthDots: Int): PrinterCapabilities {
        val safeDpi = dpi.coerceIn(72, 600)
        val safeHead = headWidthDots.coerceIn(64, 4096)

        fun scaleFrom300(dotsAt300: Int): Int =
            if (safeDpi == 300) dotsAt300 else (dotsAt300 * safeDpi / 300f).roundToInt().coerceAtLeast(64)

        val rolls = buildList {
            if (safeDpi == 300 && safeHead == 2352) {
                M832Protocol.RollWidth.entries.forEach { r ->
                    add(RollWidthOption(r.name, r.displayName, r.widthDots, 300))
                }
            } else {
                val fullInches = safeHead / safeDpi.toFloat()
                add(
                    RollWidthOption(
                        id = "FULL_HEAD",
                        displayName = "Full Head (${String.format(Locale.US, "%.2f\"", fullInches)} / ${safeHead}px)",
                        widthDots = safeHead,
                        dpi = safeDpi
                    )
                )
                listOf(
                    "A4" to ("A4 Roll (210mm)" to scaleFrom300(2304)),
                    "ROLL_110MM" to ("110mm Roll" to scaleFrom300(1296)),
                    "ROLL_80MM" to ("80mm Roll" to scaleFrom300(944)),
                    "ROLL_53MM" to ("53mm Roll" to scaleFrom300(624))
                ).forEach { (id, info) ->
                    if (info.second < safeHead) {
                        add(RollWidthOption(id, info.first, info.second, safeDpi))
                    }
                }
            }
        }

        val profiles = buildList {
            if (safeDpi == 300 && safeHead == 2352) {
                M832Protocol.PaperProfile.entries.forEach { p ->
                    add(
                        PaperProfileOption(
                            id = p.name,
                            displayName = p.displayName,
                            widthDots = p.widthDots,
                            pageHeightDots = p.pageHeightDots,
                            dpi = 300,
                            category = p.category,
                            defaultMediaType = p.defaultMediaType
                        )
                    )
                }
            } else {
                M832Protocol.PaperProfile.entries.forEach { p ->
                    val w = scaleFrom300(p.widthDots)
                    val h = p.pageHeightDots?.let { scaleFrom300(it) }
                    if (w <= safeHead || p.category == M832Protocol.MediaCategory.BANNER) {
                        add(
                            PaperProfileOption(
                                id = p.name,
                                displayName = p.displayName,
                                widthDots = w.coerceAtMost(safeHead),
                                pageHeightDots = h,
                                dpi = safeDpi,
                                category = p.category,
                                defaultMediaType = p.defaultMediaType
                            )
                        )
                    }
                }
            }
        }

        return PrinterCapabilities(
            family = family,
            dpi = safeDpi,
            headWidthDots = safeHead,
            supportsGapSensor = true,
            supportsBlackMark = true,
            supportsStatusQuery = true,
            supportsAutoCut = false,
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
        return M832Protocol.estimateJobBytes(
            widthDots = widthDots,
            totalHeightDots = totalHeightDots,
            blockMode = blockMode,
            darkness = darkness,
            tearFeedUnits = tearFeedUnits
        ) + autoCutMode.escPosBytes.size.toLong()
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
        return M832Protocol.estimatePagedJobBytes(
            widthDots = widthDots,
            pageHeightDots = pageHeightDots,
            pageCount = pageCount,
            darkness = darkness,
            mediaType = mediaType,
            perPageFeedUnits = perPageFeedUnits
        ) + (autoCutMode.escPosBytes.size.toLong() * pageCount.toLong())
    }

    override fun buildFeedOnly(lines: Int, mediaType: M832Protocol.MediaType): ByteArray =
        M832Protocol.buildFeedOnly(lines, mediaType)

    override fun buildStatusQuerySequence(): ByteArray =
        M832Protocol.buildStatusQuerySequence()

    override fun parseStatusResponse(bytes: ByteArray): M832Protocol.PrinterHardwareStatus =
        M832Protocol.parseStatusResponse(bytes)

    override fun buildCompletionFenceSequence(): ByteArray = M832Protocol.buildStatusQueryOnly()

    override fun isCompletionFenceReply(accumulatedPostStreamRx: ByteArray): Boolean {
        val status = M832Protocol.parseStatusResponse(accumulatedPostStreamRx)
        return status.batteryPercent != null ||
            status.paperOk != null ||
            status.coverClosed != null ||
            status.overheat != null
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
        val bitOrder = bitOrderOverride ?: family.defaultBitOrder
        if (bitOrder == BitOrder.MSB_FIRST && autoCutMode == AutoCutMode.DISABLED) {
            M832Protocol.streamRasterJob(
                widthDots = widthDots,
                totalHeightDots = totalHeightDots,
                darkness = darkness,
                blockMode = blockMode,
                tearFeedUnits = tearFeedUnits,
                bandHeight = bandHeight,
                ditherMode = ditherMode,
                adjustments = adjustments,
                cooldownEveryLines = cooldownEveryLines,
                cooldownSeconds = cooldownSeconds,
                onCooldownPause = onCooldownPause,
                renderBandLuma = renderBandLuma,
                emitBytes = emitBytes
            )
            return
        }

        require(widthDots > 0) { "widthDots must be > 0" }
        require(totalHeightDots > 0) { "totalHeightDots must be > 0" }
        require(bandHeight > 0) { "bandHeight must be > 0" }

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

        send(M832Protocol.buildHeader(darkness, M832Protocol.MediaType.CONTINUOUS))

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

        send(M832Protocol.buildPageFeed(tearFeedUnits))
        if (autoCutMode.escPosBytes.isNotEmpty()) {
            send(autoCutMode.escPosBytes)
        }
        send(M832Protocol.buildStatusQueryOnly())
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
        val bitOrder = bitOrderOverride ?: family.defaultBitOrder
        if (bitOrder == BitOrder.MSB_FIRST && autoCutMode == AutoCutMode.DISABLED) {
            M832Protocol.streamPagedJob(
                widthDots = widthDots,
                pageHeightDots = pageHeightDots,
                pageCount = pageCount,
                darkness = darkness,
                mediaType = mediaType,
                perPageFeedUnits = perPageFeedUnits,
                bandHeight = bandHeight,
                ditherMode = ditherMode,
                adjustments = adjustments,
                renderPageBandLuma = renderPageBandLuma,
                emitBytes = emitBytes
            )
            return
        }

        require(widthDots > 0) { "widthDots must be > 0" }
        require(pageHeightDots > 0) { "pageHeightDots must be > 0" }
        require(pageCount > 0) { "pageCount must be > 0" }
        require(bandHeight > 0) { "bandHeight must be > 0" }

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

        val headerBytes = M832Protocol.buildHeader(darkness, mediaType)
        val feedBytes = M832Protocol.buildPageFeed(perPageFeedUnits)

        for (pageIndex in 0 until pageCount) {
            val encoder = StreamingMonochromeEncoder(widthDots, ditherMode, adjustments.threshold, bitOrder)
            send(headerBytes)

            var y = 0
            while (y < pageHeightDots) {
                val blockLines = min(pageHeightDots - y, M832Protocol.MAX_GSV0_LINES)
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

        send(M832Protocol.buildStatusQueryOnly())
    }
}
