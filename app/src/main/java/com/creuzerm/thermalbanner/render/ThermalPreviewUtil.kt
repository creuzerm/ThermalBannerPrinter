package com.creuzerm.thermalbanner.render

import android.graphics.Bitmap
import android.graphics.Color
import com.creuzerm.thermalbanner.protocol.M832Protocol
import com.creuzerm.thermalbanner.protocol.StreamingMonochromeEncoder
import kotlin.math.max

/**
 * Simulates exact 1-bit thermal printhead output (including brightness, contrast,
 * white clip, threshold, invert, horizontal mirror, and dithering) onto a preview bitmap.
 */
fun renderThermalPreviewBitmap(
    source: Bitmap,
    ditherMode: M832Protocol.DitherMode,
    adjustments: M832Protocol.ImageAdjustments
): Bitmap {
    val w = source.width
    val h = source.height
    val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val encoder = StreamingMonochromeEncoder(w, ditherMode, adjustments.threshold)
    val rowPixels = IntArray(w)
    val lumaRow = IntArray(w)

    for (y in 0 until h) {
        source.getPixels(rowPixels, 0, w, 0, y, w, 1)
        for (x in 0 until w) {
            val raw = M832Protocol.argbToLuma(rowPixels[x])
            lumaRow[x] = M832Protocol.adjustLuma(raw, adjustments)
        }
        if (adjustments.mirrorHorizontal) {
            M832Protocol.mirrorLumaRow(lumaRow, w)
        }
        val packed = encoder.encodeLumaRow(lumaRow)
        for (x in 0 until w) {
            val isBlack = (packed[x ushr 3].toInt() and (0x80 ushr (x and 7))) != 0
            rowPixels[x] = if (isBlack) Color.BLACK else Color.WHITE
        }
        out.setPixels(rowPixels, 0, w, 0, y, w, 1)
    }
    return out
}

/**
 * Renders a grayscale preview bitmap with Brightness, Contrast, White Clip, Invert, and
 * Horizontal Mirror applied so users see tone & background removal changes immediately even
 * before enabling 1-Bit Preview.
 */
fun renderAdjustedTonePreviewBitmap(
    source: Bitmap,
    adjustments: M832Protocol.ImageAdjustments
): Bitmap {
    val w = source.width
    val h = source.height
    val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val rowPixels = IntArray(w)
    val lumaRow = IntArray(w)

    for (y in 0 until h) {
        source.getPixels(rowPixels, 0, w, 0, y, w, 1)
        for (x in 0 until w) {
            val raw = M832Protocol.argbToLuma(rowPixels[x])
            lumaRow[x] = M832Protocol.adjustLuma(raw, adjustments)
        }
        if (adjustments.mirrorHorizontal) {
            M832Protocol.mirrorLumaRow(lumaRow, w)
        }
        for (x in 0 until w) {
            val l = lumaRow[x]
            rowPixels[x] = Color.rgb(l, l, l)
        }
        out.setPixels(rowPixels, 0, w, 0, y, w, 1)
    }
    return out
}

/**
 * Stride-samples [source] down to at most ~256 px on the long edge and computes its
 * [ImageLumaStats] without allocating a full-resolution pixel array.
 */
fun extractLumaStats(source: Bitmap): ImageLumaStats {
    val w = source.width
    val h = source.height
    if (w <= 0 || h <= 0) {
        return ImageToneAnalyzer.computeStats(IntArray(0), 0, 0)
    }
    val step = max(1, max(w, h) / 256)
    val sampleW = (w + step - 1) / step
    val sampleH = (h + step - 1) / step
    val rowPixels = IntArray(w)
    val lumaPixels = IntArray(sampleW * sampleH)

    var sy = 0
    var y = 0
    while (y < h && sy < sampleH) {
        source.getPixels(rowPixels, 0, w, 0, y, w, 1)
        var sx = 0
        var x = 0
        val rowOffset = sy * sampleW
        while (x < w && sx < sampleW) {
            lumaPixels[rowOffset + sx] = M832Protocol.argbToLuma(rowPixels[x])
            x += step
            sx++
        }
        y += step
        sy++
    }
    return ImageToneAnalyzer.computeStats(lumaPixels, sampleW, sampleH)
}
