package com.creuzerm.thermalbanner.protocol

import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Wire protocol and streaming 1-bit monochrome encoder for Phomemo M832 / M832D thermal printers.
 *
 * Protocol verified against `vivier/phomemo-tools` (`rastertopm832.py`) and QuYin `M832.GPD` / `M08FUNI.DLL` / `S821mon.dll`:
 * - Resolution: 300 x 300 DPI
 * - Media header: `1F 11 0A` (gap/die-cut label), `1F 11 0B` (continuous roll), `1F 11 26` (black mark)
 * - Optional darkness: `1F 11 02 <level>` (1=Light, 2=Medium, 4=Dark)
 * - Raw compression: `1F 11 35 00`
 * - Raster block: `1D 76 30 <mode> <xL> <xH> <yL> <yH> <MSB-first bitmap, 1=black>`
 * - Footer / Query: optional `1B 64 <n>` feed, `1F 11 11` (status query)
 */
object M832Protocol {
    const val DPI: Int = 300
    const val MAX_GSV0_LINES: Int = 65535
    const val DEFAULT_BAND_HEIGHT: Int = 256
    const val FULL_HEAD_WIDTH_DOTS: Int = 2352

    private const val ESC: Byte = 0x1B
    private const val GS: Byte = 0x1D
    private const val US: Byte = 0x1F

    const val MEDIA_GAP_LABEL: Byte = 0x0A
    const val MEDIA_CONTINUOUS: Byte = 0x0B
    const val MEDIA_BLACK_MARK: Byte = 0x26

    enum class RollWidth(val displayName: String, val widthDots: Int) {
        LETTER_SAFE("8.5\" Letter Roll (Safe 7.84\")", 2352),
        LETTER_WIDE("8.5\" Letter Roll (Wide 8.32\")", 2496),
        A4("A4 Roll (210mm / 7.68\")", 2304),
        ROLL_110MM("110mm Roll", 1296),
        ROLL_80MM("80mm Roll", 944),
        ROLL_53MM("53mm Roll", 624);

        val bytesPerLine: Int get() = (widthDots + 7) / 8
        val widthInches: Float get() = widthDots / DPI.toFloat()
    }

    enum class MediaCategory(val displayName: String) {
        BANNER("Banner Roll"),
        FANFOLD("Fan-Fold Sheet"),
        LABEL("4x6 & Labels")
    }

    enum class MediaType(val displayName: String, val code: Byte) {
        CONTINUOUS("Continuous Roll (0x0B)", MEDIA_CONTINUOUS),
        GAP_LABEL("Gap / Die-Cut Labels (0x0A)", MEDIA_GAP_LABEL),
        BLACK_MARK("Black Mark (0x26)", MEDIA_BLACK_MARK),
        CUT_SHEET("Plain Fan-Fold Pad (0x0B)", MEDIA_CONTINUOUS)
    }

    enum class LabelAlignment(val displayName: String) {
        NATIVE_AUTO("Auto (Native Width)"),
        LEFT_ON_HEAD("Left Edge (Full Head)"),
        CENTER_ON_HEAD("Center (Full Head)"),
        RIGHT_ON_HEAD("Right Edge (Full Head)")
    }

    enum class PaperProfile(
        val displayName: String,
        val widthDots: Int,
        val pageHeightDots: Int?,
        val category: MediaCategory,
        val defaultMediaType: MediaType
    ) {
        BANNER_LETTER_SAFE("8.5\" Banner Roll (Safe)", 2352, null, MediaCategory.BANNER, MediaType.CONTINUOUS),
        BANNER_LETTER_WIDE("8.5\" Banner Roll (Wide)", 2496, null, MediaCategory.BANNER, MediaType.CONTINUOUS),
        BANNER_A4("A4 Banner Roll", 2304, null, MediaCategory.BANNER, MediaType.CONTINUOUS),
        BANNER_110MM("110mm Roll", 1296, null, MediaCategory.BANNER, MediaType.CONTINUOUS),
        BANNER_80MM("80mm Roll", 944, null, MediaCategory.BANNER, MediaType.CONTINUOUS),
        BANNER_53MM("53mm Roll", 624, null, MediaCategory.BANNER, MediaType.CONTINUOUS),
        FANFOLD_LETTER("8.5\" × 11\" Fan-Fold Letter", 2352, 3300, MediaCategory.FANFOLD, MediaType.BLACK_MARK),
        FANFOLD_A4("A4 Fan-Fold Sheet", 2304, 3508, MediaCategory.FANFOLD, MediaType.BLACK_MARK),
        LABEL_4X6("4\" × 6\" Shipping Label", 1200, 1800, MediaCategory.LABEL, MediaType.GAP_LABEL),
        LABEL_4X4("4\" × 4\" Label", 1200, 1200, MediaCategory.LABEL, MediaType.GAP_LABEL),
        LABEL_3X2("3\" × 2\" Label", 904, 600, MediaCategory.LABEL, MediaType.GAP_LABEL),
        LABEL_2X1("2\" × 1\" Label", 600, 300, MediaCategory.LABEL, MediaType.GAP_LABEL);

        val bytesPerLine: Int get() = (widthDots + 7) / 8
        val widthInches: Float get() = widthDots / DPI.toFloat()
        val heightInches: Float? get() = pageHeightDots?.let { it / DPI.toFloat() }
    }

    enum class Darkness(val displayName: String, val code: Byte?) {
        DEFAULT("Printer Default", null),
        LIGHT("Light", 1),
        MEDIUM("Medium", 2),
        DARK("Dark", 4)
    }

    enum class DitherMode(val displayName: String) {
        FLOYD_STEINBERG("Floyd-Steinberg"),
        ATKINSON("Atkinson (High Contrast)"),
        THRESHOLD("Hard B&W Threshold")
    }

    enum class BlockMode(val displayName: String, val maxLinesPerBlock: Int) {
        SEAMLESS("Seamless (up to 18 ft/block)", MAX_GSV0_LINES),
        CHUNKED_255("Chunked (255 lines/block)", 255)
    }

    data class ImageAdjustments(
        val brightness: Int = 0,
        val contrast: Float = 1.0f,
        val threshold: Int = 128,
        val invert: Boolean = false,
        val mirrorHorizontal: Boolean = false,
        val whiteClip: Int = 255
    ) {
        val isLumaIdentity: Boolean
            get() = brightness == 0 && contrast == 1.0f && !invert && whiteClip >= 255

        val isRemoveBackgroundEnabled: Boolean
            get() = whiteClip < 255
    }

    data class PrinterHardwareStatus(
        val batteryPercent: Int?,
        val paperOk: Boolean?,
        val coverClosed: Boolean?,
        val overheat: Boolean?,
        val rawHex: String
    )

    fun adjustLuma(rawLuma: Int, adj: ImageAdjustments): Int {
        val clamped = rawLuma.coerceIn(0, 255)
        if (adj.isLumaIdentity) return clamped
        val toned = ((clamped - 128f) * adj.contrast + 128f + adj.brightness.toFloat())
            .roundToInt()
            .coerceIn(0, 255)
        val clipped = if (adj.whiteClip < 255 && toned >= adj.whiteClip) 255 else toned
        return if (adj.invert) 255 - clipped else clipped
    }

    fun mirrorLumaRow(row: IntArray, width: Int) {
        var left = 0
        var right = width - 1
        while (left < right) {
            val tmp = row[left]
            row[left] = row[right]
            row[right] = tmp
            left++
            right--
        }
    }

    fun parsePageRange(expr: String, totalPages: Int, reverseOrder: Boolean = false): List<Int> {
        if (totalPages <= 0) return emptyList()
        val trimmed = expr.trim()
        val selected = linkedSetOf<Int>()
        if (trimmed.isEmpty() || trimmed.equals("all", ignoreCase = true)) {
            for (i in 0 until totalPages) selected.add(i)
        } else {
            val parts = trimmed.split(',')
            for (rawPart in parts) {
                val part = rawPart.trim()
                if (part.isEmpty()) continue
                val dashIdx = part.indexOf('-')
                if (dashIdx >= 0) {
                    val start = part.substring(0, dashIdx).trim().toIntOrNull()
                    val end = part.substring(dashIdx + 1).trim().toIntOrNull()
                    if (start != null && end != null) {
                        val lo = min(start, end)
                        val hi = max(start, end)
                        if (hi >= 1 && lo <= totalPages) {
                            for (p in max(1, lo)..min(totalPages, hi)) {
                                selected.add(p - 1)
                            }
                        }
                    }
                } else {
                    val page = part.toIntOrNull()
                    if (page != null && page in 1..totalPages) {
                        selected.add(page - 1)
                    }
                }
            }
        }
        val list = selected.toList()
        return if (reverseOrder) list.asReversed() else list
    }

    fun buildHeader(darkness: Darkness, continuous: Boolean = true): ByteArray {
        return buildHeader(darkness, if (continuous) MediaType.CONTINUOUS else MediaType.BLACK_MARK)
    }

    fun buildHeader(darkness: Darkness, mediaType: MediaType): ByteArray {
        val out = ByteArrayOutputStream(16)
        out.write(byteArrayOf(US, 0x11, mediaType.code))
        darkness.code?.let { level ->
            out.write(byteArrayOf(US, 0x11, 0x02, level))
        }
        out.write(byteArrayOf(US, 0x11, 0x35, 0x00))
        return out.toByteArray()
    }

    fun buildRasterBlockHeader(bytesPerLine: Int, lineCount: Int, mode: Int = 0): ByteArray {
        require(bytesPerLine in 1..65535) { "bytesPerLine out of range: $bytesPerLine" }
        require(lineCount in 1..MAX_GSV0_LINES) { "lineCount out of range: $lineCount" }
        require(mode in 0..3) { "mode out of range: $mode" }
        return byteArrayOf(
            GS,
            'v'.code.toByte(),
            '0'.code.toByte(),
            mode.toByte(),
            (bytesPerLine and 0xFF).toByte(),
            ((bytesPerLine ushr 8) and 0xFF).toByte(),
            (lineCount and 0xFF).toByte(),
            ((lineCount ushr 8) and 0xFF).toByte()
        )
    }

    fun buildPageFeed(units: Int): ByteArray {
        val clamped = units.coerceIn(0, 255)
        if (clamped == 0) return ByteArray(0)
        if (clamped == 3) {
            return byteArrayOf(ESC, 'd'.code.toByte(), 0x01, ESC, 'd'.code.toByte(), 0x02)
        }
        return byteArrayOf(ESC, 'd'.code.toByte(), clamped.toByte())
    }

    fun buildStatusQueryOnly(): ByteArray = byteArrayOf(US, 0x11, 0x11)

    /**
     * Polling sequence derived from `S821mon.dll` status table (`1F 11 11`, `1F 11 12`, `1F 11 09`).
     */
    fun buildStatusQuerySequence(): ByteArray = byteArrayOf(
        US, 0x11, 0x11,
        US, 0x11, 0x12,
        US, 0x11, 0x09
    )

    fun parseStatusResponse(bytes: ByteArray): PrinterHardwareStatus {
        val rawHex = if (bytes.isEmpty()) "(no reply)" else bytes.joinToString(" ") { "%02X".format(it) }
        var battery: Int? = null
        var paperOk: Boolean? = null
        var coverClosed: Boolean? = null
        var overheat: Boolean? = null

        var i = 0
        while (i <= bytes.size - 3) {
            if (bytes[i] == 0x1A.toByte()) {
                val tag = bytes[i + 1].toInt() and 0xFF
                val v = bytes[i + 2].toInt() and 0xFF
                when (tag) {
                    0x04 -> battery = v.coerceIn(0, 100)
                    0x05 -> paperOk = (v == 0x88)
                    0x06 -> coverClosed = (v == 0x98)
                    0x07 -> overheat = (v == 0xA9)
                }
                i += 3
            } else {
                i++
            }
        }
        return PrinterHardwareStatus(
            batteryPercent = battery,
            paperOk = paperOk,
            coverClosed = coverClosed,
            overheat = overheat,
            rawHex = rawHex
        )
    }

    fun buildFooter(tearFeedUnits: Int = 3): ByteArray {
        val out = ByteArrayOutputStream(12)
        val feed = buildPageFeed(tearFeedUnits)
        if (feed.isNotEmpty()) out.write(feed)
        out.write(buildStatusQueryOnly())
        return out.toByteArray()
    }

    fun buildFeedOnly(lines: Int = 4, mediaType: MediaType = MediaType.CONTINUOUS): ByteArray {
        val clamped = lines.coerceIn(1, 255)
        return byteArrayOf(
            US, 0x11, mediaType.code,
            ESC, 'd'.code.toByte(), clamped.toByte(),
            US, 0x11, 0x11
        )
    }

    fun estimateJobBytes(
        widthDots: Int,
        totalHeightDots: Int,
        blockMode: BlockMode,
        darkness: Darkness,
        tearFeedUnits: Int
    ): Long {
        if (totalHeightDots <= 0) return 0L
        val bytesPerLine = (widthDots + 7) / 8
        val headerLen = buildHeader(darkness, MediaType.CONTINUOUS).size.toLong()
        val footerLen = buildFooter(tearFeedUnits).size.toLong()
        val blockCount = ((totalHeightDots.toLong() + blockMode.maxLinesPerBlock - 1) / blockMode.maxLinesPerBlock)
        val rasterBytes = bytesPerLine.toLong() * totalHeightDots.toLong()
        return headerLen + (blockCount * 8L) + rasterBytes + footerLen
    }

    fun estimatePagedJobBytes(
        widthDots: Int,
        pageHeightDots: Int,
        pageCount: Int,
        darkness: Darkness,
        mediaType: MediaType,
        perPageFeedUnits: Int
    ): Long {
        if (pageHeightDots <= 0 || pageCount <= 0) return 0L
        val bytesPerLine = (widthDots + 7) / 8
        val headerLen = buildHeader(darkness, mediaType).size.toLong()
        val feedLen = buildPageFeed(perPageFeedUnits).size.toLong()
        val blockCountPerPage = ((pageHeightDots.toLong() + MAX_GSV0_LINES - 1) / MAX_GSV0_LINES)
        val perPageBytes = headerLen + (blockCountPerPage * 8L) + (bytesPerLine.toLong() * pageHeightDots.toLong()) + feedLen
        return (perPageBytes * pageCount.toLong()) + buildStatusQueryOnly().size.toLong()
    }

    fun argbToLuma(argb: Int): Int {
        val a = (argb ushr 24) and 0xFF
        if (a == 0) return 255
        val r = (argb ushr 16) and 0xFF
        val g = (argb ushr 8) and 0xFF
        val b = argb and 0xFF
        return if (a == 255) {
            (299 * r + 587 * g + 114 * b) / 1000
        } else {
            val invA = 255 - a
            val cr = (r * a + 255 * invA) / 255
            val cg = (g * a + 255 * invA) / 255
            val cb = (b * a + 255 * invA) / 255
            (299 * cr + 587 * cg + 114 * cb) / 1000
        }
    }

    /**
     * Streams a continuous raster print job in bounded vertical bands with optional thermal cooldown pauses.
     */
    suspend fun streamRasterJob(
        widthDots: Int,
        totalHeightDots: Int,
        darkness: Darkness,
        blockMode: BlockMode,
        tearFeedUnits: Int,
        bandHeight: Int = DEFAULT_BAND_HEIGHT,
        ditherMode: DitherMode,
        adjustments: ImageAdjustments = ImageAdjustments(),
        cooldownEveryLines: Int = 0,
        cooldownSeconds: Int = 0,
        onCooldownPause: (suspend (seconds: Int) -> Unit)? = null,
        renderBandLuma: (startY: Int, rows: Int) -> IntArray,
        emitBytes: suspend (bytes: ByteArray, progress: Float) -> Unit
    ) {
        require(widthDots > 0) { "widthDots must be > 0" }
        require(totalHeightDots > 0) { "totalHeightDots must be > 0" }
        require(bandHeight > 0) { "bandHeight must be > 0" }

        val bytesPerLine = (widthDots + 7) / 8
        val encoder = StreamingMonochromeEncoder(widthDots, ditherMode, adjustments.threshold)
        val totalEstimated = estimateJobBytes(widthDots, totalHeightDots, blockMode, darkness, tearFeedUnits)
            .coerceAtLeast(1L)
        var bytesEmitted = 0L
        var linesSinceCooldown = 0

        suspend fun send(chunk: ByteArray) {
            if (chunk.isEmpty()) return
            bytesEmitted += chunk.size
            val progress = (bytesEmitted.toDouble() / totalEstimated.toDouble()).toFloat().coerceIn(0f, 1f)
            emitBytes(chunk, progress)
        }

        send(buildHeader(darkness, MediaType.CONTINUOUS))

        var y = 0
        while (y < totalHeightDots) {
            val blockLines = min(totalHeightDots - y, blockMode.maxLinesPerBlock)
            send(buildRasterBlockHeader(bytesPerLine, blockLines))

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
                            rowSlice[x] = adjustLuma(rowSlice[x], adjustments)
                        }
                    }
                    if (adjustments.mirrorHorizontal) {
                        mirrorLumaRow(rowSlice, widthDots)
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

        send(buildFooter(tearFeedUnits))
    }

    /**
     * Streams a multi-page fan-fold or die-cut label print job where each page emits its own
     * media header and raster block, with an optional per-page feed and a single trailing status query.
     */
    suspend fun streamPagedJob(
        widthDots: Int,
        pageHeightDots: Int,
        pageCount: Int,
        darkness: Darkness,
        mediaType: MediaType,
        perPageFeedUnits: Int,
        bandHeight: Int = DEFAULT_BAND_HEIGHT,
        ditherMode: DitherMode,
        adjustments: ImageAdjustments = ImageAdjustments(),
        renderPageBandLuma: (pageIndex: Int, startY: Int, rows: Int) -> IntArray,
        emitBytes: suspend (bytes: ByteArray, progress: Float) -> Unit
    ) {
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
            perPageFeedUnits = perPageFeedUnits
        ).coerceAtLeast(1L)
        var bytesEmitted = 0L

        suspend fun send(chunk: ByteArray) {
            if (chunk.isEmpty()) return
            bytesEmitted += chunk.size
            val progress = (bytesEmitted.toDouble() / totalEstimated.toDouble()).toFloat().coerceIn(0f, 1f)
            emitBytes(chunk, progress)
        }

        val headerBytes = buildHeader(darkness, mediaType)
        val feedBytes = buildPageFeed(perPageFeedUnits)

        for (pageIndex in 0 until pageCount) {
            val encoder = StreamingMonochromeEncoder(widthDots, ditherMode, adjustments.threshold)
            send(headerBytes)

            var y = 0
            while (y < pageHeightDots) {
                val blockLines = min(pageHeightDots - y, MAX_GSV0_LINES)
                send(buildRasterBlockHeader(bytesPerLine, blockLines))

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
                                rowSlice[x] = adjustLuma(rowSlice[x], adjustments)
                            }
                        }
                        if (adjustments.mirrorHorizontal) {
                            mirrorLumaRow(rowSlice, widthDots)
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
        }

        send(buildStatusQueryOnly())
    }
}

/**
 * Stateful row-by-row 1-bit monochrome encoder supporting Floyd-Steinberg and Atkinson dithering
 * seamlessly across horizontal band boundaries.
 */
class StreamingMonochromeEncoder(
    val widthDots: Int,
    val ditherMode: M832Protocol.DitherMode,
    val threshold: Int = 128,
    val bitOrder: BitOrder = BitOrder.MSB_FIRST
) {
    val bytesPerLine: Int = (widthDots + 7) / 8

    // Padded by 2 elements on left and right to avoid bounds checks during error diffusion.
    private var errRow0 = FloatArray(widthDots + 4)
    private var errRow1 = FloatArray(widthDots + 4)
    private var errRow2 = FloatArray(widthDots + 4)

    private fun setBit(packed: ByteArray, x: Int) {
        val mask = if (bitOrder == BitOrder.MSB_FIRST) {
            0x80 ushr (x and 7)
        } else {
            0x01 shl (x and 7)
        }
        packed[x ushr 3] = (packed[x ushr 3].toInt() or mask).toByte()
    }

    fun encodeLumaRow(lumaRow: IntArray): ByteArray {
        require(lumaRow.size >= widthDots) {
            "Expected at least $widthDots luma values, got ${lumaRow.size}"
        }
        val packed = ByteArray(bytesPerLine)

        when (ditherMode) {
            M832Protocol.DitherMode.THRESHOLD -> {
                for (x in 0 until widthDots) {
                    if (lumaRow[x] < threshold) {
                        setBit(packed, x)
                    }
                }
            }

            M832Protocol.DitherMode.FLOYD_STEINBERG -> {
                for (x in 0 until widthDots) {
                    val idx = x + 2
                    val oldVal = (lumaRow[x].toFloat() + errRow0[idx]).coerceIn(0f, 255f)
                    val isBlack = oldVal < threshold
                    val newVal = if (isBlack) 0f else 255f
                    if (isBlack) {
                        setBit(packed, x)
                    }
                    val err = oldVal - newVal
                    errRow0[idx + 1] += err * (7f / 16f)
                    errRow1[idx - 1] += err * (3f / 16f)
                    errRow1[idx] += err * (5f / 16f)
                    errRow1[idx + 1] += err * (1f / 16f)
                }
                val recycled = errRow0
                recycled.fill(0f)
                errRow0 = errRow1
                errRow1 = recycled
            }

            M832Protocol.DitherMode.ATKINSON -> {
                for (x in 0 until widthDots) {
                    val idx = x + 2
                    val oldVal = (lumaRow[x].toFloat() + errRow0[idx]).coerceIn(0f, 255f)
                    val isBlack = oldVal < threshold
                    val newVal = if (isBlack) 0f else 255f
                    if (isBlack) {
                        setBit(packed, x)
                    }
                    val e = (oldVal - newVal) / 8f
                    errRow0[idx + 1] += e
                    errRow0[idx + 2] += e
                    errRow1[idx - 1] += e
                    errRow1[idx] += e
                    errRow1[idx + 1] += e
                    errRow2[idx] += e
                }
                val recycled = errRow0
                recycled.fill(0f)
                errRow0 = errRow1
                errRow1 = errRow2
                errRow2 = recycled
            }
        }
        return packed
    }
}
