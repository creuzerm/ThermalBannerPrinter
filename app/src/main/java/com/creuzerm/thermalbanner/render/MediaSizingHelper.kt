package com.creuzerm.thermalbanner.render

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Pure-Kotlin sizing, media-ID parsing, and layout math shared between renderers,
 * the ViewModel, and JVM unit tests.
 */
sealed class ParsedSystemMediaSize {
    data class BannerLengthFeet(val feet: Float) : ParsedSystemMediaSize()
    data class RollWidth(val rollId: String) : ParsedSystemMediaSize()
    data class PaperProfileId(val profileId: String) : ParsedSystemMediaSize()
    data class CustomPresetId(val presetId: String) : ParsedSystemMediaSize()
}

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
