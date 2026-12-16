package com.creuzerm.thermalbanner.render

import android.graphics.Bitmap
import android.graphics.Color
import com.creuzerm.thermalbanner.protocol.M832Protocol
import com.creuzerm.thermalbanner.protocol.StreamingMonochromeEncoder

/**
 * Simulates exact 1-bit thermal printhead output (including brightness, contrast,
 * threshold, invert, horizontal mirror, and dithering) onto a preview bitmap.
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
