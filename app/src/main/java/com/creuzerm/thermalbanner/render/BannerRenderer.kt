package com.creuzerm.thermalbanner.render

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfRenderer
import android.media.ExifInterface
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.creuzerm.thermalbanner.data.CropPreset
import com.creuzerm.thermalbanner.icons.BannerIconSlot
import com.creuzerm.thermalbanner.icons.IconLayoutMath
import com.creuzerm.thermalbanner.icons.IconOverlay
import com.creuzerm.thermalbanner.icons.IconRect
import com.creuzerm.thermalbanner.icons.IconSpriteCache
import com.creuzerm.thermalbanner.protocol.AutoCutMode
import com.creuzerm.thermalbanner.protocol.BitOrder
import com.creuzerm.thermalbanner.protocol.M832Protocol
import com.creuzerm.thermalbanner.protocol.PhomemoM832Driver
import com.creuzerm.thermalbanner.protocol.ThermalProtocolDriver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Streaming vertical slice source for a thermal banner print job.
 * Implementations never allocate a full-length ARGB bitmap during printing;
 * they render one [bandHeight]-row slice at a time into a reusable band bitmap.
 */
interface BandSource : AutoCloseable {
    val widthDots: Int
    val totalHeightDots: Int
    val dpi: Int get() = M832Protocol.DPI

    val lengthInches: Float get() = totalHeightDots / dpi.coerceAtLeast(72).toFloat()
    val lengthFeet: Float get() = lengthInches / 12f

    fun renderBand(startY: Int, bandHeight: Int, bitmap: Bitmap)
    fun renderPreview(maxLongEdgePx: Int = 1400): Bitmap

    override fun close() {}
}

/**
 * Streams any [BandSource] through the supplied [ThermalProtocolDriver] using a single
 * reusable band bitmap (`widthDots x bandHeight`).
 */
suspend fun BandSource.streamToRaster(
    darkness: M832Protocol.Darkness,
    blockMode: M832Protocol.BlockMode,
    ditherMode: M832Protocol.DitherMode,
    tearFeedUnits: Int,
    adjustments: M832Protocol.ImageAdjustments = M832Protocol.ImageAdjustments(),
    cooldownEveryLines: Int = 0,
    cooldownSeconds: Int = 0,
    onCooldownPause: (suspend (seconds: Int) -> Unit)? = null,
    bandHeight: Int = M832Protocol.DEFAULT_BAND_HEIGHT,
    driver: ThermalProtocolDriver = PhomemoM832Driver,
    autoCutMode: AutoCutMode = AutoCutMode.DISABLED,
    bitOrderOverride: BitOrder? = null,
    emitBytes: suspend (bytes: ByteArray, progress: Float) -> Unit
) {
    val bandBitmap = Bitmap.createBitmap(widthDots, bandHeight, Bitmap.Config.ARGB_8888)
    val pixelBuf = IntArray(widthDots * bandHeight)
    try {
        driver.streamRasterJob(
            widthDots = widthDots,
            totalHeightDots = totalHeightDots,
            darkness = darkness,
            blockMode = blockMode,
            tearFeedUnits = tearFeedUnits,
            autoCutMode = autoCutMode,
            bitOrderOverride = bitOrderOverride,
            bandHeight = bandHeight,
            ditherMode = ditherMode,
            adjustments = adjustments,
            cooldownEveryLines = cooldownEveryLines,
            cooldownSeconds = cooldownSeconds,
            onCooldownPause = onCooldownPause,
            renderBandLuma = { startY, rows ->
                bandBitmap.eraseColor(Color.WHITE)
                renderBand(startY, rows, bandBitmap)
                bandBitmap.getPixels(pixelBuf, 0, widthDots, 0, 0, widthDots, rows)
                val count = rows * widthDots
                for (i in 0 until count) {
                    pixelBuf[i] = M832Protocol.argbToLuma(pixelBuf[i])
                }
                pixelBuf
            },
            emitBytes = emitBytes
        )
    } finally {
        bandBitmap.recycle()
    }
}

enum class BannerFont(
    val displayName: String,
    typefaceFactory: () -> Typeface
) {
    SANS_BOLD("Bold Sans", { Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD) }),
    SERIF_BOLD("Bold Serif", { Typeface.create(Typeface.SERIF, Typeface.BOLD) }),
    MONOSPACE_BOLD("Bold Mono", { Typeface.create(Typeface.MONOSPACE, Typeface.BOLD) }),
    CONDENSED_BOLD("Condensed", { Typeface.create("sans-serif-condensed", Typeface.BOLD) }),
    SANS_REGULAR("Clean Sans", { Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL) });

    val typeface: Typeface by lazy(typefaceFactory)
}

enum class BannerTextStyle(val displayName: String) {
    SOLID("Solid Black"),
    OUTLINE("Hollow Outline"),
    DOUBLE_OUTLINE("Bold Double Outline")
}

internal enum class TextPassStyle { STROKE, FILL }

internal data class BannerStrokeMetrics(
    val outerStrokeWidthPx: Float,
    val innerGapStrokeWidthPx: Float,
    val horizontalBleedPx: Float
)

internal data class BannerTextRenderPass(
    val style: TextPassStyle,
    val colorArgb: Int,
    val strokeWidthPx: Float
)

internal fun styleTrackingBonus(style: BannerTextStyle): Float = when (style) {
    BannerTextStyle.SOLID -> 0f
    BannerTextStyle.OUTLINE -> 0.03f
    BannerTextStyle.DOUBLE_OUTLINE -> 0.045f
}

internal fun computeBannerStrokeMetrics(
    style: BannerTextStyle,
    textSizePx: Float,
    tiles: Int = 1
): BannerStrokeMetrics {
    val safeTiles = tiles.coerceIn(1, MAX_BANNER_STRIPS)
    val safeSize = textSizePx.coerceAtLeast(1f)
    return when (style) {
        BannerTextStyle.SOLID -> BannerStrokeMetrics(0f, 0f, 0f)
        BannerTextStyle.OUTLINE -> {
            val visibleOutline = (safeSize * 0.025f).coerceIn(1.5f, 28f * safeTiles)
            BannerStrokeMetrics(
                outerStrokeWidthPx = visibleOutline * 2f,
                innerGapStrokeWidthPx = 0f,
                horizontalBleedPx = visibleOutline
            )
        }
        BannerTextStyle.DOUBLE_OUTLINE -> {
            val whiteGapVisible = (safeSize * 0.013f).coerceIn(1.5f, 14f * safeTiles)
            val outerRingVisible = (safeSize * 0.015f).coerceIn(1.5f, 16f * safeTiles)
            val totalBleed = whiteGapVisible + outerRingVisible
            BannerStrokeMetrics(
                outerStrokeWidthPx = totalBleed * 2f,
                innerGapStrokeWidthPx = whiteGapVisible * 2f,
                horizontalBleedPx = totalBleed
            )
        }
    }
}

internal fun buildBannerTextPasses(
    style: BannerTextStyle,
    textSizePx: Float,
    tiles: Int = 1
): List<BannerTextRenderPass> {
    val metrics = computeBannerStrokeMetrics(style, textSizePx, tiles)
    return when (style) {
        BannerTextStyle.SOLID -> listOf(
            BannerTextRenderPass(TextPassStyle.FILL, Color.BLACK, 0f)
        )
        BannerTextStyle.OUTLINE -> listOf(
            BannerTextRenderPass(TextPassStyle.STROKE, Color.BLACK, metrics.outerStrokeWidthPx),
            BannerTextRenderPass(TextPassStyle.FILL, Color.WHITE, 0f)
        )
        BannerTextStyle.DOUBLE_OUTLINE -> listOf(
            BannerTextRenderPass(TextPassStyle.STROKE, Color.BLACK, metrics.outerStrokeWidthPx),
            BannerTextRenderPass(TextPassStyle.STROKE, Color.WHITE, metrics.innerGapStrokeWidthPx),
            BannerTextRenderPass(TextPassStyle.FILL, Color.BLACK, 0f)
        )
    }
}

private fun applyBannerTextPass(paint: Paint, pass: BannerTextRenderPass) {
    paint.color = pass.colorArgb
    when (pass.style) {
        TextPassStyle.STROKE -> {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = pass.strokeWidthPx
            paint.strokeJoin = Paint.Join.ROUND
            paint.strokeCap = Paint.Cap.ROUND
        }
        TextPassStyle.FILL -> {
            paint.style = Paint.Style.FILL
            paint.strokeWidth = 0f
        }
    }
}

enum class BannerBorderStyle(val displayName: String) {
    NONE("No Border"),
    SINGLE_LINE("Solid Frame"),
    DOUBLE_LINE("Double Frame"),
    DASHED("Dashed Frame")
}

enum class TextPrintMode(val displayName: String) {
    BANNER("Banner (Rotated)"),
    NOTE("Note / Scroll")
}

enum class TextNoteAlignment(val displayName: String) {
    LEFT("Left"),
    CENTER("Center")
}

data class WrappedNoteLine(
    val text: String,
    val indentPx: Float = 0f
)

object TextNoteLayoutHelper {
    private val LIST_PREFIX_REGEX = Regex("^(\\s*(?:[•●▪◦‣⁃\\-*]|\\[[ xX]?\\]|\\d{1,3}[.)])\\s+)(.*)$")

    fun clampNoteFontSizePt(pt: Float): Float = pt.coerceIn(8f, 48f)

    fun noteFontSizePx(fontSizePt: Float, dpi: Int): Float =
        clampNoteFontSizePt(fontSizePt) * dpi.coerceIn(72, 600) / 72f

    fun computeNoteMarginPx(widthDots: Int, dpi: Int): Float {
        val safeDpi = dpi.coerceIn(72, 600)
        return (widthDots * 0.055f).coerceIn(safeDpi * 0.10f, safeDpi * 0.45f)
    }

    fun detectListPrefix(paragraph: String): String {
        val match = LIST_PREFIX_REGEX.matchEntire(paragraph) ?: return ""
        return match.groupValues[1]
    }

    fun wrapText(
        rawText: String,
        maxWidthPx: Float,
        measureWidth: (String) -> Float
    ): List<WrappedNoteLine> {
        val safeMaxW = maxWidthPx.coerceAtLeast(32f)
        val normalized = rawText.replace("\r\n", "\n").replace('\r', '\n')
        if (normalized.isBlank()) {
            return listOf(WrappedNoteLine(" ", 0f))
        }

        val out = mutableListOf<WrappedNoteLine>()
        val paragraphs = normalized.split('\n')
        for (paragraph in paragraphs) {
            if (paragraph.isBlank()) {
                out.add(WrappedNoteLine("", 0f))
                continue
            }

            val prefix = detectListPrefix(paragraph)
            val body = if (prefix.isNotEmpty()) paragraph.substring(prefix.length) else paragraph
            val continuationIndent = if (prefix.isNotEmpty()) {
                min(measureWidth(prefix), safeMaxW * 0.25f).coerceAtLeast(0f)
            } else {
                0f
            }

            val rawWords = body.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
            if (rawWords.isEmpty()) {
                out.add(WrappedNoteLine(prefix.trimEnd(), 0f))
                continue
            }

            var isFirstLineOfParagraph = true
            var currentLine = StringBuilder(prefix)
            var currentIndent = 0f

            fun flushCurrentLine() {
                out.add(WrappedNoteLine(currentLine.toString(), currentIndent))
                isFirstLineOfParagraph = false
                currentIndent = continuationIndent
                currentLine = StringBuilder()
            }

            for (word in rawWords) {
                val limitW = (safeMaxW - currentIndent).coerceAtLeast(16f)
                val needsSpace = currentLine.isNotEmpty() &&
                    !(isFirstLineOfParagraph && currentLine.length == prefix.length)
                val candidate = if (needsSpace) "$currentLine $word" else "$currentLine$word"

                if (measureWidth(candidate) <= limitW) {
                    if (needsSpace) currentLine.append(' ')
                    currentLine.append(word)
                } else {
                    val hasExistingContent = if (isFirstLineOfParagraph) {
                        currentLine.length > prefix.length
                    } else {
                        currentLine.isNotEmpty()
                    }
                    if (hasExistingContent) {
                        flushCurrentLine()
                    }

                    val freshLimitW = (safeMaxW - currentIndent).coerceAtLeast(16f)
                    val freshCandidate = if (currentLine.isNotEmpty()) "$currentLine$word" else word
                    if (measureWidth(freshCandidate) <= freshLimitW) {
                        currentLine.append(word)
                    } else {
                        // Break oversized tokens (e.g. long URLs) cleanly across lines.
                        var idx = 0
                        while (idx < word.length) {
                            val activeLimit = (safeMaxW - currentIndent).coerceAtLeast(16f)
                            var end = idx + 1
                            while (end <= word.length && measureWidth("${currentLine}${word.substring(idx, end)}") <= activeLimit) {
                                end++
                            }
                            val fitEnd = if (end - 1 > idx) end - 1 else (idx + 1)
                            currentLine.append(word, idx, fitEnd)
                            idx = fitEnd
                            if (idx < word.length) {
                                flushCurrentLine()
                            }
                        }
                    }
                }
            }

            if (currentLine.isNotEmpty()) {
                out.add(WrappedNoteLine(currentLine.toString(), currentIndent))
            }
        }
        return if (out.isEmpty()) listOf(WrappedNoteLine(" ", 0f)) else out
    }

    fun computeNoteTotalHeightDots(
        lineCount: Int,
        lineAdvancePx: Float,
        topPadPx: Float,
        bottomPadPx: Float,
        headerIconPx: Float,
        footerIconPx: Float,
        dpi: Int
    ): Int {
        val safeDpi = dpi.coerceIn(72, 600)
        val safeLines = lineCount.coerceAtLeast(1)
        val raw = (topPadPx + headerIconPx + safeLines * lineAdvancePx + footerIconPx + bottomPadPx)
            .roundToInt()
        val minDots = max(safeDpi / 2, 128)
        val maxDots = 32 * 12 * safeDpi
        return raw.coerceIn(minDots, maxDots)
    }

    fun formatScrollLengthLabel(lengthFeet: Float): String {
        val safeFeet = lengthFeet.coerceAtLeast(0f)
        return if (safeFeet < 1.5f) {
            String.format(java.util.Locale.US, "%.1f in", safeFeet * 12f)
        } else {
            String.format(java.util.Locale.US, "%.1f ft", safeFeet)
        }
    }

    fun resolveSharedTextMode(savedDefault: TextPrintMode): TextPrintMode = savedDefault

    fun shouldRememberShareModeSwitch(cameFromShare: Boolean): Boolean = cameFromShare
}

data class TextBannerConfig(
    val text: String = "HAPPY BIRTHDAY!",
    val printMode: TextPrintMode = TextPrintMode.BANNER,
    val noteFontSizePt: Float = 18f,
    val noteAlignment: TextNoteAlignment = TextNoteAlignment.LEFT,
    val noteLineSpacing: Float = 1.32f,
    val noteBorderStyle: BannerBorderStyle = BannerBorderStyle.NONE,
    val font: BannerFont = BannerFont.SANS_BOLD,
    val textStyle: BannerTextStyle = BannerTextStyle.OUTLINE,
    val borderStyle: BannerBorderStyle = BannerBorderStyle.DOUBLE_LINE,
    val letterSpacing: Float = 0.04f,
    val paddingInches: Float = 0.35f,
    val autoLength: Boolean = true,
    val fixedLengthFeet: Float = 4.0f,
    val verticalTiles: Int = 1,
    val tileIndex: Int = 0,
    val leftIcon: BannerIconSlot? = null,
    val rightIcon: BannerIconSlot? = null,
    val mirrorLeftToRight: Boolean = true,
    val overlays: List<IconOverlay> = emptyList()
) {
    val effectiveRightIcon: BannerIconSlot?
        get() = if (mirrorLeftToRight && leftIcon != null) {
            leftIcon.copy(mirrorHorizontal = !leftIcon.mirrorHorizontal)
        } else {
            rightIcon
        }
}

/**
 * Renders large horizontal banner text rotated 90 degrees clockwise across the roll
 * (or upright portrait wrapped notes/lists down the roll in [TextPrintMode.NOTE]).
 */
class TextBannerSource(
    override val widthDots: Int,
    val config: TextBannerConfig,
    override val dpi: Int = M832Protocol.DPI
) : BandSource {

    private val isNoteMode: Boolean = config.printMode == TextPrintMode.NOTE
    private val tiles: Int = if (isNoteMode) 1 else config.verticalTiles.coerceIn(1, MAX_BANNER_STRIPS)
    private val activeTile: Int = if (isNoteMode) 0 else config.tileIndex.coerceIn(0, tiles - 1)
    private val virtualCrossHeightDots: Int = widthDots * tiles

    private val lines: List<String> = config.text
        .replace("\r\n", "\n")
        .split('\n')
        .let { raw -> if (raw.all { it.isBlank() }) listOf(" ") else raw }

    private val paddingPx: Float = config.paddingInches.coerceIn(0.05f, 1.5f) * dpi
    private val borderInsetPx: Float = when (config.borderStyle) {
        BannerBorderStyle.NONE -> 0f
        else -> paddingPx * 0.45f
    }

    private val basePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = config.font.typeface
        letterSpacing = config.letterSpacing + styleTrackingBonus(config.textStyle)
        textAlign = Paint.Align.CENTER
        hinting = Paint.HINTING_OFF
        isSubpixelText = true
        isLinearText = true
    }

    // Banner-mode state
    private val fittedTextSizePx: Float
    private val lineAdvancePx: Float
    private val strokeMetrics: BannerStrokeMetrics

    // Note-mode state
    private val noteMarginPx: Float
    private val noteSidePadPx: Float
    private val noteTopPadPx: Float
    private val noteBottomPadPx: Float
    private val noteFontPx: Float
    private val noteLineAdvancePx: Float
    private val notePaint: Paint
    private val noteWrappedLines: List<WrappedNoteLine>
    private val noteHeaderIconSizePx: Float
    private val noteHeaderGapPx: Float
    private val noteFooterIconSizePx: Float
    private val noteFooterGapPx: Float

    private val iconCache = IconSpriteCache()
    override val totalHeightDots: Int

    init {
        if (isNoteMode) {
            fittedTextSizePx = 0f
            lineAdvancePx = 0f
            strokeMetrics = BannerStrokeMetrics(0f, 0f, 0f)

            noteMarginPx = TextNoteLayoutHelper.computeNoteMarginPx(widthDots, dpi)
            val noteBorderPad = if (config.noteBorderStyle == BannerBorderStyle.NONE) {
                0f
            } else {
                (dpi * 0.14f).coerceAtLeast(16f)
            }
            noteSidePadPx = noteMarginPx + noteBorderPad
            noteTopPadPx = noteMarginPx + noteBorderPad
            noteBottomPadPx = noteMarginPx + noteBorderPad

            val usableNoteWidth = (widthDots - noteSidePadPx * 2f).coerceAtLeast(80f)
            noteFontPx = TextNoteLayoutHelper.noteFontSizePx(config.noteFontSizePt, dpi)
            noteLineAdvancePx = noteFontPx * config.noteLineSpacing.coerceIn(1.05f, 1.8f)
            notePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = config.font.typeface
                textSize = noteFontPx
                style = Paint.Style.FILL
                color = Color.BLACK
                hinting = Paint.HINTING_OFF
                isSubpixelText = true
                isLinearText = true
                textAlign = if (config.noteAlignment == TextNoteAlignment.CENTER) {
                    Paint.Align.CENTER
                } else {
                    Paint.Align.LEFT
                }
            }

            noteWrappedLines = TextNoteLayoutHelper.wrapText(config.text, usableNoteWidth) { chunk ->
                notePaint.measureText(chunk)
            }

            noteHeaderIconSizePx = config.leftIcon?.let { slot ->
                min(usableNoteWidth * 0.45f, dpi * 1.4f) * slot.scaleFraction.coerceIn(0.35f, 1f)
            } ?: 0f
            noteHeaderGapPx = if (noteHeaderIconSizePx > 0f) (noteFontPx * 0.8f).coerceAtLeast(16f) else 0f

            noteFooterIconSizePx = config.effectiveRightIcon?.let { slot ->
                min(usableNoteWidth * 0.45f, dpi * 1.4f) * slot.scaleFraction.coerceIn(0.35f, 1f)
            } ?: 0f
            noteFooterGapPx = if (noteFooterIconSizePx > 0f) (noteFontPx * 0.8f).coerceAtLeast(16f) else 0f

            totalHeightDots = TextNoteLayoutHelper.computeNoteTotalHeightDots(
                lineCount = noteWrappedLines.size,
                lineAdvancePx = noteLineAdvancePx,
                topPadPx = noteTopPadPx,
                bottomPadPx = noteBottomPadPx,
                headerIconPx = noteHeaderIconSizePx + noteHeaderGapPx,
                footerIconPx = noteFooterIconSizePx + noteFooterGapPx,
                dpi = dpi
            )
        } else {
            noteMarginPx = 0f
            noteSidePadPx = 0f
            noteTopPadPx = 0f
            noteBottomPadPx = 0f
            noteFontPx = 0f
            noteLineAdvancePx = 0f
            notePaint = basePaint
            noteWrappedLines = emptyList()
            noteHeaderIconSizePx = 0f
            noteHeaderGapPx = 0f
            noteFooterIconSizePx = 0f
            noteFooterGapPx = 0f

            val usableCrossHeight = (virtualCrossHeightDots - paddingPx * 2f - borderInsetPx * 1.2f).coerceAtLeast(120f)
            val lineCount = lines.size.coerceAtLeast(1)
            val lineSpacingFactor = 1.12f

            var trialSize = (usableCrossHeight / (lineCount * lineSpacingFactor)).coerceAtLeast(24f)
            basePaint.textSize = trialSize
            val fm = basePaint.fontMetrics
            val singleGlyphHeight = (fm.descent - fm.ascent).coerceAtLeast(1f)
            val totalGlyphSpan = singleGlyphHeight + (lineCount - 1) * trialSize * lineSpacingFactor
            trialSize *= (usableCrossHeight / totalGlyphSpan) * 0.94f

            val prelimLen = if (!config.autoLength) {
                (config.fixedLengthFeet.coerceIn(0.5f, 32f) * 12f * dpi)
            } else {
                (virtualCrossHeightDots * 4f)
            }
            val prelimBookends = IconLayoutMath.computeTextBannerBookendLayout(
                bannerLenPx = prelimLen,
                bannerCrossPx = virtualCrossHeightDots.toFloat(),
                paddingPx = paddingPx,
                borderInsetPx = borderInsetPx,
                leftSlot = config.leftIcon,
                effectiveRightSlot = config.effectiveRightIcon
            )
            val totalReservedBookendW = prelimBookends.reservedLeftPx + prelimBookends.reservedRightPx

            if (!config.autoLength) {
                val targetLen = (config.fixedLengthFeet.coerceIn(0.5f, 32f) * 12f * dpi)
                val prelimBleed = computeBannerStrokeMetrics(config.textStyle, trialSize, tiles).horizontalBleedPx
                val usableLen = (targetLen - paddingPx * 2f - borderInsetPx * 1.2f - prelimBleed * 2f - totalReservedBookendW)
                    .coerceAtLeast(100f)
                basePaint.textSize = trialSize
                val maxLineW = lines.maxOf { basePaint.measureText(it.ifEmpty { " " }) }.coerceAtLeast(1f)
                if (maxLineW > usableLen) {
                    trialSize *= (usableLen / maxLineW)
                }
                fittedTextSizePx = trialSize.coerceAtLeast(18f)
                basePaint.textSize = fittedTextSizePx
                lineAdvancePx = fittedTextSizePx * lineSpacingFactor
                strokeMetrics = computeBannerStrokeMetrics(config.textStyle, fittedTextSizePx, tiles)
                totalHeightDots = targetLen.roundToInt().coerceAtLeast(dpi)
            } else {
                // A long message on several strips can pass the 32 ft limit: shrink it to fit instead of cutting off its ends.
                val maxLen = 32 * 12 * dpi
                val prelimBleed = computeBannerStrokeMetrics(config.textStyle, trialSize, tiles).horizontalBleedPx
                val usableLen = (maxLen - paddingPx * 2f - borderInsetPx * 1.2f - prelimBleed * 2f - totalReservedBookendW)
                    .coerceAtLeast(100f)
                basePaint.textSize = trialSize
                val naturalW = lines.maxOf { basePaint.measureText(it.ifEmpty { " " }) }.coerceAtLeast(1f)
                if (naturalW > usableLen) {
                    trialSize *= (usableLen / naturalW)
                }
                fittedTextSizePx = trialSize.coerceAtLeast(18f)
                basePaint.textSize = fittedTextSizePx
                lineAdvancePx = fittedTextSizePx * lineSpacingFactor
                strokeMetrics = computeBannerStrokeMetrics(config.textStyle, fittedTextSizePx, tiles)
                val maxLineW = lines.maxOf { basePaint.measureText(it.ifEmpty { " " }) }.coerceAtLeast(100f)
                val autoLen = (maxLineW + strokeMetrics.horizontalBleedPx * 2f + paddingPx * 2f + borderInsetPx * 1.2f + totalReservedBookendW)
                    .roundToInt()
                    .coerceIn(dpi, maxLen)
                totalHeightDots = autoLen
            }
        }
    }

    override fun close() {
        iconCache.close()
    }

    override fun renderBand(startY: Int, bandHeight: Int, bitmap: Bitmap) {
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)
        if (isNoteMode) {
            canvas.save()
            canvas.translate(0f, -startY.toFloat())
            drawVerticalNote(canvas, startY, bandHeight)
            canvas.restore()
            return
        }

        canvas.save()
        canvas.translate(0f, -startY.toFloat())
        canvas.translate(widthDots.toFloat(), 0f)
        canvas.rotate(90f)
        // Shift horizontally across the virtual multi-strip canvas for the active tile
        canvas.translate(0f, -(activeTile * widthDots).toFloat())
        drawHorizontalBanner(canvas, totalHeightDots.toFloat(), virtualCrossHeightDots.toFloat())
        canvas.restore()

        if (tiles > 1) {
            drawTileJoinMarks(canvas, startY, bandHeight)
        }
    }

    override fun renderPreview(maxLongEdgePx: Int): Bitmap {
        if (isNoteMode) {
            val maxPreviewW = min(560, maxLongEdgePx.coerceIn(240, 1200))
            val maxPreviewH = 2000
            val widthScale = maxPreviewW.toFloat() / widthDots.toFloat()
            val scaledH = (totalHeightDots * widthScale).roundToInt()
            val scale = if (scaledH > maxPreviewH) {
                maxPreviewH.toFloat() / totalHeightDots.toFloat()
            } else {
                widthScale
            }
            val previewW = (widthDots * scale).roundToInt().coerceAtLeast(120)
            val previewH = (totalHeightDots * scale).roundToInt().coerceAtLeast(120)
            val bmp = Bitmap.createBitmap(previewW, previewH, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            canvas.drawColor(Color.WHITE)
            canvas.save()
            canvas.scale(scale, scale)
            drawVerticalNote(canvas, bandStartY = 0, bandHeight = totalHeightDots)
            canvas.restore()
            return bmp
        }

        val aspect = virtualCrossHeightDots.toFloat() / totalHeightDots.toFloat()
        val previewW: Int
        val previewH: Int
        if (totalHeightDots >= virtualCrossHeightDots) {
            previewW = maxLongEdgePx.coerceIn(200, 2400)
            previewH = (previewW * aspect).roundToInt().coerceAtLeast(80)
        } else {
            previewH = maxLongEdgePx.coerceIn(120, 1000)
            previewW = (previewH / aspect).roundToInt().coerceAtLeast(120)
        }
        val bmp = Bitmap.createBitmap(previewW, previewH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.WHITE)
        val scale = previewW.toFloat() / totalHeightDots.toFloat()
        canvas.save()
        canvas.scale(scale, scale)
        drawHorizontalBanner(canvas, totalHeightDots.toFloat(), virtualCrossHeightDots.toFloat())
        canvas.restore()

        if (tiles > 1) {
            val seamPaint = Paint().apply {
                color = Color.argb(140, 20, 61, 89)
                strokeWidth = 2f
                pathEffect = DashPathEffect(floatArrayOf(12f, 8f), 0f)
            }
            for (t in 1 until tiles) {
                val y = previewH * (t.toFloat() / tiles)
                canvas.drawLine(0f, y, previewW.toFloat(), y, seamPaint)
            }
        }
        return bmp
    }

    private fun drawVerticalNote(canvas: Canvas, bandStartY: Int, bandHeight: Int) {
        drawBorderForStyle(
            canvas = canvas,
            widthPx = widthDots.toFloat(),
            heightPx = totalHeightDots.toFloat(),
            style = config.noteBorderStyle,
            margin = (noteMarginPx * 0.55f).coerceAtLeast(12f),
            baseStrokePx = (dpi / 75f).coerceAtLeast(2.5f)
        )

        val headerSlot = config.leftIcon
        if (headerSlot != null && noteHeaderIconSizePx > 0f) {
            val left = (widthDots - noteHeaderIconSizePx) / 2f
            val top = noteTopPadPx
            val rect = IconRect(left, top, left + noteHeaderIconSizePx, top + noteHeaderIconSizePx)
            if (IconLayoutMath.rectIntersectsBand(rect.top, rect.bottom, bandStartY, bandHeight)) {
                iconCache.getOrRender(
                    ref = headerSlot.icon,
                    requestedSizePx = noteHeaderIconSizePx.roundToInt(),
                    style = headerSlot.thermalStyle
                )?.let { sprite ->
                    IconSpriteCache.drawSpriteInRect(
                        canvas = canvas,
                        sprite = sprite,
                        dst = rect,
                        mirrorX = headerSlot.mirrorHorizontal
                    )
                }
            }
        }

        val fm = notePaint.fontMetrics
        val textTopY = noteTopPadPx + noteHeaderIconSizePx + noteHeaderGapPx
        val firstBaselineY = textTopY - fm.ascent
        val startIdx = (((bandStartY - firstBaselineY - fm.descent) / noteLineAdvancePx).toInt() - 1)
            .coerceAtLeast(0)
        val endIdx = (((bandStartY + bandHeight - firstBaselineY - fm.ascent) / noteLineAdvancePx).toInt() + 1)
            .coerceAtMost(noteWrappedLines.lastIndex)

        if (startIdx <= endIdx) {
            for (idx in startIdx..endIdx) {
                val line = noteWrappedLines[idx]
                if (line.text.isBlank()) continue
                val baselineY = firstBaselineY + idx * noteLineAdvancePx
                val x = if (config.noteAlignment == TextNoteAlignment.CENTER) {
                    widthDots / 2f
                } else {
                    noteSidePadPx + line.indentPx
                }
                canvas.drawText(line.text, x, baselineY, notePaint)
            }
        }

        val footerSlot = config.effectiveRightIcon
        if (footerSlot != null && noteFooterIconSizePx > 0f) {
            val bottom = totalHeightDots - noteBottomPadPx
            val top = bottom - noteFooterIconSizePx
            val left = (widthDots - noteFooterIconSizePx) / 2f
            val rect = IconRect(left, top, left + noteFooterIconSizePx, bottom)
            if (IconLayoutMath.rectIntersectsBand(rect.top, rect.bottom, bandStartY, bandHeight)) {
                iconCache.getOrRender(
                    ref = footerSlot.icon,
                    requestedSizePx = noteFooterIconSizePx.roundToInt(),
                    style = footerSlot.thermalStyle
                )?.let { sprite ->
                    IconSpriteCache.drawSpriteInRect(
                        canvas = canvas,
                        sprite = sprite,
                        dst = rect,
                        mirrorX = footerSlot.mirrorHorizontal
                    )
                }
            }
        }

        drawIconOverlaysInBand(
            canvas = canvas,
            canvasW = widthDots.toFloat(),
            canvasH = totalHeightDots.toFloat(),
            bandStartY = bandStartY,
            bandHeight = bandHeight,
            overlays = config.overlays,
            iconCache = iconCache
        )
    }

    private fun drawTileJoinMarks(canvas: Canvas, startY: Int, bandHeight: Int) {
        val paint = Paint().apply {
            color = Color.BLACK
            strokeWidth = 3f
        }
        // Subtle dashed edge alignment tick every 6 inches along joined seam(s)
        val tickStep = (6 * dpi).coerceAtLeast(120)
        var y = ((startY / tickStep) * tickStep)
        while (y < startY + bandHeight) {
            val localY = (y - startY).toFloat()
            if (localY in 0f..bandHeight.toFloat()) {
                if (activeTile > 0) {
                    canvas.drawLine((widthDots - 20).toFloat(), localY, widthDots.toFloat(), localY, paint)
                }
                if (activeTile < tiles - 1) {
                    canvas.drawLine(0f, localY, 20f, localY, paint)
                }
            }
            y += tickStep
        }
    }

    private fun drawHorizontalBanner(canvas: Canvas, bannerLen: Float, bannerCross: Float) {
        drawBorder(canvas, bannerLen, bannerCross)

        val bookendLayout = IconLayoutMath.computeTextBannerBookendLayout(
            bannerLenPx = bannerLen,
            bannerCrossPx = bannerCross,
            paddingPx = paddingPx,
            borderInsetPx = borderInsetPx,
            leftSlot = config.leftIcon,
            effectiveRightSlot = config.effectiveRightIcon
        )

        val paint = Paint(basePaint).apply {
            textSize = fittedTextSizePx
        }
        val fm = paint.fontMetrics
        val blockHeight = (fm.descent - fm.ascent) + (lines.size - 1) * lineAdvancePx
        val firstBaseline = ((bannerCross - blockHeight) / 2f) - fm.ascent
        val centerX = bookendLayout.textCenterX

        val passes = buildBannerTextPasses(config.textStyle, fittedTextSizePx, tiles)
        for (pass in passes) {
            applyBannerTextPass(paint, pass)
            for ((idx, line) in lines.withIndex()) {
                if (line.isBlank()) continue
                val y = firstBaseline + idx * lineAdvancePx
                canvas.drawText(line, centerX, y, paint)
            }
        }

        val leftSlot = config.leftIcon
        val leftRect = bookendLayout.leftSlotRect
        if (leftSlot != null && leftRect != null) {
            val sprite = iconCache.getOrRender(
                ref = leftSlot.icon,
                requestedSizePx = max(leftRect.width, leftRect.height).roundToInt(),
                style = leftSlot.thermalStyle
            )
            if (sprite != null) {
                IconSpriteCache.drawSpriteInRect(
                    canvas = canvas,
                    sprite = sprite,
                    dst = leftRect,
                    mirrorX = leftSlot.mirrorHorizontal
                )
            }
        }

        val rightSlot = config.effectiveRightIcon
        val rightRect = bookendLayout.rightSlotRect
        if (rightSlot != null && rightRect != null) {
            val sprite = iconCache.getOrRender(
                ref = rightSlot.icon,
                requestedSizePx = max(rightRect.width, rightRect.height).roundToInt(),
                style = rightSlot.thermalStyle
            )
            if (sprite != null) {
                IconSpriteCache.drawSpriteInRect(
                    canvas = canvas,
                    sprite = sprite,
                    dst = rightRect,
                    mirrorX = rightSlot.mirrorHorizontal
                )
            }
        }

        drawIconOverlaysOnCanvas(
            canvas = canvas,
            canvasW = bannerLen,
            canvasH = bannerCross,
            overlays = config.overlays,
            iconCache = iconCache
        )
    }

    private fun drawBorder(canvas: Canvas, bannerLen: Float, bannerCross: Float) {
        drawBorderForStyle(
            canvas = canvas,
            widthPx = bannerLen,
            heightPx = bannerCross,
            style = config.borderStyle,
            margin = (paddingPx * 0.35f).coerceAtLeast(24f),
            baseStrokePx = 10f
        )
    }

    private fun drawBorderForStyle(
        canvas: Canvas,
        widthPx: Float,
        heightPx: Float,
        style: BannerBorderStyle,
        margin: Float,
        baseStrokePx: Float
    ) {
        if (style == BannerBorderStyle.NONE) return
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.style = Paint.Style.STROKE
            color = Color.BLACK
            strokeWidth = baseStrokePx
        }
        when (style) {
            BannerBorderStyle.NONE -> Unit
            BannerBorderStyle.SINGLE_LINE -> {
                canvas.drawRect(margin, margin, widthPx - margin, heightPx - margin, borderPaint)
            }
            BannerBorderStyle.DOUBLE_LINE -> {
                canvas.drawRect(margin, margin, widthPx - margin, heightPx - margin, borderPaint)
                borderPaint.strokeWidth = (baseStrokePx * 0.5f).coerceAtLeast(1.5f)
                val inner = margin + (baseStrokePx * 2.2f).coerceAtLeast(10f)
                canvas.drawRect(inner, inner, widthPx - inner, heightPx - inner, borderPaint)
            }
            BannerBorderStyle.DASHED -> {
                borderPaint.strokeWidth = (baseStrokePx * 1.2f).coerceAtLeast(2.5f)
                borderPaint.pathEffect = DashPathEffect(
                    floatArrayOf((baseStrokePx * 4.2f).coerceAtLeast(14f), (baseStrokePx * 2.4f).coerceAtLeast(8f)),
                    0f
                )
                canvas.drawRect(margin, margin, widthPx - margin, heightPx - margin, borderPaint)
            }
        }
    }
}

/**
 * Renders any image URI onto the thermal roll, optionally auto-rotating landscape images 90 degrees
 * and optionally splitting across [verticalTiles] strips (1..4) for Poster / Mega-Banners.
 */
class ImageBannerSource(
    override val widthDots: Int,
    private val sourceBitmap: Bitmap,
    val autoRotateLandscape: Boolean,
    targetLengthFeet: Float? = null,
    verticalTiles: Int = 1,
    tileIndex: Int = 0,
    override val dpi: Int = M832Protocol.DPI,
    scalePercent: Int = 100,
    private val overlays: List<IconOverlay> = emptyList()
) : BandSource {

    private val tiles: Int = verticalTiles.coerceIn(1, MAX_BANNER_STRIPS)
    private val activeTile: Int = tileIndex.coerceIn(0, tiles - 1)
    private val virtualCrossWidth: Int = widthDots * tiles
    private val rotate90: Boolean = autoRotateLandscape && sourceBitmap.width > sourceBitmap.height
    private val contentScale: Float = scalePercent.coerceIn(25, 200) / 100f

    private val logicalW: Int = if (rotate90) sourceBitmap.height else sourceBitmap.width
    private val logicalH: Int = if (rotate90) sourceBitmap.width else sourceBitmap.height
    private val hasExplicitLength: Boolean = targetLengthFeet != null

    override val totalHeightDots: Int = if (targetLengthFeet != null) {
        (targetLengthFeet.coerceIn(0.25f, 32f) * 12f * dpi).roundToInt().coerceAtLeast(64)
    } else {
        val naturalH = ((logicalH.toDouble() / logicalW.toDouble()) * virtualCrossWidth.toDouble())
        val scaledH = if (contentScale < 1f) naturalH * contentScale.toDouble() else naturalH
        scaledH.roundToInt().coerceIn(64, 32 * 12 * dpi)
    }

    private val drawPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val iconCache = IconSpriteCache()

    override fun renderBand(startY: Int, bandHeight: Int, bitmap: Bitmap) {
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)
        canvas.save()
        canvas.translate(-(activeTile * widthDots).toFloat(), -startY.toFloat())
        val matrix = Matrix()
        if (rotate90) {
            val scaleX = virtualCrossWidth.toFloat() / sourceBitmap.height.toFloat()
            val scaleY = totalHeightDots.toFloat() / sourceBitmap.width.toFloat()
            matrix.postRotate(90f)
            matrix.postTranslate(sourceBitmap.height.toFloat(), 0f)
            matrix.postScale(scaleX, scaleY)
        } else {
            val scaleX = virtualCrossWidth.toFloat() / sourceBitmap.width.toFloat()
            val scaleY = totalHeightDots.toFloat() / sourceBitmap.height.toFloat()
            matrix.postScale(scaleX, scaleY)
        }
        val sy = if (!hasExplicitLength && contentScale < 1f) 1f else contentScale
        if (contentScale != 1f || sy != 1f) {
            matrix.postScale(contentScale, sy, virtualCrossWidth / 2f, totalHeightDots / 2f)
        }
        canvas.drawBitmap(sourceBitmap, matrix, drawPaint)
        if (overlays.isNotEmpty()) {
            if (rotate90) {
                canvas.save()
                canvas.translate(virtualCrossWidth.toFloat(), 0f)
                canvas.rotate(90f)
                drawIconOverlaysOnCanvas(
                    canvas = canvas,
                    canvasW = totalHeightDots.toFloat(),
                    canvasH = virtualCrossWidth.toFloat(),
                    overlays = overlays,
                    iconCache = iconCache
                )
                canvas.restore()
            } else {
                drawIconOverlaysInBand(
                    canvas = canvas,
                    canvasW = virtualCrossWidth.toFloat(),
                    canvasH = totalHeightDots.toFloat(),
                    bandStartY = startY,
                    bandHeight = bandHeight,
                    overlays = overlays,
                    iconCache = iconCache
                )
            }
        }
        canvas.restore()
    }

    override fun renderPreview(maxLongEdgePx: Int): Bitmap {
        val showHorizontal = rotate90
        val outW: Int
        val outH: Int
        if (showHorizontal) {
            val aspect = virtualCrossWidth.toFloat() / totalHeightDots.toFloat()
            outW = maxLongEdgePx.coerceIn(200, 1800)
            outH = (outW * aspect).roundToInt().coerceAtLeast(80)
            val bmp = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            canvas.drawColor(Color.WHITE)
            val scaleX = outW.toFloat() / sourceBitmap.width.toFloat()
            val scaleY = outH.toFloat() / sourceBitmap.height.toFloat()
            val m = Matrix().apply { setScale(scaleX, scaleY) }
            val sx = if (!hasExplicitLength && contentScale < 1f) 1f else contentScale
            if (sx != 1f || contentScale != 1f) {
                m.postScale(sx, contentScale, outW / 2f, outH / 2f)
            }
            canvas.drawBitmap(sourceBitmap, m, drawPaint)
            drawIconOverlaysOnCanvas(canvas, outW.toFloat(), outH.toFloat(), overlays, iconCache)
            drawPosterSeamGuides(canvas, outW, outH, tiles, horizontalSeams = true)
            return bmp
        } else {
            val aspect = totalHeightDots.toFloat() / virtualCrossWidth.toFloat()
            outW = (maxLongEdgePx / max(1f, aspect)).roundToInt().coerceIn(200, 1200)
            outH = (outW * aspect).roundToInt().coerceIn(80, maxLongEdgePx)
            val bmp = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            canvas.drawColor(Color.WHITE)
            val scaleX = outW.toFloat() / sourceBitmap.width.toFloat()
            val scaleY = outH.toFloat() / sourceBitmap.height.toFloat()
            val m = Matrix().apply { setScale(scaleX, scaleY) }
            val sy = if (!hasExplicitLength && contentScale < 1f) 1f else contentScale
            if (contentScale != 1f || sy != 1f) {
                m.postScale(contentScale, sy, outW / 2f, outH / 2f)
            }
            canvas.drawBitmap(sourceBitmap, m, drawPaint)
            drawIconOverlaysOnCanvas(canvas, outW.toFloat(), outH.toFloat(), overlays, iconCache)
            drawPosterSeamGuides(canvas, outW, outH, tiles, horizontalSeams = false)
            return bmp
        }
    }

    override fun close() {
        iconCache.close()
        if (!sourceBitmap.isRecycled) {
            sourceBitmap.recycle()
        }
    }

    companion object {
        suspend fun fromUri(
            resolver: ContentResolver,
            uri: Uri,
            widthDots: Int,
            autoRotateLandscape: Boolean,
            targetLengthFeet: Float? = null,
            verticalTiles: Int = 1,
            tileIndex: Int = 0,
            maxSourceDimension: Int = 4096,
            dpi: Int = M832Protocol.DPI,
            scalePercent: Int = 100,
            cropPreset: CropPreset = CropPreset.FULL_PAGE,
            manualCrop: ManualCropRect = ManualCropRect(),
            overlays: List<IconOverlay> = emptyList()
        ): ImageBannerSource = withContext(Dispatchers.IO) {
            val decoded = ImageUriDecoder.decodeRawAndOrientation(resolver, uri, maxSourceDimension)
            val orientation = decoded.orientation
            val raw = decoded.bitmap

            val oriented = applyExifOrientation(raw, orientation)
            val crop = resolveStaticCrop(
                preset = cropPreset,
                manualLeft = manualCrop.left,
                manualTop = manualCrop.top,
                manualRight = manualCrop.right,
                manualBottom = manualCrop.bottom
            ) ?: findInkBounds(oriented.width, oriented.height) { y, row ->
                oriented.getPixels(row, 0, oriented.width, 0, y, oriented.width, 1)
            } ?: NormalizedCrop(0f, 0f, 1f, 1f)
            val croppedBitmap = if (!crop.isFull) {
                val rect = computeCroppedPixelRect(oriented.width, oriented.height, crop)
                Bitmap.createBitmap(oriented, rect.x, rect.y, rect.width, rect.height).also {
                    if (it !== oriented) oriented.recycle()
                }
            } else {
                oriented
            }
            ImageBannerSource(
                widthDots = widthDots,
                sourceBitmap = croppedBitmap,
                autoRotateLandscape = autoRotateLandscape,
                targetLengthFeet = targetLengthFeet,
                verticalTiles = verticalTiles,
                tileIndex = tileIndex,
                dpi = dpi,
                scalePercent = scalePercent,
                overlays = overlays
            )
        }

        private fun applyExifOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
            val matrix = Matrix()
            when (orientation) {
                ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
                ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
                ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
                ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
                ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
                else -> return bitmap
            }
            val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
            if (rotated !== bitmap) bitmap.recycle()
            return rotated
        }
    }
}

internal fun buildPdfBannerLogicalMatrix(
    cropLeftPx: Float,
    cropTopPx: Float,
    scaleX: Float,
    scaleY: Float,
    originX: Float,
    originY: Float,
    contentScale: Float,
    drawYScaleFactor: Float,
    scaleCenterX: Float,
    scaleCenterY: Float
): Matrix = Matrix().apply {
    postTranslate(-cropLeftPx, -cropTopPx)
    postScale(scaleX, scaleY)
    postTranslate(originX, originY)
    if (contentScale != 1f || drawYScaleFactor != 1f) {
        postScale(contentScale, drawYScaleFactor, scaleCenterX, scaleCenterY)
    }
}

internal fun clipPdfBannerRegion(
    bounds: Rect,
    logicalToDest: Matrix,
    cropLeftPx: Float,
    cropTopPx: Float,
    cropWidthPx: Float,
    cropHeightPx: Float
): Rect? = clipToCrop(
    bounds,
    logicalToDest,
    RectF(cropLeftPx, cropTopPx, cropLeftPx + cropWidthPx, cropTopPx + cropHeightPx)
)

/** Size of the picture Auto trim looks at to find a PDF page's edges. */
private const val INK_SCAN_LONG_EDGE_PX = 1600
private const val INK_SCAN_MIN_EDGE_PX = 400

/**
 * Streaming PDF renderer that prints multi-page PDFs across the continuous roll
 * or tiled edge-to-edge across [verticalTiles] poster strips (1..4), with optional cropping.
 */
class PdfBannerSource(
    override val widthDots: Int,
    private val pfd: ParcelFileDescriptor,
    val seamlessStitch: Boolean,
    val autoRotateLandscapePages: Boolean = false,
    override val dpi: Int = M832Protocol.DPI,
    targetLengthFeet: Float? = null,
    scalePercent: Int = 100,
    verticalTiles: Int = 1,
    tileIndex: Int = 0,
    val cropPreset: CropPreset = CropPreset.FULL_PAGE,
    manualCrop: ManualCropRect = ManualCropRect(),
    private val overlays: List<IconOverlay> = emptyList()
) : BandSource {

    private data class PageLayout(
        val pageIndex: Int,
        val rotate90: Boolean,
        val cropLeftPx: Float,
        val cropTopPx: Float,
        val cropWidthPx: Float,
        val cropHeightPx: Float,
        val fullScaledHeightPx: Int,
        val srcCropTopPx: Int,
        val destTopY: Int,
        val destHeightPx: Int
    )

    private val lock = Any()
    private val renderer = PdfRenderer(pfd)
    private val iconCache = IconSpriteCache()
    private val tiles: Int = verticalTiles.coerceIn(1, MAX_BANNER_STRIPS)
    private val activeTile: Int = tileIndex.coerceIn(0, tiles - 1)
    private val virtualCrossWidth: Int = widthDots * tiles
    private val contentScale: Float = scalePercent.coerceIn(25, 200) / 100f
    private val hasExplicitLength: Boolean = targetLengthFeet != null
    private val layouts: List<PageLayout>
    override val totalHeightDots: Int
    val pageCount: Int get() = renderer.pageCount

    init {
        val rawLayouts = mutableListOf<PageLayout>()
        var cursorY = 0
        val count = renderer.pageCount
        val staticCrop = resolveStaticCrop(
            preset = cropPreset,
            manualLeft = manualCrop.left,
            manualTop = manualCrop.top,
            manualRight = manualCrop.right,
            manualBottom = manualCrop.bottom
        )
        val trimmedCrops = if (staticCrop == null) {
            alignTrimmedPages(
                (0 until count).map { i ->
                    renderer.openPage(i).use { page ->
                        detectInkBounds(page, autoRotateLandscapePages && page.width > page.height)
                    }
                }
            )
        } else {
            emptyList()
        }
        for (i in 0 until count) {
            renderer.openPage(i).use { page ->
                val rotate = autoRotateLandscapePages && page.width > page.height
                val logicalW = if (rotate) page.height else page.width
                val logicalH = if (rotate) page.width else page.height
                val cropNorm = staticCrop ?: trimmedCrops[i]

                val cropLeftPx = cropNorm.left * logicalW
                val cropTopPx = cropNorm.top * logicalH
                val cropWidthPx = ((cropNorm.right - cropNorm.left) * logicalW).coerceAtLeast(1f)
                val cropHeightPx = ((cropNorm.bottom - cropNorm.top) * logicalH).coerceAtLeast(1f)

                val fullScaledH = ((cropHeightPx.toDouble() / cropWidthPx.toDouble()) * virtualCrossWidth.toDouble())
                    .roundToInt()
                    .coerceAtLeast(1)

                var cropTop = 0
                var destH = fullScaledH

                if (seamlessStitch && count > 1 && cropPreset == CropPreset.FULL_PAGE) {
                    val trimBounds = detectContentBounds2D(page, rotate)
                    if (trimBounds.bottom > trimBounds.top) {
                        val pad = (0.12f * dpi).roundToInt()
                        val rawTop = (trimBounds.top * fullScaledH).roundToInt()
                        val rawBottom = (trimBounds.bottom * fullScaledH).roundToInt()
                        cropTop = (rawTop - pad).coerceAtLeast(0)
                        val cropBottom = (rawBottom + pad).coerceAtMost(fullScaledH)
                        destH = (cropBottom - cropTop).coerceAtLeast(32)
                    }
                }

                rawLayouts.add(
                    PageLayout(
                        pageIndex = i,
                        rotate90 = rotate,
                        cropLeftPx = cropLeftPx,
                        cropTopPx = cropTopPx,
                        cropWidthPx = cropWidthPx,
                        cropHeightPx = cropHeightPx,
                        fullScaledHeightPx = fullScaledH,
                        srcCropTopPx = cropTop,
                        destTopY = cursorY,
                        destHeightPx = destH
                    )
                )
                cursorY += destH
            }
        }
        val naturalTotalH = cursorY.coerceAtLeast(64)
        val desiredTotalH = when {
            targetLengthFeet != null ->
                (targetLengthFeet.coerceIn(0.25f, 32f) * 12f * dpi).roundToInt().coerceAtLeast(64)
            contentScale < 1f ->
                (naturalTotalH * contentScale).roundToInt().coerceAtLeast(64)
            else -> naturalTotalH
        }
        if (desiredTotalH != naturalTotalH) {
            val ratio = desiredTotalH.toDouble() / naturalTotalH.toDouble()
            var scaledCursor = 0
            layouts = rawLayouts.mapIndexed { idx, l ->
                val newH = if (idx == rawLayouts.lastIndex) {
                    (desiredTotalH - scaledCursor).coerceAtLeast(16)
                } else {
                    (l.destHeightPx * ratio).roundToInt().coerceAtLeast(16)
                }
                val newFullH = (l.fullScaledHeightPx * ratio).roundToInt().coerceAtLeast(16)
                val newCropTop = (l.srcCropTopPx * ratio).roundToInt().coerceAtLeast(0)
                val top = scaledCursor
                scaledCursor += newH
                l.copy(
                    fullScaledHeightPx = newFullH,
                    srcCropTopPx = newCropTop,
                    destTopY = top,
                    destHeightPx = newH
                )
            }
            totalHeightDots = desiredTotalH
        } else {
            layouts = rawLayouts
            totalHeightDots = naturalTotalH
        }
    }

    override fun renderBand(startY: Int, bandHeight: Int, bitmap: Bitmap) {
        synchronized(lock) {
            val canvas = Canvas(bitmap)
            canvas.drawColor(Color.WHITE)

            val bandEnd = startY + bandHeight
            val drawYScaleFactor = if (!hasExplicitLength && contentScale < 1f) 1f else contentScale
            val pageOriginX = -(activeTile * widthDots).toFloat()
            for (layout in layouts) {
                val pageEnd = layout.destTopY + layout.destHeightPx
                if (pageEnd <= startY || layout.destTopY >= bandEnd) continue

                renderer.openPage(layout.pageIndex).use { page ->
                    val baseScaleX = virtualCrossWidth.toFloat() / layout.cropWidthPx
                    val baseScaleY = layout.fullScaledHeightPx.toFloat() / layout.cropHeightPx
                    val pageOriginY = (layout.destTopY - startY - layout.srcCropTopPx).toFloat()

                    val logicalMatrix = buildPdfBannerLogicalMatrix(
                        cropLeftPx = layout.cropLeftPx,
                        cropTopPx = layout.cropTopPx,
                        scaleX = baseScaleX,
                        scaleY = baseScaleY,
                        originX = pageOriginX,
                        originY = pageOriginY,
                        contentScale = contentScale,
                        drawYScaleFactor = drawYScaleFactor,
                        scaleCenterX = (virtualCrossWidth / 2f) - (activeTile * widthDots),
                        scaleCenterY = (layout.destTopY - startY) + layout.destHeightPx / 2f
                    )
                    val renderMatrix = Matrix().apply {
                        if (layout.rotate90) {
                            postRotate(90f)
                            postTranslate(page.height.toFloat(), 0f)
                        }
                        postConcat(logicalMatrix)
                    }

                    val clipTop = max(0, layout.destTopY - startY)
                    val clipBottom = min(bandHeight, pageEnd - startY)
                    if (clipBottom > clipTop) {
                        clipPdfBannerRegion(
                            bounds = Rect(0, clipTop, widthDots, clipBottom),
                            logicalToDest = logicalMatrix,
                            cropLeftPx = layout.cropLeftPx,
                            cropTopPx = layout.cropTopPx,
                            cropWidthPx = layout.cropWidthPx,
                            cropHeightPx = layout.cropHeightPx
                        )?.let { clip ->
                            page.render(bitmap, clip, renderMatrix, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                        }
                    }
                }
            }
            if (overlays.isNotEmpty()) {
                canvas.save()
                canvas.translate(pageOriginX, -startY.toFloat())
                drawIconOverlaysInBand(
                    canvas = canvas,
                    canvasW = virtualCrossWidth.toFloat(),
                    canvasH = totalHeightDots.toFloat(),
                    bandStartY = startY,
                    bandHeight = bandHeight,
                    overlays = overlays,
                    iconCache = iconCache
                )
                canvas.restore()
            }
        }
    }

    override fun renderPreview(maxLongEdgePx: Int): Bitmap {
        val previewW = min(virtualCrossWidth, 720)
        val scale = previewW.toFloat() / virtualCrossWidth.toFloat()
        val previewH = (totalHeightDots * scale).roundToInt().coerceIn(80, maxLongEdgePx)
        val bmp = Bitmap.createBitmap(previewW, previewH, Bitmap.Config.ARGB_8888)
        synchronized(lock) {
            val canvas = Canvas(bmp)
            canvas.drawColor(Color.WHITE)
            val actualScaleY = previewH.toFloat() / totalHeightDots.toFloat()
            val drawYScaleFactor = if (!hasExplicitLength && contentScale < 1f) 1f else contentScale

            for (layout in layouts) {
                renderer.openPage(layout.pageIndex).use { page ->
                    val pScaleX = previewW.toFloat() / layout.cropWidthPx
                    val pScaleY = (layout.fullScaledHeightPx * actualScaleY) / layout.cropHeightPx
                    val originY = (layout.destTopY - layout.srcCropTopPx) * actualScaleY

                    val logicalMatrix = buildPdfBannerLogicalMatrix(
                        cropLeftPx = layout.cropLeftPx,
                        cropTopPx = layout.cropTopPx,
                        scaleX = pScaleX,
                        scaleY = pScaleY,
                        originX = 0f,
                        originY = originY,
                        contentScale = contentScale,
                        drawYScaleFactor = drawYScaleFactor,
                        scaleCenterX = previewW / 2f,
                        scaleCenterY = (layout.destTopY + layout.destHeightPx / 2f) * actualScaleY
                    )
                    val renderMatrix = Matrix().apply {
                        if (layout.rotate90) {
                            postRotate(90f)
                            postTranslate(page.height.toFloat(), 0f)
                        }
                        postConcat(logicalMatrix)
                    }

                    val clipTop = (layout.destTopY * actualScaleY).roundToInt().coerceIn(0, previewH)
                    val clipBottom = ((layout.destTopY + layout.destHeightPx) * actualScaleY)
                        .roundToInt().coerceIn(0, previewH)
                    if (clipBottom > clipTop) {
                        clipPdfBannerRegion(
                            bounds = Rect(0, clipTop, previewW, clipBottom),
                            logicalToDest = logicalMatrix,
                            cropLeftPx = layout.cropLeftPx,
                            cropTopPx = layout.cropTopPx,
                            cropWidthPx = layout.cropWidthPx,
                            cropHeightPx = layout.cropHeightPx
                        )?.let { clip ->
                            page.render(
                                bmp,
                                clip,
                                renderMatrix,
                                PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY
                            )
                        }
                    }
                }
            }
            drawIconOverlaysOnCanvas(canvas, previewW.toFloat(), previewH.toFloat(), overlays, iconCache)
            drawPosterSeamGuides(canvas, previewW, previewH, tiles, horizontalSeams = false)
        }
        return bmp
    }

    override fun close() {
        synchronized(lock) {
            iconCache.close()
            runCatching { renderer.close() }
            runCatching { pfd.close() }
        }
    }

    /** Exact ink edges for Auto trim. Uses a much sharper picture of the page than [detectContentBounds2D]. */
    private fun detectInkBounds(page: PdfRenderer.Page, rotate90: Boolean): NormalizedCrop? {
        val logicalW = if (rotate90) page.height else page.width
        val logicalH = if (rotate90) page.width else page.height
        val scale = INK_SCAN_LONG_EDGE_PX.toFloat() / max(logicalW, logicalH).coerceAtLeast(1)
        // A very long, narrow page still needs enough pixels across to place its side edges.
        val scanW = (logicalW * scale).roundToInt().coerceAtLeast(INK_SCAN_MIN_EDGE_PX)
        val scanH = (logicalH * scale).roundToInt().coerceAtLeast(INK_SCAN_MIN_EDGE_PX)
        val scan = Bitmap.createBitmap(scanW, scanH, Bitmap.Config.ARGB_8888)
        return try {
            scan.eraseColor(Color.WHITE)
            val matrix = Matrix()
            if (rotate90) {
                matrix.postRotate(90f)
                matrix.postTranslate(page.height.toFloat(), 0f)
            }
            matrix.postScale(scanW.toFloat() / logicalW, scanH.toFloat() / logicalH)
            page.render(scan, null, matrix, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            findInkBounds(scanW, scanH) { y, row -> scan.getPixels(row, 0, scanW, 0, y, scanW, 1) }
        } finally {
            scan.recycle()
        }
    }

    private fun detectContentBounds2D(page: PdfRenderer.Page, rotate90: Boolean): NormalizedCrop {
        val logicalW = if (rotate90) page.height else page.width
        val logicalH = if (rotate90) page.width else page.height
        val thumbW = 200
        val thumbH = ((logicalH.toDouble() / logicalW.toDouble()) * thumbW).roundToInt().coerceIn(1, 800)
        val thumb = Bitmap.createBitmap(thumbW, thumbH, Bitmap.Config.ARGB_8888)
        return try {
            thumb.eraseColor(Color.WHITE)
            val matrix = Matrix()
            if (rotate90) {
                matrix.postRotate(90f)
                matrix.postTranslate(page.height.toFloat(), 0f)
            }
            matrix.postScale(thumbW.toFloat() / logicalW.toFloat(), thumbH.toFloat() / logicalH.toFloat())
            page.render(thumb, null, matrix, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)

            val row = IntArray(thumbW)
            var minX = thumbW
            var maxX = -1
            var minY = thumbH
            var maxY = -1
            for (y in 0 until thumbH) {
                thumb.getPixels(row, 0, thumbW, 0, y, thumbW, 1)
                for (x in 0 until thumbW) {
                    if (M832Protocol.argbToLuma(row[x]) < 248) {
                        if (x < minX) minX = x
                        if (x > maxX) maxX = x
                        if (y < minY) minY = y
                        if (y > maxY) maxY = y
                    }
                }
            }
            if (maxX < minX || maxY < minY) {
                NormalizedCrop(0f, 0f, 1f, 1f)
            } else {
                val pad = 0.02f
                val left = (minX.toFloat() / thumbW - pad).coerceIn(0f, 0.9f)
                val top = (minY.toFloat() / thumbH - pad).coerceIn(0f, 0.9f)
                val right = ((maxX + 1).toFloat() / thumbW + pad).coerceIn(left + 0.05f, 1f)
                val bottom = ((maxY + 1).toFloat() / thumbH + pad).coerceIn(top + 0.05f, 1f)
                NormalizedCrop(left, top, right, bottom)
            }
        } finally {
            thumb.recycle()
        }
    }
}

internal fun drawIconOverlaysOnCanvas(
    canvas: Canvas,
    canvasW: Float,
    canvasH: Float,
    overlays: List<IconOverlay>,
    iconCache: IconSpriteCache
) {
    if (overlays.isEmpty() || canvasW <= 0f || canvasH <= 0f) return
    for (overlay in overlays) {
        val box = IconLayoutMath.computeOverlayBox(canvasW, canvasH, overlay)
        val sprite = iconCache.getOrRender(
            ref = overlay.icon,
            requestedSizePx = max(box.width, box.height).roundToInt(),
            style = overlay.thermalStyle
        ) ?: continue
        val dst = IconRect(
            left = box.centerX - box.width / 2f,
            top = box.centerY - box.height / 2f,
            right = box.centerX + box.width / 2f,
            bottom = box.centerY + box.height / 2f
        )
        IconSpriteCache.drawSpriteInRect(
            canvas = canvas,
            sprite = sprite,
            dst = dst,
            rotationDeg = box.rotationDeg,
            mirrorX = overlay.mirrorHorizontal,
            mirrorY = overlay.mirrorVertical
        )
    }
}

internal fun drawIconOverlaysInBand(
    canvas: Canvas,
    canvasW: Float,
    canvasH: Float,
    bandStartY: Int,
    bandHeight: Int,
    overlays: List<IconOverlay>,
    iconCache: IconSpriteCache
) {
    if (overlays.isEmpty() || canvasW <= 0f || canvasH <= 0f) return
    for (overlay in overlays) {
        val box = IconLayoutMath.computeOverlayBox(canvasW, canvasH, overlay)
        if (!IconLayoutMath.rectIntersectsBand(box.boundingTop, box.boundingBottom, bandStartY, bandHeight)) {
            continue
        }
        val sprite = iconCache.getOrRender(
            ref = overlay.icon,
            requestedSizePx = max(box.width, box.height).roundToInt(),
            style = overlay.thermalStyle
        ) ?: continue
        val dst = IconRect(
            left = box.centerX - box.width / 2f,
            top = box.centerY - box.height / 2f,
            right = box.centerX + box.width / 2f,
            bottom = box.centerY + box.height / 2f
        )
        IconSpriteCache.drawSpriteInRect(
            canvas = canvas,
            sprite = sprite,
            dst = dst,
            rotationDeg = box.rotationDeg,
            mirrorX = overlay.mirrorHorizontal,
            mirrorY = overlay.mirrorVertical
        )
    }
}

private fun drawPosterSeamGuides(
    canvas: Canvas,
    width: Int,
    height: Int,
    tiles: Int,
    horizontalSeams: Boolean
) {
    if (tiles <= 1) return
    val seamPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(190, 20, 96, 168)
        style = Paint.Style.STROKE
        strokeWidth = 3f
        pathEffect = DashPathEffect(floatArrayOf(14f, 10f), 0f)
    }
    for (i in 1 until tiles) {
        val frac = i.toFloat() / tiles.toFloat()
        if (horizontalSeams) {
            val y = height * frac
            canvas.drawLine(0f, y, width.toFloat(), y, seamPaint)
        } else {
            val x = width * frac
            canvas.drawLine(x, 0f, x, height.toFloat(), seamPaint)
        }
    }
}

/**
 * 1.2-inch diagnostic calibration strip to verify roll width alignment,
 * crispness, dithering gradient, and Bluetooth/USB compatibility without wasting paper.
 */
class CalibrationStripSource(
    override val widthDots: Int,
    override val dpi: Int = M832Protocol.DPI,
    private val printerTitle: String = "THERMAL TEST"
) : BandSource {
    override val totalHeightDots: Int = (1.2f * dpi).roundToInt().coerceAtLeast(180)

    override fun renderBand(startY: Int, bandHeight: Int, bitmap: Bitmap) {
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)
        canvas.save()
        canvas.translate(0f, -startY.toFloat())
        drawCalibration(canvas)
        canvas.restore()
    }

    override fun renderPreview(maxLongEdgePx: Int): Bitmap {
        val outW = maxLongEdgePx.coerceIn(300, 1600)
        val outH = (outW * (totalHeightDots.toFloat() / widthDots.toFloat())).roundToInt().coerceAtLeast(80)
        val bmp = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.WHITE)
        val scale = outW.toFloat() / widthDots.toFloat()
        canvas.scale(scale, scale)
        drawCalibration(canvas)
        return bmp
    }

    private fun drawCalibration(canvas: Canvas) {
        val w = widthDots.toFloat()
        val h = totalHeightDots.toFloat()
        val dpiF = dpi.toFloat()
        val scaleW = (w / 2352f).coerceIn(0.32f, 1.2f)
        val scaleH = (h / 360f).coerceIn(0.55f, 1.2f)

        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            style = Paint.Style.STROKE
            strokeWidth = (6f * scaleH).coerceIn(2f, 6f)
        }
        val m = (8f * scaleH).coerceIn(4f, 8f)
        canvas.drawRect(m, m, w - m, h - m, paint)

        var x = 0f
        var inch = 0
        paint.strokeWidth = (4f * scaleH).coerceIn(2f, 4f)
        val tickLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = (26f * scaleH).coerceIn(14f, 28f)
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
        while (x < w) {
            canvas.drawLine(x, m, x, h * 0.13f, paint)
            if (inch > 0) {
                canvas.drawText("${inch}\"", x + 4f, h * 0.12f, tickLabelPaint)
            }
            val half = x + dpiF / 2f
            if (half < w) canvas.drawLine(half, m, half, h * 0.08f, paint)
            x += dpiF
            inch++
        }

        val bytesPerLine = (widthDots + 7) / 8
        val headerLine = "${printerTitle.uppercase().take(20)} • ${widthDots}px (${bytesPerLine}B) • $dpi DPI"
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = (46f * scaleW).coerceIn(16f, 48f)
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val measuredTitle = titlePaint.measureText(headerLine).coerceAtLeast(1f)
        if (measuredTitle > w * 0.92f) {
            titlePaint.textSize = titlePaint.textSize * ((w * 0.92f) / measuredTitle)
        }
        canvas.drawText(headerLine, w / 2f, h * 0.34f, titlePaint)

        val testLabel = "BANNER TEST 123"
        val outlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = (70f * scaleW).coerceIn(24f, 72f)
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            letterSpacing = styleTrackingBonus(BannerTextStyle.OUTLINE)
            textAlign = Paint.Align.CENTER
            hinting = Paint.HINTING_OFF
            isSubpixelText = true
            isLinearText = true
        }
        val measuredTestLabel = outlinePaint.measureText(testLabel).coerceAtLeast(1f)
        if (measuredTestLabel > w * 0.90f) {
            outlinePaint.textSize *= (w * 0.90f) / measuredTestLabel
        }
        val passes = buildBannerTextPasses(BannerTextStyle.OUTLINE, outlinePaint.textSize, tiles = 1)
        for (pass in passes) {
            applyBannerTextPass(outlinePaint, pass)
            canvas.drawText(testLabel, w / 2f, h * 0.58f, outlinePaint)
        }

        val rampTop = h * 0.68f
        val rampBottom = h * 0.91f
        val rampLeft = (40f * scaleW).coerceIn(14f, 40f)
        val rampRight = w - rampLeft
        val steps = 64
        val stepW = (rampRight - rampLeft) / steps
        val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        for (i in 0 until steps) {
            val v = (255 * i / (steps - 1)).coerceIn(0, 255)
            barPaint.color = Color.rgb(v, v, v)
            val l = rampLeft + i * stepW
            canvas.drawRect(l, rampTop, l + stepW + 1f, rampBottom, barPaint)
        }
        paint.strokeWidth = (3f * scaleH).coerceIn(1.5f, 3f)
        canvas.drawRect(rampLeft, rampTop, rampRight, rampBottom, paint)
    }
}
