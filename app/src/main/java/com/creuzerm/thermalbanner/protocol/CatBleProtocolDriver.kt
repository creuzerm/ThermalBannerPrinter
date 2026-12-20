package com.creuzerm.thermalbanner.protocol

import java.io.ByteArrayOutputStream
import java.util.Locale
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * CRC-8 (`0x07` polynomial) `51 78` BLE packet protocol driver used by Core Innovations CTP500
 * BLE hardware revisions and MX/GB/GT "Cat Printer" pocket thermal printers.
 */
object CatBleProtocolDriver : ThermalProtocolDriver {
    override val family: ProtocolFamily = ProtocolFamily.CAT_BLE_5178

    private const val MAGIC_0: Byte = 0x51
    private const val MAGIC_1: Byte = 0x78
    private const val TRAILER: Byte = 0xFF.toByte()

    private const val CMD_FEED: Int = 0xA1
    private const val CMD_DRAW_BITMAP: Int = 0xA2
    private const val CMD_GET_STATE: Int = 0xA3
    private const val CMD_LATTICE: Int = 0xA6
    private const val CMD_FLOW_CONTROL: Int = 0xAE
    private const val CMD_SET_ENERGY: Int = 0xAF
    private const val CMD_DRAW_MODE: Int = 0xBE

    private val START_LATTICE_PAYLOAD = byteArrayOf(
        0xAA.toByte(), 0x55, 0x17, 0x38, 0x44, 0x5F, 0x5F, 0x5F, 0x44, 0x38, 0x2C
    )
    private val END_LATTICE_PAYLOAD = byteArrayOf(
        0xAA.toByte(), 0x55, 0x17, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x17
    )

    fun crc8(data: ByteArray): Byte {
        var crc = 0
        for (b in data) {
            crc = crc xor (b.toInt() and 0xFF)
            for (bit in 0 until 8) {
                crc = if ((crc and 0x80) != 0) {
                    ((crc shl 1) xor 0x07) and 0xFF
                } else {
                    (crc shl 1) and 0xFF
                }
            }
        }
        return crc.toByte()
    }

    fun buildPacket(cmd: Int, payload: ByteArray): ByteArray {
        val len = payload.size
        val out = ByteArray(8 + len)
        out[0] = MAGIC_0
        out[1] = MAGIC_1
        out[2] = (cmd and 0xFF).toByte()
        out[3] = 0x00
        out[4] = (len and 0xFF).toByte()
        out[5] = ((len ushr 8) and 0xFF).toByte()
        if (len > 0) {
            System.arraycopy(payload, 0, out, 6, len)
        }
        out[6 + len] = crc8(payload)
        out[7 + len] = TRAILER
        return out
    }

    fun buildStartSequence(darkness: M832Protocol.Darkness): ByteArray {
        val energy = when (darkness) {
            M832Protocol.Darkness.LIGHT -> 0x2000
            M832Protocol.Darkness.DEFAULT, M832Protocol.Darkness.MEDIUM -> 0x3000
            M832Protocol.Darkness.DARK -> 0x4500
        }
        val out = ByteArrayOutputStream(40)
        out.write(buildPacket(CMD_SET_ENERGY, byteArrayOf((energy and 0xFF).toByte(), ((energy ushr 8) and 0xFF).toByte())))
        out.write(buildPacket(CMD_DRAW_MODE, byteArrayOf(0x00)))
        out.write(buildPacket(CMD_LATTICE, START_LATTICE_PAYLOAD))
        return out.toByteArray()
    }

    fun buildEndSequence(feedUnits: Int): ByteArray {
        val out = ByteArrayOutputStream(32)
        val dotLines = (feedUnits * 24).coerceIn(0, 1000)
        if (dotLines > 0) {
            out.write(
                buildPacket(
                    CMD_FEED,
                    byteArrayOf((dotLines and 0xFF).toByte(), ((dotLines ushr 8) and 0xFF).toByte())
                )
            )
        }
        out.write(buildPacket(CMD_LATTICE, END_LATTICE_PAYLOAD))
        return out.toByteArray()
    }

    override fun capabilitiesFor(dpi: Int, headWidthDots: Int): PrinterCapabilities {
        val safeDpi = dpi.coerceIn(72, 600)
        val safeHead = headWidthDots.coerceIn(64, 4096)
        val fullInches = safeHead / safeDpi.toFloat()

        val rolls = listOf(
            RollWidthOption(
                id = "FULL_HEAD",
                displayName = "57mm Roll (${String.format(Locale.US, "%.2f\"", fullInches)} / ${safeHead}px)",
                widthDots = safeHead,
                dpi = safeDpi
            )
        )

        val profiles = listOf(
            PaperProfileOption(
                id = "BANNER_CONTINUOUS",
                displayName = "Continuous Roll (${String.format(Locale.US, "%.2f\"", fullInches)})",
                widthDots = safeHead,
                pageHeightDots = null,
                dpi = safeDpi,
                category = M832Protocol.MediaCategory.BANNER,
                defaultMediaType = M832Protocol.MediaType.CONTINUOUS
            ),
            PaperProfileOption(
                id = "STRIP_2X3",
                displayName = "Pocket Strip (2\" × 3\")",
                widthDots = safeHead,
                pageHeightDots = safeDpi * 3,
                dpi = safeDpi,
                category = M832Protocol.MediaCategory.LABEL,
                defaultMediaType = M832Protocol.MediaType.CONTINUOUS
            ),
            PaperProfileOption(
                id = "LABEL_2X1",
                displayName = "2\" × 1\" Sticker",
                widthDots = (2f * safeDpi).roundToInt().coerceAtMost(safeHead),
                pageHeightDots = safeDpi,
                dpi = safeDpi,
                category = M832Protocol.MediaCategory.LABEL,
                defaultMediaType = M832Protocol.MediaType.CONTINUOUS
            )
        )

        return PrinterCapabilities(
            family = family,
            dpi = safeDpi,
            headWidthDots = safeHead,
            supportsGapSensor = false,
            supportsBlackMark = false,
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
        val bytesPerLine = (widthDots + 7) / 8
        val startLen = buildStartSequence(darkness).size.toLong()
        val endLen = buildEndSequence(tearFeedUnits).size.toLong()
        val perRowPacketBytes = (8 + bytesPerLine).toLong()
        return startLen + (perRowPacketBytes * totalHeightDots.toLong()) + endLen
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
        val startLen = buildStartSequence(darkness).size.toLong()
        val endLen = buildEndSequence(perPageFeedUnits).size.toLong()
        val perRowPacketBytes = (8 + bytesPerLine).toLong()
        val perPage = startLen + (perRowPacketBytes * pageHeightDots.toLong()) + endLen
        return perPage * pageCount.toLong()
    }

    override fun buildFeedOnly(lines: Int, mediaType: M832Protocol.MediaType): ByteArray {
        val dotLines = (lines * 24).coerceIn(24, 1000)
        return buildPacket(
            CMD_FEED,
            byteArrayOf((dotLines and 0xFF).toByte(), ((dotLines ushr 8) and 0xFF).toByte())
        )
    }

    override fun buildStatusQuerySequence(): ByteArray =
        buildPacket(CMD_GET_STATE, byteArrayOf(0x00))

    override fun parseStatusResponse(bytes: ByteArray): M832Protocol.PrinterHardwareStatus {
        val rawHex = if (bytes.isEmpty()) "(no reply)" else bytes.joinToString(" ") { "%02X".format(it) }
        var paperOk: Boolean? = null
        var coverClosed: Boolean? = null
        var overheat: Boolean? = null
        if (bytes.size >= 8 &&
            bytes[0] == MAGIC_0 &&
            bytes[1] == MAGIC_1 &&
            (bytes[2].toInt() and 0xFF) == CMD_GET_STATE
        ) {
            val payloadLen = (bytes[4].toInt() and 0xFF) or ((bytes[5].toInt() and 0xFF) shl 8)
            if (payloadLen >= 1 && bytes.size >= 6 + payloadLen) {
                val flags = bytes[6].toInt() and 0xFF
                paperOk = (flags and 0x01) == 0
                coverClosed = (flags and 0x02) == 0
                overheat = (flags and 0x04) != 0
            }
        }
        return M832Protocol.PrinterHardwareStatus(
            batteryPercent = null,
            paperOk = paperOk,
            coverClosed = coverClosed,
            overheat = overheat,
            rawHex = rawHex
        )
    }

    override fun parseFlowControlSignal(rxChunk: ByteArray): FlowControlSignal? {
        var lastSignal: FlowControlSignal? = null
        var i = 0
        while (i <= rxChunk.size - 8) {
            if (rxChunk[i] == MAGIC_0 &&
                rxChunk[i + 1] == MAGIC_1 &&
                (rxChunk[i + 2].toInt() and 0xFF) == CMD_FLOW_CONTROL
            ) {
                val payloadLen = (rxChunk[i + 4].toInt() and 0xFF) or ((rxChunk[i + 5].toInt() and 0xFF) shl 8)
                val trailerIdx = i + 7 + payloadLen
                if (payloadLen >= 1 && trailerIdx < rxChunk.size && rxChunk[trailerIdx] == TRAILER) {
                    val payload0 = rxChunk[i + 6].toInt() and 0xFF
                    if ((payload0 and 0x10) != 0) {
                        lastSignal = FlowControlSignal.PAUSE
                    } else if (payload0 == 0x00) {
                        lastSignal = FlowControlSignal.RESUME
                    }
                    i += 8 + payloadLen
                    continue
                }
            }
            i++
        }
        return lastSignal
    }

    override fun buildCompletionFenceSequence(): ByteArray = buildStatusQuerySequence()

    override fun isCompletionFenceReply(accumulatedPostStreamRx: ByteArray): Boolean {
        var i = 0
        while (i <= accumulatedPostStreamRx.size - 8) {
            if (accumulatedPostStreamRx[i] == MAGIC_0 &&
                accumulatedPostStreamRx[i + 1] == MAGIC_1 &&
                (accumulatedPostStreamRx[i + 2].toInt() and 0xFF) == CMD_GET_STATE
            ) {
                val payloadLen = (accumulatedPostStreamRx[i + 4].toInt() and 0xFF) or
                    ((accumulatedPostStreamRx[i + 5].toInt() and 0xFF) shl 8)
                val trailerIdx = i + 7 + payloadLen
                if (payloadLen >= 1 && trailerIdx < accumulatedPostStreamRx.size && accumulatedPostStreamRx[trailerIdx] == TRAILER) {
                    return true
                }
            }
            i++
        }
        return false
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

        send(buildStartSequence(darkness))

        var y = 0
        while (y < totalHeightDots) {
            val rows = min(bandHeight, totalHeightDots - y)
            val bandLuma = renderBandLuma(y, rows)
            require(bandLuma.size >= rows * widthDots) {
                "renderBandLuma returned ${bandLuma.size} pixels, expected at least ${rows * widthDots}"
            }

            val bandBuf = ByteArrayOutputStream(rows * (8 + encoder.bytesPerLine))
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
                bandBuf.write(buildPacket(CMD_DRAW_BITMAP, packedRow))
            }
            send(bandBuf.toByteArray())
            y += rows
            linesSinceCooldown += rows

            if (cooldownEveryLines > 0 && cooldownSeconds > 0 &&
                linesSinceCooldown >= cooldownEveryLines &&
                y < totalHeightDots
            ) {
                linesSinceCooldown = 0
                onCooldownPause?.invoke(cooldownSeconds)
            }
        }

        send(buildEndSequence(tearFeedUnits))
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

        val startSeq = buildStartSequence(darkness)
        val endSeq = buildEndSequence(perPageFeedUnits)

        for (pageIndex in 0 until pageCount) {
            val encoder = StreamingMonochromeEncoder(widthDots, ditherMode, adjustments.threshold, bitOrder)
            send(startSeq)

            var y = 0
            while (y < pageHeightDots) {
                val rows = min(bandHeight, pageHeightDots - y)
                val bandLuma = renderPageBandLuma(pageIndex, y, rows)
                require(bandLuma.size >= rows * widthDots) {
                    "renderPageBandLuma returned ${bandLuma.size} pixels, expected at least ${rows * widthDots}"
                }

                val bandBuf = ByteArrayOutputStream(rows * (8 + encoder.bytesPerLine))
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
                    bandBuf.write(buildPacket(CMD_DRAW_BITMAP, packedRow))
                }
                send(bandBuf.toByteArray())
                y += rows
            }

            send(endSeq)
        }
    }
}
