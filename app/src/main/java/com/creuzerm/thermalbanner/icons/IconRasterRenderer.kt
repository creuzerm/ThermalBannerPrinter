package com.creuzerm.thermalbanner.icons

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import com.caverock.androidsvg.SVG
import java.io.File
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Bounded per-job sprite cache rendering SVG or monochrome PNG icons into thermal-styled
 * transparent [Bitmap] sprites for zero-allocation band compositing.
 */
class IconSpriteCache : AutoCloseable {

    private data class CacheKey(
        val filePath: String,
        val sizePx: Int,
        val style: IconThermalStyle
    )

    private val cache = LinkedHashMap<CacheKey, Bitmap>()

    fun getOrRender(
        ref: CachedIconRef,
        requestedSizePx: Int,
        style: IconThermalStyle
    ): Bitmap? {
        val clampedSize = requestedSizePx.coerceIn(24, MAX_SPRITE_PX)
        val key = CacheKey(ref.localFilePath, clampedSize, style)
        cache[key]?.let { if (!it.isRecycled) return it }

        val raw = decodeSourceToSquareBitmap(ref, clampedSize) ?: return null
        val styled = try {
            applyThermalStyle(raw, style)
        } finally {
            if (!raw.isRecycled) raw.recycle()
        }

        if (cache.size >= MAX_CACHED_SPRITES) {
            val oldestKey = cache.keys.firstOrNull()
            if (oldestKey != null) {
                cache.remove(oldestKey)?.let { if (!it.isRecycled) it.recycle() }
            }
        }
        cache[key] = styled
        return styled
    }

    override fun close() {
        for (bmp in cache.values) {
            if (!bmp.isRecycled) bmp.recycle()
        }
        cache.clear()
    }

    private fun decodeSourceToSquareBitmap(ref: CachedIconRef, sizePx: Int): Bitmap? {
        val file = File(ref.localFilePath)
        if (!file.exists()) return null

        if (ref.isSvg) {
            val svgText = runCatching { file.readText(Charsets.UTF_8) }.getOrNull() ?: return null
            val svg = runCatching { SVG.getFromString(svgText) }.getOrNull() ?: return null
            val vb = svg.documentViewBox
            val docW = svg.documentWidth.takeIf { it > 0f } ?: vb?.width()?.takeIf { it > 0f } ?: 512f
            val docH = svg.documentHeight.takeIf { it > 0f } ?: vb?.height()?.takeIf { it > 0f } ?: 512f
            if (vb == null) {
                svg.setDocumentViewBox(0f, 0f, docW, docH)
            }
            svg.setDocumentWidth("100%")
            svg.setDocumentHeight("100%")

            val out = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
            out.eraseColor(Color.TRANSPARENT)
            val canvas = Canvas(out)
            val scale = min(sizePx / docW, sizePx / docH)
            val drawW = docW * scale
            val drawH = docH * scale
            canvas.save()
            canvas.translate((sizePx - drawW) / 2f, (sizePx - drawH) / 2f)
            svg.renderToCanvas(canvas, RectF(0f, 0f, drawW, drawH))
            canvas.restore()
            return out
        }

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / sample > sizePx * 2) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        val decoded = BitmapFactory.decodeFile(file.absolutePath, opts) ?: return null
        return try {
            val out = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
            out.eraseColor(Color.TRANSPARENT)
            val canvas = Canvas(out)
            val scale = min(sizePx / decoded.width.toFloat(), sizePx / decoded.height.toFloat())
            val drawW = decoded.width * scale
            val drawH = decoded.height * scale
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            canvas.drawBitmap(
                decoded,
                null,
                RectF(
                    (sizePx - drawW) / 2f,
                    (sizePx - drawH) / 2f,
                    (sizePx + drawW) / 2f,
                    (sizePx + drawH) / 2f
                ),
                paint
            )
            out
        } finally {
            if (!decoded.isRecycled) decoded.recycle()
        }
    }

    private fun applyThermalStyle(src: Bitmap, style: IconThermalStyle): Bitmap {
        val w = src.width
        val h = src.height
        val count = w * h
        val pixels = IntArray(count)
        src.getPixels(pixels, 0, w, 0, 0, w, h)

        val inkMask = BooleanArray(count)
        for (i in 0 until count) {
            val px = pixels[i]
            val a = (px ushr 24) and 0xFF
            if (a >= 64) {
                val r = (px ushr 16) and 0xFF
                val g = (px ushr 8) and 0xFF
                val b = px and 0xFF
                val luma = (299 * r + 587 * g + 114 * b) / 1000
                if (luma < 215) {
                    inkMask[i] = true
                }
            }
        }

        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        when (style) {
            IconThermalStyle.SOLID -> {
                val outPixels = IntArray(count) { i ->
                    if (inkMask[i]) Color.BLACK else Color.TRANSPARENT
                }
                out.setPixels(outPixels, 0, w, 0, 0, w, h)
            }

            IconThermalStyle.OUTLINE -> {
                val radius = (min(w, h) * 0.025f).roundToInt().coerceIn(2, 10)
                val dilated = dilateMask(inkMask, w, h, radius)
                val outPixels = IntArray(count) { i ->
                    when {
                        inkMask[i] -> Color.WHITE
                        dilated[i] -> Color.BLACK
                        else -> Color.TRANSPARENT
                    }
                }
                out.setPixels(outPixels, 0, w, 0, 0, w, h)
            }

            IconThermalStyle.INVERT -> {
                out.eraseColor(Color.TRANSPARENT)
                val canvas = Canvas(out)
                val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    this.color = Color.BLACK
                    this.style = Paint.Style.FILL
                }
                val corner = min(w, h) * 0.14f
                canvas.drawRoundRect(0f, 0f, w.toFloat(), h.toFloat(), corner, corner, badgePaint)

                val whiteIcon = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                val whitePixels = IntArray(count) { i ->
                    if (inkMask[i]) Color.WHITE else Color.TRANSPARENT
                }
                whiteIcon.setPixels(whitePixels, 0, w, 0, 0, w, h)
                val inset = min(w, h) * 0.10f
                val dst = RectF(inset, inset, w - inset, h - inset)
                canvas.drawBitmap(whiteIcon, null, dst, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
                whiteIcon.recycle()
            }
        }
        return out
    }

    private fun dilateMask(mask: BooleanArray, w: Int, h: Int, radius: Int): BooleanArray {
        val out = BooleanArray(mask.size)
        val rSq = radius * radius
        for (y in 0 until h) {
            val yMin = max(0, y - radius)
            val yMax = min(h - 1, y + radius)
            for (x in 0 until w) {
                val idx = y * w + x
                if (mask[idx]) {
                    out[idx] = true
                    continue
                }
                val xMin = max(0, x - radius)
                val xMax = min(w - 1, x + radius)
                var hit = false
                loop@ for (ny in yMin..yMax) {
                    val dy = ny - y
                    val dySq = dy * dy
                    val rowOffset = ny * w
                    for (nx in xMin..xMax) {
                        val dx = nx - x
                        if (dx * dx + dySq <= rSq && mask[rowOffset + nx]) {
                            hit = true
                            break@loop
                        }
                    }
                }
                out[idx] = hit
            }
        }
        return out
    }

    companion object {
        const val MAX_SPRITE_PX = 768
        private const val MAX_CACHED_SPRITES = 24
        private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

        fun drawSpriteInRect(
            canvas: Canvas,
            sprite: Bitmap,
            dst: IconRect,
            rotationDeg: Float = 0f,
            mirrorX: Boolean = false,
            mirrorY: Boolean = false
        ) {
            if (sprite.isRecycled || dst.width <= 0f || dst.height <= 0f) return
            canvas.save()
            canvas.translate(dst.centerX, dst.centerY)
            if (rotationDeg != 0f) {
                canvas.rotate(rotationDeg)
            }
            if (mirrorX || mirrorY) {
                canvas.scale(if (mirrorX) -1f else 1f, if (mirrorY) -1f else 1f)
            }
            val matrix = Matrix().apply {
                setScale(dst.width / sprite.width.toFloat(), dst.height / sprite.height.toFloat())
                postTranslate(-dst.width / 2f, -dst.height / 2f)
            }
            canvas.drawBitmap(sprite, matrix, bitmapPaint)
            canvas.restore()
        }
    }
}
