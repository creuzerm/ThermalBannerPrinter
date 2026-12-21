package com.creuzerm.thermalbanner.icons

import com.creuzerm.thermalbanner.render.LabelTemplate
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

data class IconRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
) {
    val width: Float get() = (right - left).coerceAtLeast(0f)
    val height: Float get() = (bottom - top).coerceAtLeast(0f)
    val centerX: Float get() = (left + right) / 2f
    val centerY: Float get() = (top + bottom) / 2f
}

data class TextBannerBookendLayout(
    val leftSlotRect: IconRect?,
    val rightSlotRect: IconRect?,
    val textCenterX: Float,
    val reservedLeftPx: Float,
    val reservedRightPx: Float
)

data class OverlayDrawBox(
    val centerX: Float,
    val centerY: Float,
    val width: Float,
    val height: Float,
    val rotationDeg: Float,
    val boundingTop: Float,
    val boundingBottom: Float
)

object IconLayoutMath {

    fun computeTextBannerBookendLayout(
        bannerLenPx: Float,
        bannerCrossPx: Float,
        paddingPx: Float,
        borderInsetPx: Float,
        leftSlot: BannerIconSlot?,
        effectiveRightSlot: BannerIconSlot?
    ): TextBannerBookendLayout {
        val edgeInset = (paddingPx + borderInsetPx * 0.6f).coerceAtLeast(16f)
        val usableCross = (bannerCrossPx - edgeInset * 2f).coerceAtLeast(48f)
        val maxBookendSize = min(usableCross, bannerLenPx * 0.28f).coerceAtLeast(24f)

        val leftRect: IconRect?
        val reservedLeft: Float
        if (leftSlot != null) {
            val size = (usableCross * leftSlot.scaleFraction.coerceIn(0.25f, 0.95f))
                .coerceAtMost(maxBookendSize)
            val gap = (size * 0.18f).coerceAtLeast(16f)
            val top = (bannerCrossPx - size) / 2f
            leftRect = IconRect(edgeInset, top, edgeInset + size, top + size)
            reservedLeft = size + gap
        } else {
            leftRect = null
            reservedLeft = 0f
        }

        val rightRect: IconRect?
        val reservedRight: Float
        if (effectiveRightSlot != null) {
            val size = (usableCross * effectiveRightSlot.scaleFraction.coerceIn(0.25f, 0.95f))
                .coerceAtMost(maxBookendSize)
            val gap = (size * 0.18f).coerceAtLeast(16f)
            val top = (bannerCrossPx - size) / 2f
            val rightEdge = (bannerLenPx - edgeInset).coerceAtLeast(edgeInset + size)
            rightRect = IconRect(rightEdge - size, top, rightEdge, top + size)
            reservedRight = size + gap
        } else {
            rightRect = null
            reservedRight = 0f
        }

        val textStart = edgeInset + reservedLeft
        val textEnd = (bannerLenPx - edgeInset - reservedRight).coerceAtLeast(textStart + 1f)
        val textCenterX = (textStart + textEnd) / 2f

        return TextBannerBookendLayout(
            leftSlotRect = leftRect,
            rightSlotRect = rightRect,
            textCenterX = textCenterX,
            reservedLeftPx = reservedLeft,
            reservedRightPx = reservedRight
        )
    }

    fun computeLabelBadgeRect(
        template: LabelTemplate,
        innerL: Float,
        innerT: Float,
        innerW: Float,
        innerH: Float,
        scaleFraction: Float
    ): IconRect {
        val clampedScale = scaleFraction.coerceIn(0.10f, 0.40f)
        val size = (min(innerW, innerH) * clampedScale).coerceAtLeast(24f)
        return when (template) {
            LabelTemplate.QR_TEXT -> IconRect(
                left = innerL + 4f,
                top = innerT + 4f,
                right = innerL + 4f + size,
                bottom = innerT + 4f + size
            )
            LabelTemplate.WIFI_QR -> IconRect(
                left = innerL + 4f,
                top = innerT + 4f,
                right = innerL + 4f + size,
                bottom = innerT + 4f + size
            )
            LabelTemplate.BARCODE_128 -> IconRect(
                left = innerL + innerW - size - 4f,
                top = innerT + 4f,
                right = innerL + innerW - 4f,
                bottom = innerT + 4f + size
            )
            LabelTemplate.STORAGE_BIN -> IconRect(
                left = innerL + 4f,
                top = innerT + 4f,
                right = innerL + 4f + size,
                bottom = innerT + 4f + size
            )
            LabelTemplate.ADDRESS -> IconRect(
                left = innerL + innerW - size - 8f,
                top = innerT + 4f,
                right = innerL + innerW - 8f,
                bottom = innerT + 4f + size
            )
        }
    }

    fun clampOverlay(overlay: IconOverlay): IconOverlay = overlay.copy(
        normalizedX = overlay.normalizedX.coerceIn(0f, 1f),
        normalizedY = overlay.normalizedY.coerceIn(0f, 1f),
        scaleFraction = overlay.scaleFraction.coerceIn(0.05f, 0.85f),
        rotationDeg = overlay.rotationDeg.coerceIn(-180f, 180f)
    )

    fun computeOverlayBox(
        canvasW: Float,
        canvasH: Float,
        overlay: IconOverlay
    ): OverlayDrawBox {
        val clamped = clampOverlay(overlay)
        val size = (min(canvasW, canvasH) * clamped.scaleFraction).coerceAtLeast(16f)
        val cx = clamped.normalizedX * canvasW
        val cy = clamped.normalizedY * canvasH
        val rad = Math.toRadians(clamped.rotationDeg.toDouble())
        val halfSpan = (size * 0.5f) * (abs(cos(rad)).toFloat() + abs(sin(rad)).toFloat())
        return OverlayDrawBox(
            centerX = cx,
            centerY = cy,
            width = size,
            height = size,
            rotationDeg = clamped.rotationDeg,
            boundingTop = cy - halfSpan,
            boundingBottom = cy + halfSpan
        )
    }

    fun rectIntersectsBand(
        topY: Float,
        bottomY: Float,
        bandStartY: Int,
        bandHeight: Int
    ): Boolean {
        val bandEndY = (bandStartY + bandHeight).toFloat()
        return bottomY > bandStartY.toFloat() && topY < bandEndY
    }
}
