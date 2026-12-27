package com.creuzerm.thermalbanner.render

import com.creuzerm.thermalbanner.data.CropPreset
import com.creuzerm.thermalbanner.protocol.M832Protocol
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Pure-Kotlin sizing, media-ID parsing, and layout math shared between renderers,
 * the ViewModel, and JVM unit tests.
 */
sealed class ParsedSystemMediaSize {
    data class StandardPage(val id: String) : ParsedSystemMediaSize()
    data class BannerLengthFeet(val feet: Float) : ParsedSystemMediaSize()
    data class RollWidth(val rollId: String) : ParsedSystemMediaSize()
    data class PaperProfileId(val profileId: String) : ParsedSystemMediaSize()
    data class CustomPresetId(val presetId: String) : ParsedSystemMediaSize()
}

data class NormalizedCrop(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
) {
    val isFull: Boolean
        get() = left <= 0.001f && top <= 0.001f && right >= 0.999f && bottom >= 0.999f
}

data class PixelCropRect(
    val x: Int,
    val y: Int,
    val width: Int,
    val height: Int
)

data class FittedPlacement(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top
}

/**
 * Clamps banner length to [0.25 ft, 32 ft] snapped to quarter-foot (3-inch) steps.
 */
fun clampBannerLengthFeet(feet: Float): Float {
    val clamped = feet.coerceIn(0.25f, 32.0f)
    return ((clamped * 4f).roundToInt() / 4f).coerceIn(0.25f, 32.0f)
}

/** Most side-by-side strips in one Mega-Banner or poster, for text, pictures, and PDFs. */
const val MAX_BANNER_STRIPS = 4

/**
 * Whether the printhead should rest before the next strip or copy. Each strip counts its own cooldown pauses from
 * zero, so without this, several strips shorter than the cooldown distance would print back to back with no rest.
 */
fun restsBeforeNextStrip(linesSinceRest: Int, nextStripLines: Int, cooldownEveryLines: Int): Boolean =
    cooldownEveryLines > 0 && linesSinceRest > 0 &&
        linesSinceRest + min(nextStripLines, cooldownEveryLines) > cooldownEveryLines

/**
 * Lines printed since the last cooldown pause once a strip of [stripLines] is done. A strip that ends exactly on a
 * pause skips it (nothing follows within that strip), so the whole distance still counts towards the next strip.
 */
fun linesSinceRestAfterStrip(linesSinceRest: Int, stripLines: Int, cooldownEveryLines: Int): Int = when {
    cooldownEveryLines <= 0 -> 0
    stripLines >= cooldownEveryLines -> (stripLines % cooldownEveryLines).let { if (it == 0) cooldownEveryLines else it }
    else -> linesSinceRest + stripLines
}

/**
 * Clamps content scale percentage to [25%, 150%].
 */
fun clampScalePercent(percent: Int): Int = percent.coerceIn(25, 150)

/**
 * Computes a power-of-two sample size so the decoded bitmap's largest side stays within maxDimension.
 */
fun computeSampleSize(outWidth: Int, outHeight: Int, maxDimension: Int): Int {
    if (outWidth <= 0 || outHeight <= 0 || maxDimension <= 0) return 1
    var sample = 1
    val maxDim = max(outWidth, outHeight)
    while (maxDim / sample > maxDimension) {
        sample *= 2
    }
    return sample
}

/**
 * Parses Android PrintFramework MediaSize IDs emitted by ThermalPrintService into typed actions.
 */
fun parseSystemMediaSizeId(mediaSizeId: String?): ParsedSystemMediaSize? {
    val id = mediaSizeId?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    return when {
        id.startsWith("STD_") -> {
            ParsedSystemMediaSize.StandardPage(id)
        }
        id.startsWith("PROFILE_") -> {
            ParsedSystemMediaSize.PaperProfileId(id.removePrefix("PROFILE_"))
        }
        id.startsWith("CUSTOM_") -> {
            ParsedSystemMediaSize.CustomPresetId(id.removePrefix("CUSTOM_"))
        }
        id.startsWith("ROLL_") -> {
            ParsedSystemMediaSize.RollWidth(id.removePrefix("ROLL_"))
        }
        id.startsWith("BANNER_") -> {
            val token = id.removePrefix("BANNER_")
            val feet = when {
                token.endsWith("IN") -> token.removeSuffix("IN").toFloatOrNull()?.div(12f)
                token.endsWith("FT") -> token.removeSuffix("FT").toFloatOrNull()
                else -> null
            } ?: return null
            ParsedSystemMediaSize.BannerLengthFeet(clampBannerLengthFeet(feet))
        }
        else -> null
    }
}

/** What to do with a banner length picked in Android's Print dialog when the page itself has another shape. */
enum class SystemPrintLengthMode {
    /** The page keeps its proportions, so the print may be shorter or longer than the picked length. */
    KEEP_SHAPE,

    /** The print is exactly the picked length, so the page may be stretched or squashed. */
    PICKED_LENGTH
}

/** Length of every `ROLL_*` size offered in Android's Print dialog. */
const val ROLL_MEDIA_LENGTH_FEET = 3f

/** The banner length picked in Android's Print dialog, or null for sizes that are not a length of roll. */
fun pickedBannerLengthFeet(size: ParsedSystemMediaSize?): Float? = when (size) {
    is ParsedSystemMediaSize.BannerLengthFeet -> clampBannerLengthFeet(size.feet)
    is ParsedSystemMediaSize.RollWidth -> ROLL_MEDIA_LENGTH_FEET
    else -> null
}

/**
 * Whether a job from Android's Print dialog starts at exactly the picked length. Only one-page jobs do:
 * the dialog's length is per page, so forcing it on a longer document would squash all its pages into one.
 */
fun startsAtPickedLength(mode: SystemPrintLengthMode, pickedFeet: Float?, pageCount: Int): Boolean =
    mode == SystemPrintLengthMode.PICKED_LENGTH && pickedFeet != null && pageCount == 1

/**
 * Resolves static CropPreset variants into normalized [0..1] coordinates.
 * Returns null for [CropPreset.AUTO_SMART], which requires pixel/content inspection.
 */
fun resolveStaticCrop(
    preset: CropPreset,
    manualLeft: Float = 0f,
    manualTop: Float = 0f,
    manualRight: Float = 1f,
    manualBottom: Float = 1f
): NormalizedCrop? {
    return when (preset) {
        CropPreset.AUTO_SMART -> null
        CropPreset.FULL_PAGE -> NormalizedCrop(0f, 0f, 1f, 1f)
        CropPreset.TOP_HALF -> NormalizedCrop(0f, 0f, 1f, 0.5f)
        CropPreset.BOTTOM_HALF -> NormalizedCrop(0f, 0.5f, 1f, 1f)
        CropPreset.LEFT_HALF -> NormalizedCrop(0f, 0f, 0.5f, 1f)
        CropPreset.RIGHT_HALF -> NormalizedCrop(0.5f, 0f, 1f, 1f)
        CropPreset.MANUAL -> {
            val l = manualLeft.coerceIn(0f, 0.9f)
            val t = manualTop.coerceIn(0f, 0.9f)
            val r = manualRight.coerceIn(l + 0.05f, 1f)
            val b = manualBottom.coerceIn(t + 0.05f, 1f)
            NormalizedCrop(l, t, r, b)
        }
    }
}

/**
 * The crop a banner from Android's Print dialog starts with. One page is trimmed to its ink, because apps often send a
 * roll-sized print in the middle of a mostly empty sheet. Several pages keep their layout, and an exact length is
 * meant for the whole page.
 */
fun systemPrintBannerCrop(pageCount: Int, exactLength: Boolean): CropPreset =
    if (pageCount == 1 && !exactLength) CropPreset.AUTO_SMART else CropPreset.FULL_PAGE

/**
 * Where the ink is, to the pixel and with no margin added, so a trimmed banner fills the roll. Looks at every pixel:
 * on a roll-width strip in the middle of a big page, even a small error becomes a wide margin once it is scaled up.
 * Null when there is no ink at all.
 */
fun findInkBounds(
    width: Int,
    height: Int,
    lumaThreshold: Int = 245,
    readRowArgb: (y: Int, row: IntArray) -> Unit
): NormalizedCrop? {
    var minX = width
    var maxX = -1
    var minY = -1
    var maxY = -1
    val row = IntArray(width.coerceAtLeast(0))
    for (y in 0 until height) {
        readRowArgb(y, row)
        val first = row.indexOfFirst { M832Protocol.argbToLuma(it) < lumaThreshold }
        if (first < 0) continue
        val last = row.indexOfLast { M832Protocol.argbToLuma(it) < lumaThreshold }
        minX = min(minX, first)
        maxX = max(maxX, last)
        if (minY < 0) minY = y
        maxY = y
    }
    if (maxX < 0) return null
    return NormalizedCrop(
        left = minX.toFloat() / width,
        top = minY.toFloat() / height,
        right = (maxX + 1).toFloat() / width,
        bottom = (maxY + 1).toFloat() / height
    )
}

/**
 * Gives trimmed pages the same left and right edges, so every page of a banner is enlarged equally and a page with
 * little on it does not come out huge. A blank page (null) keeps its length and does not widen the others.
 */
fun alignTrimmedPages(crops: List<NormalizedCrop?>): List<NormalizedCrop> {
    val inked = crops.filterNotNull()
    val left = inked.minOfOrNull { it.left } ?: 0f
    val right = inked.maxOfOrNull { it.right } ?: 1f
    return crops.map { NormalizedCrop(left, it?.top ?: 0f, right, it?.bottom ?: 1f) }
}

/**
 * Converts normalized crop bounds to integer pixel bounds inside a bitmap, clamping edge sizes safely.
 */
fun computeCroppedPixelRect(
    bitmapWidth: Int,
    bitmapHeight: Int,
    crop: NormalizedCrop
): PixelCropRect {
    val safeW = bitmapWidth.coerceAtLeast(1)
    val safeH = bitmapHeight.coerceAtLeast(1)
    val l = crop.left.coerceIn(0f, 0.99f)
    val t = crop.top.coerceIn(0f, 0.99f)
    val r = crop.right.coerceIn(l, 1f)
    val b = crop.bottom.coerceIn(t, 1f)
    val x = (l * safeW).roundToInt().coerceIn(0, safeW - 1)
    val y = (t * safeH).roundToInt().coerceIn(0, safeH - 1)
    val rightPx = (r * safeW).roundToInt().coerceIn(x + 1, safeW)
    val bottomPx = (b * safeH).roundToInt().coerceIn(y + 1, safeH)
    return PixelCropRect(
        x = x,
        y = y,
        width = (rightPx - x).coerceAtLeast(1),
        height = (bottomPx - y).coerceAtLeast(1)
    )
}

/**
 * Returns the strip indices to print for multi-strip poster/banner tiling.
 */
fun computeTileIndices(
    verticalTiles: Int,
    printAllTiles: Boolean,
    tileIndex: Int,
    maxTiles: Int = MAX_BANNER_STRIPS
): List<Int> {
    val tiles = verticalTiles.coerceIn(1, maxTiles.coerceAtLeast(1))
    return if (tiles > 1 && printAllTiles) {
        (0 until tiles).toList()
    } else {
        listOf(tileIndex.coerceIn(0, tiles - 1))
    }
}

data class BannerPrintUnit(
    val copyIndex: Int,
    val totalCopies: Int,
    val tileIndex: Int,
    val stripPosition: Int,
    val totalStripsPerCopy: Int
)

/**
 * Expands multi-strip banner tiles across requested [copies] in copy-major order.
 */
fun buildBannerPrintUnits(
    tileIndices: List<Int>,
    copies: Int = 1,
    maxCopies: Int = 50
): List<BannerPrintUnit> {
    val safeCopies = copies.coerceIn(1, maxCopies.coerceAtLeast(1))
    val safeTiles = tileIndices.ifEmpty { listOf(0) }
    val stripsPerCopy = safeTiles.size
    return buildList(safeCopies * stripsPerCopy) {
        for (copyIdx in 0 until safeCopies) {
            for ((stripPos, tileIdx) in safeTiles.withIndex()) {
                add(
                    BannerPrintUnit(
                        copyIndex = copyIdx,
                        totalCopies = safeCopies,
                        tileIndex = tileIdx,
                        stripPosition = stripPos,
                        totalStripsPerCopy = stripsPerCopy
                    )
                )
            }
        }
    }
}

/**
 * Computes destination bounds inside a target rectangle using Fit Inside or Fill & Crop
 * semantics and a uniform zoom scale factor around the destination center.
 */
fun computeFittedBounds(
    srcWidth: Float,
    srcHeight: Float,
    dstLeft: Float,
    dstTop: Float,
    dstRight: Float,
    dstBottom: Float,
    fillAndCrop: Boolean,
    scalePercent: Int
): FittedPlacement {
    val safeSrcW = srcWidth.coerceAtLeast(1f)
    val safeSrcH = srcHeight.coerceAtLeast(1f)
    val dstW = (dstRight - dstLeft).coerceAtLeast(1f)
    val dstH = (dstBottom - dstTop).coerceAtLeast(1f)

    val sx = dstW / safeSrcW
    val sy = dstH / safeSrcH
    val baseScale = if (fillAndCrop) max(sx, sy) else min(sx, sy)
    val factor = baseScale * (clampScalePercent(scalePercent) / 100f)

    val scaledW = safeSrcW * factor
    val scaledH = safeSrcH * factor
    val cx = (dstLeft + dstRight) * 0.5f
    val cy = (dstTop + dstBottom) * 0.5f
    return FittedPlacement(
        left = cx - scaledW * 0.5f,
        top = cy - scaledH * 0.5f,
        right = cx + scaledW * 0.5f,
        bottom = cy + scaledH * 0.5f
    )
}
