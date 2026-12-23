package com.creuzerm.thermalbanner.render

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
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
import com.creuzerm.thermalbanner.data.CustomMediaPreset
import com.creuzerm.thermalbanner.protocol.AutoCutMode
import com.creuzerm.thermalbanner.protocol.BitOrder
import com.creuzerm.thermalbanner.protocol.M832Protocol
import com.creuzerm.thermalbanner.protocol.PaperProfileOption
import com.creuzerm.thermalbanner.protocol.PhomemoM832Driver
import com.creuzerm.thermalbanner.protocol.ThermalProtocolDriver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class FitMode(val displayName: String) {
    FIT("Fit Inside"),
    FILL("Fill & Crop")
}

internal fun buildFittedMatrix(
    src: RectF,
    dst: RectF,
    fitMode: FitMode,
    scalePercent: Int
): Matrix {
    val srcW = src.width().coerceAtLeast(1f)
    val srcH = src.height().coerceAtLeast(1f)
    val dstW = dst.width().coerceAtLeast(1f)
    val dstH = dst.height().coerceAtLeast(1f)
    val baseScale = when (fitMode) {
        FitMode.FIT -> min(dstW / srcW, dstH / srcH)
        FitMode.FILL -> max(dstW / srcW, dstH / srcH)
    }
    val userScale = baseScale * (scalePercent.coerceIn(25, 200) / 100f)
    return Matrix().apply {
        postTranslate(-src.centerX(), -src.centerY())
        postScale(userScale, userScale)
        postTranslate(dst.centerX(), dst.centerY())
    }
}

/**
 * Narrows [bounds] to where the cropped area lands on the page. Without this, a crop that does not
 * fill the page lets the cropped-away part show in the margins. Returns null when nothing is left.
 */
internal fun clipToCrop(bounds: Rect, imageToPage: Matrix, crop: RectF): Rect? {
    val onPage = RectF(crop)
    imageToPage.mapRect(onPage)
    val clip = Rect(
        max(bounds.left, onPage.left.roundToInt()),
        max(bounds.top, onPage.top.roundToInt()),
        min(bounds.right, onPage.right.roundToInt()),
        min(bounds.bottom, onPage.bottom.roundToInt())
    )
    return clip.takeIf { it.left < it.right && it.top < it.bottom }
}

data class HeadPlacement(
    val outputWidthDots: Int,
    val originX: Int
)

data class PageGeometry(
    val displayName: String,
    val widthDots: Int,
    val pageHeightDots: Int,
    val category: M832Protocol.MediaCategory,
    val dpi: Int = M832Protocol.DPI
) {
    val widthInches: Float get() = widthDots / dpi.coerceAtLeast(72).toFloat()
    val heightInches: Float get() = pageHeightDots / dpi.coerceAtLeast(72).toFloat()

    companion object {
        fun fromProfile(profile: M832Protocol.PaperProfile): PageGeometry {
            return PageGeometry(
                displayName = profile.displayName,
                widthDots = profile.widthDots,
                pageHeightDots = profile.pageHeightDots ?: (M832Protocol.DPI * 11),
                category = profile.category,
                dpi = M832Protocol.DPI
            )
        }

        fun fromProfileOption(option: PaperProfileOption): PageGeometry {
            return PageGeometry(
                displayName = option.displayName,
                widthDots = option.widthDots,
                pageHeightDots = option.pageHeightDots ?: (option.dpi * 11),
                category = option.category,
                dpi = option.dpi
            )
        }

        fun fromCustomPreset(
            preset: CustomMediaPreset,
            dpi: Int = M832Protocol.DPI,
            maxWidthDots: Int = M832Protocol.FULL_HEAD_WIDTH_DOTS
        ): PageGeometry {
            return PageGeometry(
                displayName = preset.name,
                widthDots = preset.widthDotsFor(dpi, maxWidthDots),
                pageHeightDots = preset.heightDotsFor(dpi),
                category = preset.category,
                dpi = dpi
            )
        }
    }
}

data class ManualCropRect(
    val left: Float = 0f,
    val top: Float = 0f,
    val right: Float = 1f,
    val bottom: Float = 1f
) {
    fun normalized(): RectF {
        val l = left.coerceIn(0f, 0.9f)
        val t = top.coerceIn(0f, 0.9f)
        val r = right.coerceIn(l + 0.05f, 1f)
        val b = bottom.coerceIn(t + 0.05f, 1f)
        return RectF(l, t, r, b)
    }
}

fun computeLabelPlacement(
    labelWidthDots: Int,
    headWidthDots: Int = M832Protocol.FULL_HEAD_WIDTH_DOTS,
    alignment: M832Protocol.LabelAlignment,
    horizontalOffsetMm: Float,
    dpi: Int = M832Protocol.DPI
): HeadPlacement {
    val offsetPx = (horizontalOffsetMm * dpi / 25.4f).roundToInt()
    if (alignment == M832Protocol.LabelAlignment.NATIVE_AUTO || labelWidthDots >= headWidthDots) {
        return HeadPlacement(outputWidthDots = labelWidthDots, originX = offsetPx)
    }
    val base = when (alignment) {
        M832Protocol.LabelAlignment.LEFT_ON_HEAD -> 0
        M832Protocol.LabelAlignment.CENTER_ON_HEAD -> (headWidthDots - labelWidthDots) / 2
        M832Protocol.LabelAlignment.RIGHT_ON_HEAD -> headWidthDots - labelWidthDots
        M832Protocol.LabelAlignment.NATIVE_AUTO -> 0
    }
    return HeadPlacement(outputWidthDots = headWidthDots, originX = base + offsetPx)
}

/**
 * Page-oriented streaming source for fan-fold sheets (Letter/A4) and die-cut labels (4x6, custom, etc.).
 */
interface PagedSource : AutoCloseable {
    val geometry: PageGeometry
    val outputWidthDots: Int
    val pageHeightDots: Int
    val pageCount: Int

    fun renderPageBand(pageIndex: Int, startY: Int, bandHeight: Int, bitmap: Bitmap)
    fun renderPagePreview(pageIndex: Int, maxLongEdgePx: Int = 1000): Bitmap

    override fun close() {}
}

suspend fun PagedSource.streamToRaster(
    mediaType: M832Protocol.MediaType,
    darkness: M832Protocol.Darkness,
    ditherMode: M832Protocol.DitherMode,
    perPageFeedUnits: Int,
    copies: Int = 1,
    adjustments: M832Protocol.ImageAdjustments = M832Protocol.ImageAdjustments(),
    bandHeight: Int = M832Protocol.DEFAULT_BAND_HEIGHT,
    driver: ThermalProtocolDriver = PhomemoM832Driver,
    autoCutMode: AutoCutMode = AutoCutMode.DISABLED,
    bitOrderOverride: BitOrder? = null,
    emitBytes: suspend (bytes: ByteArray, progress: Float) -> Unit
) {
    val safeCopies = copies.coerceAtLeast(1)
    val totalPages = pageCount * safeCopies
    val bandBitmap = Bitmap.createBitmap(outputWidthDots, bandHeight, Bitmap.Config.ARGB_8888)
    val pixelBuf = IntArray(outputWidthDots * bandHeight)
    try {
        driver.streamPagedJob(
            widthDots = outputWidthDots,
            pageHeightDots = pageHeightDots,
            pageCount = totalPages,
            darkness = darkness,
            mediaType = mediaType,
            perPageFeedUnits = perPageFeedUnits,
            autoCutMode = autoCutMode,
            bitOrderOverride = bitOrderOverride,
            bandHeight = bandHeight,
            ditherMode = ditherMode,
            adjustments = adjustments,
            renderPageBandLuma = { logicalIndex, startY, rows ->
                val actualPage = logicalIndex % pageCount
                bandBitmap.eraseColor(Color.WHITE)
                renderPageBand(actualPage, startY, rows, bandBitmap)
                bandBitmap.getPixels(pixelBuf, 0, outputWidthDots, 0, 0, outputWidthDots, rows)
                val count = rows * outputWidthDots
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

/**
 * Renders multi-page PDFs onto fixed fan-fold sheets or die-cut labels with
 * Carrier Crop Presets (Auto, Full, Top 1/2, Bottom 1/2, Left 1/2, Right 1/2, Manual)
 * and optional page-range / reverse-order filtering.
 */
class PagedPdfSource(
    override val geometry: PageGeometry,
    private val pfd: ParcelFileDescriptor,
    val cropPreset: CropPreset = if (geometry.category == M832Protocol.MediaCategory.LABEL) CropPreset.AUTO_SMART else CropPreset.FULL_PAGE,
    val manualCrop: ManualCropRect = ManualCropRect(),
    pageRangeExpr: String = "",
    reverseOrder: Boolean = false,
    alignment: M832Protocol.LabelAlignment = M832Protocol.LabelAlignment.NATIVE_AUTO,
    horizontalOffsetMm: Float = 0f,
    sheetLengthTrimMm: Float = 0f,
    headWidthDots: Int = M832Protocol.FULL_HEAD_WIDTH_DOTS,
    val fitMode: FitMode = FitMode.FIT,
    val scalePercent: Int = 100
) : PagedSource {

    constructor(
        profile: M832Protocol.PaperProfile,
        pfd: ParcelFileDescriptor,
        smartCropLabel: Boolean = profile.category == M832Protocol.MediaCategory.LABEL,
        alignment: M832Protocol.LabelAlignment = M832Protocol.LabelAlignment.NATIVE_AUTO,
        horizontalOffsetMm: Float = 0f,
        sheetLengthTrimMm: Float = 0f
    ) : this(
        geometry = PageGeometry.fromProfile(profile),
        pfd = pfd,
        cropPreset = if (smartCropLabel && profile.category == M832Protocol.MediaCategory.LABEL) CropPreset.AUTO_SMART else CropPreset.FULL_PAGE,
        alignment = alignment,
        horizontalOffsetMm = horizontalOffsetMm,
        sheetLengthTrimMm = sheetLengthTrimMm
    )

    private data class PageCropInfo(
        val pdfPageIndex: Int,
        val normLeft: Float,
        val normTop: Float,
        val normRight: Float,
        val normBottom: Float,
        val rotate90: Boolean
    ) {
        fun cropRect(pageW: Float, pageH: Float) =
            RectF(normLeft * pageW, normTop * pageH, normRight * pageW, normBottom * pageH)
    }

    private val lock = Any()
    private val renderer = PdfRenderer(pfd)
    private val labelWidthDots = geometry.widthDots
    private val trimPx = (sheetLengthTrimMm * geometry.dpi / 25.4f).roundToInt()

    override val pageHeightDots: Int = (geometry.pageHeightDots + trimPx).coerceAtLeast(120)
    private val placement = if (geometry.category == M832Protocol.MediaCategory.LABEL) {
        computeLabelPlacement(labelWidthDots, headWidthDots, alignment, horizontalOffsetMm, geometry.dpi)
    } else {
        HeadPlacement(labelWidthDots, 0)
    }
    override val outputWidthDots: Int = placement.outputWidthDots
    private val originX: Int = placement.originX

    private val cropInfos: List<PageCropInfo>
    override val pageCount: Int get() = cropInfos.size.coerceAtLeast(1)

    init {
        val rawIndices = M832Protocol.parsePageRange(pageRangeExpr, renderer.pageCount, reverseOrder)
            .ifEmpty { (0 until renderer.pageCount).toList() }

        val list = mutableListOf<PageCropInfo>()
        for (idx in rawIndices) {
            renderer.openPage(idx).use { page ->
                val crop = when (cropPreset) {
                    CropPreset.AUTO_SMART -> detectContentBounds(page)
                    CropPreset.FULL_PAGE -> RectF(0f, 0f, 1f, 1f)
                    CropPreset.TOP_HALF -> RectF(0f, 0f, 1f, 0.5f)
                    CropPreset.BOTTOM_HALF -> RectF(0f, 0.5f, 1f, 1f)
                    CropPreset.LEFT_HALF -> RectF(0f, 0f, 0.5f, 1f)
                    CropPreset.RIGHT_HALF -> RectF(0.5f, 0f, 1f, 1f)
                    CropPreset.MANUAL -> manualCrop.normalized()
                }
                val cropW = (crop.right - crop.left) * page.width
                val cropH = (crop.bottom - crop.top) * page.height
                val rotate = geometry.category == M832Protocol.MediaCategory.LABEL &&
                    cropW > cropH * 1.08f && labelWidthDots < pageHeightDots
                list.add(PageCropInfo(idx, crop.left, crop.top, crop.right, crop.bottom, rotate))
            }
        }
        cropInfos = list
    }

    override fun renderPageBand(pageIndex: Int, startY: Int, bandHeight: Int, bitmap: Bitmap) {
        synchronized(lock) {
            val canvas = Canvas(bitmap)
            canvas.drawColor(Color.WHITE)
            if (pageIndex !in cropInfos.indices) return

            val info = cropInfos[pageIndex]
            val inset = if (geometry.category == M832Protocol.MediaCategory.LABEL) 16 else 0

            renderer.openPage(info.pdfPageIndex).use { page ->
                val dstRect = RectF(
                    (originX + inset).toFloat(),
                    (inset - startY).toFloat(),
                    (originX + labelWidthDots - inset).toFloat(),
                    (pageHeightDots - inset - startY).toFloat()
                )
                val matrix = buildPageMatrix(page.width.toFloat(), page.height.toFloat(), info, dstRect)

                val clipLeft = (originX + inset).coerceIn(0, outputWidthDots)
                val clipRight = (originX + labelWidthDots - inset).coerceIn(clipLeft, outputWidthDots)
                val clipTop = max(0, inset - startY)
                val clipBottom = min(bandHeight, pageHeightDots - inset - startY).coerceAtLeast(clipTop)
                val crop = info.cropRect(page.width.toFloat(), page.height.toFloat())
                clipToCrop(Rect(clipLeft, clipTop, clipRight, clipBottom), matrix, crop)?.let { clip ->
                    page.render(bitmap, clip, matrix, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                }
            }
        }
    }

    override fun renderPagePreview(pageIndex: Int, maxLongEdgePx: Int): Bitmap {
        val safeIdx = pageIndex.coerceIn(0, (cropInfos.size - 1).coerceAtLeast(0))
        val scale = min(
            maxLongEdgePx.toFloat() / max(labelWidthDots, pageHeightDots).toFloat(),
            1f
        )
        val outW = (labelWidthDots * scale).roundToInt().coerceAtLeast(100)
        val outH = (pageHeightDots * scale).roundToInt().coerceAtLeast(100)
        val bmp = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        synchronized(lock) {
            val canvas = Canvas(bmp)
            canvas.drawColor(Color.WHITE)
            if (safeIdx < cropInfos.size) {
                val info = cropInfos[safeIdx]
                val inset = if (geometry.category == M832Protocol.MediaCategory.LABEL) 16f * scale else 0f
                renderer.openPage(info.pdfPageIndex).use { page ->
                    val insetI = inset.roundToInt()
                    val dstRect = RectF(inset, inset, outW - inset, outH - inset)
                    val matrix = buildPageMatrix(page.width.toFloat(), page.height.toFloat(), info, dstRect)
                    val crop = info.cropRect(page.width.toFloat(), page.height.toFloat())
                    clipToCrop(Rect(insetI, insetI, outW - insetI, outH - insetI), matrix, crop)?.let { clip ->
                        page.render(bmp, clip, matrix, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    }
                }
            }
        }
        return bmp
    }

    private fun buildPageMatrix(
        pageW: Float,
        pageH: Float,
        info: PageCropInfo,
        dstRect: RectF
    ): Matrix {
        if (!info.rotate90) {
            return buildFittedMatrix(info.cropRect(pageW, pageH), dstRect, fitMode, scalePercent)
        }
        val mRot = Matrix().apply {
            postRotate(90f)
            postTranslate(pageH, 0f)
        }
        val srcRot = RectF(
            pageH - info.normBottom * pageH,
            info.normLeft * pageW,
            pageH - info.normTop * pageH,
            info.normRight * pageW
        )
        val mFit = buildFittedMatrix(srcRot, dstRect, fitMode, scalePercent)
        return Matrix(mRot).apply { postConcat(mFit) }
    }

    private fun detectContentBounds(page: PdfRenderer.Page): RectF {
        val thumbW = 320
        val thumbH = ((page.height.toDouble() / page.width.toDouble()) * thumbW).roundToInt().coerceIn(32, 900)
        val thumb = Bitmap.createBitmap(thumbW, thumbH, Bitmap.Config.ARGB_8888)
        return try {
            thumb.eraseColor(Color.WHITE)
            page.render(thumb, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            findBitmapContentBoundsNorm(thumb)
        } finally {
            thumb.recycle()
        }
    }

    override fun close() {
        synchronized(lock) {
            runCatching { renderer.close() }
            runCatching { pfd.close() }
        }
    }
}

/**
 * Renders a single image onto a fixed fan-fold sheet or die-cut label with crop preset and alignment.
 */
class PagedImageSource(
    override val geometry: PageGeometry,
    private val sourceBitmap: Bitmap,
    cropPreset: CropPreset = if (geometry.category == M832Protocol.MediaCategory.LABEL) CropPreset.AUTO_SMART else CropPreset.FULL_PAGE,
    manualCrop: ManualCropRect = ManualCropRect(),
    alignment: M832Protocol.LabelAlignment = M832Protocol.LabelAlignment.NATIVE_AUTO,
    horizontalOffsetMm: Float = 0f,
    sheetLengthTrimMm: Float = 0f,
    headWidthDots: Int = M832Protocol.FULL_HEAD_WIDTH_DOTS,
    val fitMode: FitMode = FitMode.FIT,
    val scalePercent: Int = 100
) : PagedSource {

    private val labelWidthDots = geometry.widthDots
    private val trimPx = (sheetLengthTrimMm * geometry.dpi / 25.4f).roundToInt()

    override val pageHeightDots: Int = (geometry.pageHeightDots + trimPx).coerceAtLeast(120)
    private val placement = if (geometry.category == M832Protocol.MediaCategory.LABEL) {
        computeLabelPlacement(labelWidthDots, headWidthDots, alignment, horizontalOffsetMm, geometry.dpi)
    } else {
        HeadPlacement(labelWidthDots, 0)
    }
    override val outputWidthDots: Int = placement.outputWidthDots
    private val originX: Int = placement.originX
    override val pageCount: Int = 1

    private val cropNorm: RectF = when (cropPreset) {
        CropPreset.AUTO_SMART -> findBitmapContentBoundsNorm(sourceBitmap)
        CropPreset.FULL_PAGE -> RectF(0f, 0f, 1f, 1f)
        CropPreset.TOP_HALF -> RectF(0f, 0f, 1f, 0.5f)
        CropPreset.BOTTOM_HALF -> RectF(0f, 0.5f, 1f, 1f)
        CropPreset.LEFT_HALF -> RectF(0f, 0f, 0.5f, 1f)
        CropPreset.RIGHT_HALF -> RectF(0.5f, 0f, 1f, 1f)
        CropPreset.MANUAL -> manualCrop.normalized()
    }

    private val rotate90: Boolean = run {
        val cropW = (cropNorm.right - cropNorm.left) * sourceBitmap.width
        val cropH = (cropNorm.bottom - cropNorm.top) * sourceBitmap.height
        geometry.category == M832Protocol.MediaCategory.LABEL &&
            cropW > cropH * 1.08f && labelWidthDots < pageHeightDots
    }

    private val drawPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    override fun renderPageBand(pageIndex: Int, startY: Int, bandHeight: Int, bitmap: Bitmap) {
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)
        val inset = if (geometry.category == M832Protocol.MediaCategory.LABEL) 16 else 0
        val dstRect = RectF(
            (originX + inset).toFloat(),
            (inset - startY).toFloat(),
            (originX + labelWidthDots - inset).toFloat(),
            (pageHeightDots - inset - startY).toFloat()
        )
        val clipLeft = (originX + inset).coerceIn(0, outputWidthDots)
        val clipRight = (originX + labelWidthDots - inset).coerceIn(clipLeft, outputWidthDots)
        val clipTop = max(0, inset - startY)
        val clipBottom = min(bandHeight, pageHeightDots - inset - startY).coerceAtLeast(clipTop)
        drawCropped(canvas, Rect(clipLeft, clipTop, clipRight, clipBottom), buildImageMatrix(dstRect))
    }

    override fun renderPagePreview(pageIndex: Int, maxLongEdgePx: Int): Bitmap {
        val scale = min(maxLongEdgePx.toFloat() / max(labelWidthDots, pageHeightDots).toFloat(), 1f)
        val outW = (labelWidthDots * scale).roundToInt().coerceAtLeast(100)
        val outH = (pageHeightDots * scale).roundToInt().coerceAtLeast(100)
        val bmp = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.WHITE)
        val inset = if (geometry.category == M832Protocol.MediaCategory.LABEL) 16f * scale else 0f
        val dstRect = RectF(inset, inset, outW - inset, outH - inset)
        val insetI = inset.roundToInt()
        drawCropped(canvas, Rect(insetI, insetI, outW - insetI, outH - insetI), buildImageMatrix(dstRect))
        return bmp
    }

    private fun drawCropped(canvas: Canvas, bounds: Rect, matrix: Matrix) {
        val w = sourceBitmap.width
        val h = sourceBitmap.height
        val crop = RectF(cropNorm.left * w, cropNorm.top * h, cropNorm.right * w, cropNorm.bottom * h)
        val clip = clipToCrop(bounds, matrix, crop) ?: return
        canvas.save()
        canvas.clipRect(clip)
        canvas.drawBitmap(sourceBitmap, matrix, drawPaint)
        canvas.restore()
    }

    private fun buildImageMatrix(dstRect: RectF): Matrix {
        val w = sourceBitmap.width.toFloat()
        val h = sourceBitmap.height.toFloat()
        if (!rotate90) {
            val src = RectF(cropNorm.left * w, cropNorm.top * h, cropNorm.right * w, cropNorm.bottom * h)
            return buildFittedMatrix(src, dstRect, fitMode, scalePercent)
        }
        val mRot = Matrix().apply {
            postRotate(90f)
            postTranslate(h, 0f)
        }
        val srcRot = RectF(
            h - cropNorm.bottom * h,
            cropNorm.left * w,
            h - cropNorm.top * h,
            cropNorm.right * w
        )
        val mFit = buildFittedMatrix(srcRot, dstRect, fitMode, scalePercent)
        return Matrix(mRot).apply { postConcat(mFit) }
    }

    override fun close() {
        if (!sourceBitmap.isRecycled) sourceBitmap.recycle()
    }

    companion object {
        suspend fun fromUri(
            resolver: ContentResolver,
            uri: Uri,
            geometry: PageGeometry,
            cropPreset: CropPreset,
            manualCrop: ManualCropRect,
            alignment: M832Protocol.LabelAlignment,
            horizontalOffsetMm: Float,
            sheetLengthTrimMm: Float,
            maxSourceDimension: Int = 4096,
            headWidthDots: Int = M832Protocol.FULL_HEAD_WIDTH_DOTS,
            fitMode: FitMode = FitMode.FIT,
            scalePercent: Int = 100
        ): PagedImageSource = withContext(Dispatchers.IO) {
            val oriented = ImageUriDecoder.decodeOriented(resolver, uri, maxSourceDimension)

            PagedImageSource(
                geometry = geometry,
                sourceBitmap = oriented,
                cropPreset = cropPreset,
                manualCrop = manualCrop,
                alignment = alignment,
                horizontalOffsetMm = horizontalOffsetMm,
                sheetLengthTrimMm = sheetLengthTrimMm,
                headWidthDots = headWidthDots,
                fitMode = fitMode,
                scalePercent = scalePercent
            )
        }
    }
}

class LabelCalibrationSource(
    override val geometry: PageGeometry,
    private val alignment: M832Protocol.LabelAlignment = M832Protocol.LabelAlignment.NATIVE_AUTO,
    private val horizontalOffsetMm: Float = 0f,
    headWidthDots: Int = M832Protocol.FULL_HEAD_WIDTH_DOTS
) : PagedSource {
    constructor(
        profile: M832Protocol.PaperProfile = M832Protocol.PaperProfile.LABEL_4X6,
        alignment: M832Protocol.LabelAlignment = M832Protocol.LabelAlignment.NATIVE_AUTO,
        horizontalOffsetMm: Float = 0f,
        headWidthDots: Int = M832Protocol.FULL_HEAD_WIDTH_DOTS
    ) : this(
        geometry = PageGeometry.fromProfile(profile),
        alignment = alignment,
        horizontalOffsetMm = horizontalOffsetMm,
        headWidthDots = headWidthDots
    )

    private val labelW = geometry.widthDots
    override val pageHeightDots: Int = geometry.pageHeightDots
    private val placement = computeLabelPlacement(labelW, headWidthDots, alignment, horizontalOffsetMm, geometry.dpi)
    override val outputWidthDots: Int = placement.outputWidthDots
    private val originX: Int = placement.originX
    override val pageCount: Int = 1

    override fun renderPageBand(pageIndex: Int, startY: Int, bandHeight: Int, bitmap: Bitmap) {
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)
        canvas.save()
        canvas.translate(originX.toFloat(), -startY.toFloat())
        drawLabelTest(canvas, labelW.toFloat(), pageHeightDots.toFloat())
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
        drawLabelTest(canvas, labelW.toFloat(), pageHeightDots.toFloat())
        return bmp
    }

    private fun drawLabelTest(canvas: Canvas, w: Float, h: Float) {
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            style = Paint.Style.STROKE
            strokeWidth = 6f
        }
        val m = 20f
        canvas.drawRect(m, m, w - m, h - m, stroke)

        val tick = 60f
        canvas.drawLine(m, m + tick, m + tick, m, stroke)
        canvas.drawLine(w - m - tick, m, w - m, m + tick, stroke)
        canvas.drawLine(m, h - m - tick, m + tick, h - m, stroke)
        canvas.drawLine(w - m - tick, h - m, w - m, h - m - tick, stroke)

        val title = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = (w * 0.055f).coerceIn(28f, 68f)
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText(geometry.displayName.uppercase(), w / 2f, h * 0.16f, title)

        val info = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = (w * 0.032f).coerceIn(20f, 38f)
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText("${labelW}x${pageHeightDots}px • ${geometry.dpi} DPI", w / 2f, h * 0.24f, info)
        canvas.drawText("Align: ${alignment.name}", w / 2f, h * 0.30f, info)
        canvas.drawText("Offset: ${"%.1f".format(horizontalOffsetMm)} mm", w / 2f, h * 0.35f, info)

        val fill = Paint().apply { color = Color.BLACK; style = Paint.Style.FILL }
        val barTop = h * 0.44f
        val barBottom = h * 0.72f
        val barLeft = w * 0.14f
        val barRight = w * 0.86f
        val widths = intArrayOf(6, 3, 12, 3, 6, 9, 3, 6, 3, 12, 6, 3, 9, 3, 6, 12, 3, 6)
        var cx = barLeft
        var idx = 0
        while (cx < barRight) {
            val bw = (widths[idx % widths.size] * (w / 1200f)).coerceAtLeast(2f)
            if (idx % 2 == 0 && cx + bw <= barRight) {
                canvas.drawRect(cx, barTop, cx + bw, barBottom, fill)
            }
            cx += bw
            idx++
        }
        canvas.drawText("BARCODE SHARPNESS TEST", w / 2f, h * 0.80f, info)
    }
}

class FanFoldCalibrationSource(
    override val geometry: PageGeometry,
    private val mediaType: M832Protocol.MediaType = M832Protocol.MediaType.BLACK_MARK,
    private val lengthTrimMm: Float = 0f
) : PagedSource {
    constructor(
        profile: M832Protocol.PaperProfile = M832Protocol.PaperProfile.FANFOLD_LETTER,
        mediaType: M832Protocol.MediaType = M832Protocol.MediaType.BLACK_MARK,
        lengthTrimMm: Float = 0f
    ) : this(
        geometry = PageGeometry.fromProfile(profile),
        mediaType = mediaType,
        lengthTrimMm = lengthTrimMm
    )

    override val outputWidthDots: Int = geometry.widthDots
    private val trimPx = (lengthTrimMm * geometry.dpi / 25.4f).roundToInt()
    override val pageHeightDots: Int = (geometry.pageHeightDots + trimPx).coerceAtLeast(120)
    override val pageCount: Int = 1

    override fun renderPageBand(pageIndex: Int, startY: Int, bandHeight: Int, bitmap: Bitmap) {
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)
        canvas.save()
        canvas.translate(0f, -startY.toFloat())
        drawSheetTest(canvas, outputWidthDots.toFloat(), pageHeightDots.toFloat())
        canvas.restore()
    }

    override fun renderPagePreview(pageIndex: Int, maxLongEdgePx: Int): Bitmap {
        val scale = min(maxLongEdgePx.toFloat() / max(outputWidthDots, pageHeightDots).toFloat(), 1f)
        val outW = (outputWidthDots * scale).roundToInt().coerceAtLeast(100)
        val outH = (pageHeightDots * scale).roundToInt().coerceAtLeast(100)
        val bmp = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.WHITE)
        canvas.scale(scale, scale)
        drawSheetTest(canvas, outputWidthDots.toFloat(), pageHeightDots.toFloat())
        return bmp
    }

    private fun drawSheetTest(canvas: Canvas, w: Float, h: Float) {
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            style = Paint.Style.STROKE
            strokeWidth = 8f
        }
        val m = 24f
        canvas.drawRect(m, m, w - m, h - m, stroke)

        val title = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = 72f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val sub = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = 42f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText("^ TOP PERFORATION EDGE ^", w / 2f, 110f, sub)
        canvas.drawText("FAN-FOLD SHEET TEST", w / 2f, h * 0.45f, title)
        canvas.drawText(geometry.displayName, w / 2f, h * 0.51f, sub)
        canvas.drawText("Mode: ${mediaType.displayName}", w / 2f, h * 0.56f, sub)
        canvas.drawText("Size: ${outputWidthDots}x${pageHeightDots}px (Trim ${"%.1f".format(lengthTrimMm)}mm)", w / 2f, h * 0.61f, sub)
        canvas.drawText("v BOTTOM PERFORATION EDGE v", w / 2f, h - 70f, sub)
    }
}

internal fun findBitmapContentBoundsNorm(bmp: Bitmap): RectF {
    val w = bmp.width
    val h = bmp.height
    if (w <= 0 || h <= 0) return RectF(0f, 0f, 1f, 1f)

    val step = max(1, max(w, h) / 360)
    var minX = w
    var minY = h
    var maxX = -1
    var maxY = -1
    val row = IntArray(w)

    var y = 0
    while (y < h) {
        bmp.getPixels(row, 0, w, 0, y, w, 1)
        var x = 0
        while (x < w) {
            if (M832Protocol.argbToLuma(row[x]) < 245) {
                if (x < minX) minX = x
                if (x > maxX) maxX = x
                if (y < minY) minY = y
                if (y > maxY) maxY = y
            }
            x += step
        }
        y += step
    }

    if (maxX < minX || maxY < minY) {
        return RectF(0f, 0f, 1f, 1f)
    }
    val pad = 0.012f
    return RectF(
        ((minX.toFloat() / w) - pad).coerceIn(0f, 0.95f),
        ((minY.toFloat() / h) - pad).coerceIn(0f, 0.95f),
        (((maxX + step).toFloat() / w) + pad).coerceIn(0.05f, 1f),
        (((maxY + step).toFloat() / h) + pad).coerceIn(0.05f, 1f)
    )
}
