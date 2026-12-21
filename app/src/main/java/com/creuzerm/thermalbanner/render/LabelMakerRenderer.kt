package com.creuzerm.thermalbanner.render

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.MultiFormatWriter
import com.google.zxing.common.BitMatrix
import com.creuzerm.thermalbanner.icons.IconLayoutMath
import com.creuzerm.thermalbanner.icons.IconOverlay
import com.creuzerm.thermalbanner.icons.IconSpriteCache
import com.creuzerm.thermalbanner.icons.LabelIconSlot
import com.creuzerm.thermalbanner.protocol.M832Protocol
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class LabelTemplate(val displayName: String) {
    QR_TEXT("QR + Text"),
    WIFI_QR("Wi-Fi QR"),
    BARCODE_128("Code-128"),
    STORAGE_BIN("Storage Bin"),
    ADDRESS("Address")
}

data class LabelMakerConfig(
    val template: LabelTemplate = LabelTemplate.QR_TEXT,
    val title: String = "GARAGE BIN #04",
    val subtitle: String = "Holiday Lights & Extension Cords",
    val payload: String = "https://example.com/bins/04",
    val wifiSsid: String = "MyNetwork",
    val wifiPassword: String = "YourPasswordHere",
    val wifiSecurity: String = "WPA",
    val addressFrom: String = "Sender Name\n123 Main St\nSpringfield, US 12345",
    val addressTo: String = "Recipient Name\n456 Oak Ave\nAustin, TX 78701",
    val includeBorder: Boolean = true,
    val badgeIcon: LabelIconSlot? = null,
    val overlays: List<IconOverlay> = emptyList()
)

object LabelBarcodeHelper {
    fun buildWifiPayload(ssid: String, password: String, security: String): String {
        val sec = when (security.uppercase()) {
            "WEP" -> "WEP"
            "NONE", "OPEN", "NOPASS" -> "nopass"
            else -> "WPA"
        }
        val escSsid = ssid.replace("\\", "\\\\").replace(";", "\\;").replace(",", "\\,")
        val escPass = password.replace("\\", "\\\\").replace(";", "\\;").replace(",", "\\,")
        return if (sec == "nopass") {
            "WIFI:T:nopass;S:$escSsid;;"
        } else {
            "WIFI:T:$sec;S:$escSsid;P:$escPass;;"
        }
    }

    fun encodeMatrix(content: String, format: BarcodeFormat, width: Int, height: Int): BitMatrix {
        val safeContent = content.ifBlank { " " }
        val hints = mapOf(
            EncodeHintType.MARGIN to 1
        )
        return MultiFormatWriter().encode(safeContent, format, width.coerceAtLeast(32), height.coerceAtLeast(32), hints)
    }

    fun drawBitMatrix(canvas: Canvas, matrix: BitMatrix, left: Float, top: Float, width: Float, height: Float) {
        val paint = Paint().apply {
            color = Color.BLACK
            style = Paint.Style.FILL
            isAntiAlias = false
        }
        val mw = matrix.width.coerceAtLeast(1)
        val mh = matrix.height.coerceAtLeast(1)
        val cellW = width / mw.toFloat()
        val cellH = height / mh.toFloat()
        for (y in 0 until mh) {
            val rowTop = top + y * cellH
            val rowBottom = top + (y + 1) * cellH
            for (x in 0 until mw) {
                if (matrix[x, y]) {
                    canvas.drawRect(
                        left + x * cellW,
                        rowTop,
                        left + (x + 1) * cellW,
                        rowBottom,
                        paint
                    )
                }
            }
        }
    }
}

/**
 * Renders crisp QR, Wi-Fi, Code-128, Storage Bin, and Address labels onto any label size.
 */
class LabelMakerSource(
    override val geometry: PageGeometry,
    private val config: LabelMakerConfig,
    alignment: M832Protocol.LabelAlignment = M832Protocol.LabelAlignment.NATIVE_AUTO,
    horizontalOffsetMm: Float = 0f,
    headWidthDots: Int = M832Protocol.FULL_HEAD_WIDTH_DOTS
) : PagedSource {

    private val labelW = geometry.widthDots
    override val pageHeightDots: Int = geometry.pageHeightDots
    private val placement = computeLabelPlacement(labelW, headWidthDots, alignment, horizontalOffsetMm, geometry.dpi)
    override val outputWidthDots: Int = placement.outputWidthDots
    private val originX: Int = placement.originX
    override val pageCount: Int = 1
    private val iconCache = IconSpriteCache()

    override fun close() {
        iconCache.close()
    }

    override fun renderPageBand(pageIndex: Int, startY: Int, bandHeight: Int, bitmap: Bitmap) {
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)
        canvas.save()
        canvas.translate(originX.toFloat(), -startY.toFloat())
        drawLabel(canvas, labelW.toFloat(), pageHeightDots.toFloat())
        canvas.restore()
    }

    override fun renderPagePreview(pageIndex: Int, maxLongEdgePx: Int): Bitmap {
        val scale = min(maxLongEdgePx.toFloat() / max(labelW, pageHeightDots).toFloat(), 1f)
        val outW = (labelW * scale).roundToInt().coerceAtLeast(100)
        val outH = (pageHeightDots * scale).roundToInt().coerceAtLeast(100)
        val bmp = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.WHITE)
        canvas.scale(scale, scale)
        drawLabel(canvas, labelW.toFloat(), pageHeightDots.toFloat())
        return bmp
    }

    private fun drawLabel(canvas: Canvas, w: Float, h: Float) {
        val pad = min(w, h) * 0.05f
        if (config.includeBorder) {
            val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.BLACK
                style = Paint.Style.STROKE
                strokeWidth = (min(w, h) * 0.008f).coerceIn(4f, 12f)
            }
            canvas.drawRect(pad, pad, w - pad, h - pad, borderPaint)
        }

        val innerL = pad * 1.8f
        val innerR = w - pad * 1.8f
        val innerT = pad * 1.8f
        val innerB = h - pad * 1.8f
        val innerW = innerR - innerL
        val innerH = innerB - innerT

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            textAlign = Paint.Align.CENTER
        }
        val monoPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }

        when (config.template) {
            LabelTemplate.QR_TEXT -> {
                val qrSize = min(innerW * 0.8f, innerH * 0.58f)
                val qrLeft = innerL + (innerW - qrSize) / 2f
                val qrTop = innerT + innerH * 0.04f
                val qrData = config.payload.ifBlank { config.title }
                runCatching {
                    val mat = LabelBarcodeHelper.encodeMatrix(qrData, BarcodeFormat.QR_CODE, 256, 256)
                    LabelBarcodeHelper.drawBitMatrix(canvas, mat, qrLeft, qrTop, qrSize, qrSize)
                }
                val textStartY = qrTop + qrSize + innerH * 0.09f
                drawFittedLine(canvas, config.title, w / 2f, textStartY, innerW * 0.94f, innerH * 0.14f, titlePaint)
                drawFittedLine(canvas, config.subtitle, w / 2f, textStartY + innerH * 0.13f, innerW * 0.94f, innerH * 0.08f, bodyPaint)
            }

            LabelTemplate.WIFI_QR -> {
                drawFittedLine(canvas, "WI-FI ACCESS", w / 2f, innerT + innerH * 0.10f, innerW * 0.9f, innerH * 0.10f, titlePaint)
                val qrSize = min(innerW * 0.78f, innerH * 0.54f)
                val qrLeft = innerL + (innerW - qrSize) / 2f
                val qrTop = innerT + innerH * 0.15f
                val wifiStr = LabelBarcodeHelper.buildWifiPayload(config.wifiSsid, config.wifiPassword, config.wifiSecurity)
                runCatching {
                    val mat = LabelBarcodeHelper.encodeMatrix(wifiStr, BarcodeFormat.QR_CODE, 256, 256)
                    LabelBarcodeHelper.drawBitMatrix(canvas, mat, qrLeft, qrTop, qrSize, qrSize)
                }
                val infoY = qrTop + qrSize + innerH * 0.10f
                drawFittedLine(canvas, "Network: ${config.wifiSsid}", w / 2f, infoY, innerW * 0.92f, innerH * 0.085f, monoPaint)
                val passLine = if (config.wifiSecurity.equals("NONE", true)) "Open Network" else "Pass: ${config.wifiPassword}"
                drawFittedLine(canvas, passLine, w / 2f, infoY + innerH * 0.10f, innerW * 0.92f, innerH * 0.075f, monoPaint)
            }

            LabelTemplate.BARCODE_128 -> {
                drawFittedLine(canvas, config.title, w / 2f, innerT + innerH * 0.18f, innerW * 0.92f, innerH * 0.16f, titlePaint)
                val bcData = config.payload.ifBlank { "1234567890" }
                val bcTop = innerT + innerH * 0.28f
                val bcH = innerH * 0.44f
                val bcW = innerW * 0.90f
                val bcLeft = innerL + (innerW - bcW) / 2f
                runCatching {
                    val mat = LabelBarcodeHelper.encodeMatrix(bcData, BarcodeFormat.CODE_128, bcW.roundToInt(), 120)
                    LabelBarcodeHelper.drawBitMatrix(canvas, mat, bcLeft, bcTop, bcW, bcH)
                }
                drawFittedLine(canvas, bcData, w / 2f, bcTop + bcH + innerH * 0.12f, innerW * 0.92f, innerH * 0.10f, monoPaint)
                if (config.subtitle.isNotBlank()) {
                    drawFittedLine(canvas, config.subtitle, w / 2f, bcTop + bcH + innerH * 0.22f, innerW * 0.92f, innerH * 0.08f, bodyPaint)
                }
            }

            LabelTemplate.STORAGE_BIN -> {
                val hasQr = config.payload.isNotBlank()
                val titleMaxH = if (hasQr) innerH * 0.24f else innerH * 0.36f
                drawFittedLine(canvas, config.title, w / 2f, innerT + innerH * 0.24f, innerW * 0.94f, titleMaxH, titlePaint)
                if (config.subtitle.isNotBlank()) {
                    drawFittedLine(canvas, config.subtitle, w / 2f, innerT + innerH * 0.42f, innerW * 0.92f, innerH * 0.11f, bodyPaint)
                }
                if (hasQr) {
                    val qrSize = min(innerW * 0.52f, innerH * 0.42f)
                    val qrLeft = innerL + (innerW - qrSize) / 2f
                    val qrTop = innerT + innerH * 0.50f
                    runCatching {
                        val mat = LabelBarcodeHelper.encodeMatrix(config.payload, BarcodeFormat.QR_CODE, 220, 220)
                        LabelBarcodeHelper.drawBitMatrix(canvas, mat, qrLeft, qrTop, qrSize, qrSize)
                    }
                }
            }

            LabelTemplate.ADDRESS -> {
                val leftPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.BLACK
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                    textAlign = Paint.Align.LEFT
                }
                val fromLines = config.addressFrom.lines().filter { it.isNotBlank() }
                val toLines = config.addressTo.lines().filter { it.isNotBlank() }

                val fromSize = (min(innerW, innerH) * 0.055f).coerceIn(20f, 44f)
                leftPaint.textSize = fromSize
                var fy = innerT + fromSize * 1.2f
                for (line in fromLines.take(4)) {
                    canvas.drawText(line, innerL + 12f, fy, leftPaint)
                    fy += fromSize * 1.25f
                }

                val divPaint = Paint().apply { color = Color.BLACK; strokeWidth = 4f }
                val divY = innerT + innerH * 0.34f
                canvas.drawLine(innerL, divY, innerR, divY, divPaint)

                val toSize = (min(innerW, innerH) * 0.085f).coerceIn(26f, 68f)
                leftPaint.textSize = toSize
                var ty = divY + innerH * 0.14f
                val maxToW = innerW * 0.92f
                for (line in toLines.take(5)) {
                    val measured = leftPaint.measureText(line)
                    if (measured > maxToW) {
                        leftPaint.textSize = toSize * (maxToW / measured)
                    } else {
                        leftPaint.textSize = toSize
                    }
                    canvas.drawText(line, innerL + innerW * 0.06f, ty, leftPaint)
                    ty += toSize * 1.32f
                }
            }
        }

        val badge = config.badgeIcon
        if (badge != null) {
            val badgeRect = IconLayoutMath.computeLabelBadgeRect(
                template = config.template,
                innerL = innerL,
                innerT = innerT,
                innerW = innerW,
                innerH = innerH,
                scaleFraction = badge.scaleFraction
            )
            val sprite = iconCache.getOrRender(
                ref = badge.icon,
                requestedSizePx = max(badgeRect.width, badgeRect.height).roundToInt(),
                style = badge.thermalStyle
            )
            if (sprite != null) {
                IconSpriteCache.drawSpriteInRect(
                    canvas = canvas,
                    sprite = sprite,
                    dst = badgeRect,
                    mirrorX = badge.mirrorHorizontal
                )
            }
        }

        drawIconOverlaysOnCanvas(
            canvas = canvas,
            canvasW = w,
            canvasH = h,
            overlays = config.overlays,
            iconCache = iconCache
        )
    }

    private fun drawFittedLine(
        canvas: Canvas,
        text: String,
        cx: Float,
        baselineY: Float,
        maxWidth: Float,
        maxTextSize: Float,
        paint: Paint
    ) {
        if (text.isBlank()) return
        paint.textSize = maxTextSize.coerceAtLeast(18f)
        val measured = paint.measureText(text).coerceAtLeast(1f)
        if (measured > maxWidth) {
            paint.textSize = (paint.textSize * (maxWidth / measured)).coerceAtLeast(14f)
        }
        canvas.drawText(text, cx, baselineY, paint)
    }
}
