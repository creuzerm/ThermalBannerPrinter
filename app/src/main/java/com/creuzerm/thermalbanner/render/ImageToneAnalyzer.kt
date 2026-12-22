package com.creuzerm.thermalbanner.render

import com.creuzerm.thermalbanner.protocol.M832Protocol
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class ImageLumaStats(
    val fullHistogram: IntArray,
    val borderHistogram: IntArray,
    val totalPixels: Int,
    val borderPixels: Int
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is ImageLumaStats) return false
        return totalPixels == other.totalPixels &&
            borderPixels == other.borderPixels &&
            fullHistogram.contentEquals(other.fullHistogram) &&
            borderHistogram.contentEquals(other.borderHistogram)
    }

    override fun hashCode(): Int {
        var result = fullHistogram.contentHashCode()
        result = 31 * result + borderHistogram.contentHashCode()
        result = 31 * result + totalPixels
        result = 31 * result + borderPixels
        return result
    }
}

data class AutoContrastResult(
    val adjustments: M832Protocol.ImageAdjustments,
    val detectedBackgroundLuma: Int?,
    val summary: String
)

/**
 * Pure-Kotlin luma histogram analysis for one-tap Auto Contrast and Background Removal
 * (white clipping off-white, cream, and light-gray < 50% gray backgrounds to pure white).
 */
object ImageToneAnalyzer {
    const val MIN_WHITE_CLIP: Int = 128
    const val WHITE_CLIP_OFF: Int = 255
    const val DEFAULT_REMOVE_BG_WHITE_CLIP: Int = 178
    const val MIN_POP_CONTRAST: Float = 1.3f
    const val MAX_AUTO_CONTRAST: Float = 2.4f

    fun whiteClipToGrayPercent(whiteClip: Int): Int {
        if (whiteClip >= WHITE_CLIP_OFF) return 0
        val clamped = whiteClip.coerceIn(MIN_WHITE_CLIP, WHITE_CLIP_OFF)
        return (((WHITE_CLIP_OFF - clamped) / 255f) * 100f)
            .roundToInt()
            .coerceIn(0, 50)
    }

    fun grayPercentToWhiteClip(grayPercent: Int): Int {
        val g = grayPercent.coerceIn(0, 50)
        if (g <= 0) return WHITE_CLIP_OFF
        return (255f - (g * 255f / 100f))
            .roundToInt()
            .coerceIn(MIN_WHITE_CLIP, 254)
    }

    fun computeStats(lumaPixels: IntArray, width: Int, height: Int): ImageLumaStats {
        val full = IntArray(256)
        val border = IntArray(256)
        if (width <= 0 || height <= 0 || lumaPixels.isEmpty()) {
            return ImageLumaStats(full, border, 0, 0)
        }
        val safeCount = min(lumaPixels.size, width * height)
        val borderX = max(1, width / 16)
        val borderY = max(1, height / 16)
        var total = 0
        var borderCount = 0

        for (i in 0 until safeCount) {
            val luma = lumaPixels[i].coerceIn(0, 255)
            full[luma]++
            total++
            val y = i / width
            val x = i - (y * width)
            if (x < borderX || x >= width - borderX || y < borderY || y >= height - borderY) {
                border[luma]++
                borderCount++
            }
        }
        return ImageLumaStats(
            fullHistogram = full,
            borderHistogram = border,
            totalPixels = total,
            borderPixels = borderCount
        )
    }

    private data class WindowPeak(val count: Int, val weightedMean: Int)

    private fun findBestPeak(hist: IntArray, lo: Int, hi: Int, radius: Int = 6): WindowPeak {
        val safeLo = lo.coerceIn(0, 255)
        val safeHi = hi.coerceIn(safeLo, 255)
        var bestCount = 0
        var bestMean = safeHi

        for (center in safeLo..safeHi) {
            val wStart = max(safeLo, center - radius)
            val wEnd = min(safeHi, center + radius)
            var count = 0
            var weightedSum = 0L
            for (v in wStart..wEnd) {
                val c = hist[v]
                if (c > 0) {
                    count += c
                    weightedSum += v.toLong() * c.toLong()
                }
            }
            if (count > bestCount || (count == bestCount && count > 0 && center > bestMean)) {
                bestCount = count
                bestMean = if (count > 0) (weightedSum.toDouble() / count.toDouble()).roundToInt() else center
            }
        }
        return WindowPeak(bestCount, bestMean)
    }

    fun detectLightBackgroundLuma(stats: ImageLumaStats): Int? {
        if (stats.totalPixels <= 0) return null

        if (stats.borderPixels > 0) {
            val borderPeak = findBestPeak(stats.borderHistogram, MIN_WHITE_CLIP, 255)
            if (borderPeak.count >= stats.borderPixels * 0.25f && borderPeak.weightedMean in MIN_WHITE_CLIP..249) {
                return borderPeak.weightedMean
            }
        }

        var nonPureWhite = 0
        for (v in 0..249) {
            nonPureWhite += stats.fullHistogram[v]
        }
        val interiorPeak = findBestPeak(stats.fullHistogram, MIN_WHITE_CLIP, 249)
        if (interiorPeak.count <= 0) return null

        val meetsGlobal = interiorPeak.count >= stats.totalPixels * 0.20f
        val meetsNonWhite = nonPureWhite >= stats.totalPixels * 0.15f && interiorPeak.count >= nonPureWhite * 0.28f
        return if (meetsGlobal || meetsNonWhite) interiorPeak.weightedMean else null
    }

    fun suggestRemoveBackgroundWhiteClip(
        stats: ImageLumaStats?,
        current: M832Protocol.ImageAdjustments = M832Protocol.ImageAdjustments()
    ): Int {
        if (stats == null || stats.totalPixels <= 0) return DEFAULT_REMOVE_BG_WHITE_CLIP
        val bgLuma = detectLightBackgroundLuma(stats) ?: return DEFAULT_REMOVE_BG_WHITE_CLIP
        val margin = if (bgLuma <= 145) 12 else 16
        val rawCutoff = (bgLuma - margin).coerceIn(MIN_WHITE_CLIP, 242)
        return ((rawCutoff - 128f) * current.contrast + 128f + current.brightness.toFloat())
            .roundToInt()
            .coerceIn(MIN_WHITE_CLIP, 245)
    }

    fun computeAutoContrast(
        stats: ImageLumaStats?,
        base: M832Protocol.ImageAdjustments = M832Protocol.ImageAdjustments()
    ): AutoContrastResult {
        if (stats == null || stats.totalPixels <= 0) {
            return AutoContrastResult(
                adjustments = base.copy(
                    brightness = 0,
                    contrast = 1.4f,
                    threshold = 128,
                    whiteClip = DEFAULT_REMOVE_BG_WHITE_CLIP
                ),
                detectedBackgroundLuma = null,
                summary = "Auto contrast applied • 1.4×"
            )
        }

        val p02 = percentile(stats.fullHistogram, 0, 255, 0.02f)
        val p03 = percentile(stats.fullHistogram, 0, 255, 0.03f)
        val p95 = percentile(stats.fullHistogram, 0, 255, 0.95f)
        val p98 = percentile(stats.fullHistogram, 0, 255, 0.98f)
        val bgLuma = detectLightBackgroundLuma(stats)

        if (p98 - p02 < 8) {
            val clip = if (p95 >= MIN_WHITE_CLIP) DEFAULT_REMOVE_BG_WHITE_CLIP else WHITE_CLIP_OFF
            val adj = base.copy(
                brightness = 0,
                contrast = MIN_POP_CONTRAST,
                threshold = 128,
                whiteClip = clip
            )
            val summary = if (bgLuma != null) {
                "Auto contrast: cleared ~${whiteClipToGrayPercent(bgLuma)}% gray background • ${String.format(Locale.US, "%.1f×", MIN_POP_CONTRAST)}"
            } else {
                "Auto contrast applied • ${String.format(Locale.US, "%.1f×", MIN_POP_CONTRAST)}"
            }
            return AutoContrastResult(adj, bgLuma, summary)
        }

        if (bgLuma == null && p95 < MIN_WHITE_CLIP) {
            val whiteTarget = p98.coerceAtLeast(p02 + 16).coerceAtMost(255)
            val blackTarget = p02
            val rawContrast = (255f / (whiteTarget - blackTarget).coerceAtLeast(16).toFloat())
                .coerceIn(MIN_POP_CONTRAST, 1.6f)
            val contrast = (rawContrast * 10f).roundToInt() / 10f
            val mid = (blackTarget + whiteTarget) / 2f
            val brightness = ((128f - mid) * contrast).roundToInt().coerceIn(-80, 80)
            return AutoContrastResult(
                adjustments = base.copy(
                    brightness = brightness,
                    contrast = contrast,
                    threshold = 128,
                    whiteClip = WHITE_CLIP_OFF
                ),
                detectedBackgroundLuma = null,
                summary = "Auto contrast applied • ${String.format(Locale.US, "%.1f×", contrast)}"
            )
        }

        val whiteTarget = if (bgLuma != null) {
            val margin = if (bgLuma <= 145) 12 else 16
            (bgLuma - margin).coerceIn(MIN_WHITE_CLIP, 242)
        } else {
            p95.coerceIn(140, 245)
        }

        var foregroundCount = 0
        for (v in 0 until whiteTarget) {
            foregroundCount += stats.fullHistogram[v]
        }
        val minFgCount = max(1, (stats.totalPixels * 0.002f).roundToInt())
        val rawBlackTarget = if (foregroundCount >= minFgCount) {
            percentile(stats.fullHistogram, 0, whiteTarget - 1, 0.05f)
        } else {
            p03
        }
        val blackTarget = rawBlackTarget.coerceAtMost(whiteTarget - 16).coerceAtLeast(0)

        val span = (whiteTarget - blackTarget).coerceAtLeast(16)
        val rawContrast = (255f / span.toFloat()).coerceIn(MIN_POP_CONTRAST, MAX_AUTO_CONTRAST)
        val contrast = (rawContrast * 10f).roundToInt() / 10f
        val mid = (blackTarget + whiteTarget) / 2f
        val brightness = ((128f - mid) * contrast).roundToInt().coerceIn(-80, 80)

        val tonedWhite = ((whiteTarget - 128f) * contrast + 128f + brightness.toFloat())
            .roundToInt()
            .coerceIn(MIN_WHITE_CLIP, 255)
        val whiteClip = min(tonedWhite, 240).coerceIn(MIN_WHITE_CLIP, 245)

        val summary = if (bgLuma != null) {
            "Auto contrast: cleared ~${whiteClipToGrayPercent(bgLuma)}% gray background • ${String.format(Locale.US, "%.1f×", contrast)}"
        } else {
            "Auto contrast applied • ${String.format(Locale.US, "%.1f×", contrast)}"
        }
        return AutoContrastResult(
            adjustments = base.copy(
                brightness = brightness,
                contrast = contrast,
                threshold = 128,
                whiteClip = whiteClip
            ),
            detectedBackgroundLuma = bgLuma,
            summary = summary
        )
    }

    private fun percentile(hist: IntArray, lo: Int, hi: Int, fraction: Float): Int {
        val safeLo = lo.coerceIn(0, 255)
        val safeHi = hi.coerceIn(safeLo, 255)
        var total = 0
        for (v in safeLo..safeHi) {
            total += hist[v]
        }
        if (total <= 0) return safeLo
        val targetRank = (total * fraction.coerceIn(0f, 1f)).roundToInt().coerceIn(1, total)
        var running = 0
        for (v in safeLo..safeHi) {
            running += hist[v]
            if (running >= targetRank) return v
        }
        return safeHi
    }
}
