package com.creuzerm.thermalbanner

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.creuzerm.thermalbanner.data.CropPreset
import com.creuzerm.thermalbanner.icons.CachedIconRef
import com.creuzerm.thermalbanner.icons.IconSpriteCache
import com.creuzerm.thermalbanner.icons.IconThermalStyle
import com.creuzerm.thermalbanner.protocol.DriverRegistry
import com.creuzerm.thermalbanner.protocol.M832Protocol
import com.creuzerm.thermalbanner.render.CalibrationStripSource
import com.creuzerm.thermalbanner.render.ImageBannerSource
import com.creuzerm.thermalbanner.render.LabelCalibrationSource
import com.creuzerm.thermalbanner.render.PageGeometry
import com.creuzerm.thermalbanner.render.PagedImageSource
import com.creuzerm.thermalbanner.render.buildPdfBannerLogicalMatrix
import com.creuzerm.thermalbanner.render.clipPdfBannerRegion
import com.creuzerm.thermalbanner.render.renderAdjustedTonePreviewBitmap
import com.creuzerm.thermalbanner.render.renderThermalPreviewBitmap
import com.creuzerm.thermalbanner.render.streamToRaster
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith

/** Checks real pixels for pictures, sheets, stickers, and icons. */
@RunWith(AndroidJUnit4::class)
class PictureAndIconOutputTest {

    @get:Rule
    val tempDir = TemporaryFolder()

    private val label = PageGeometry.fromProfile(M832Protocol.PaperProfile.LABEL_4X6)

    /** Black left half, white right half. */
    private fun halfBlack(width: Int, height: Int): Bitmap =
        Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.WHITE)
            for (x in 0 until width / 2) for (y in 0 until height) setPixel(x, y, Color.BLACK)
        }

    private fun darkShare(bmp: Bitmap): Float {
        val px = IntArray(bmp.width * bmp.height)
        bmp.getPixels(px, 0, bmp.width, 0, 0, bmp.width, bmp.height)
        return px.count { Color.alpha(it) > 127 && Color.red(it) < 128 } / px.size.toFloat()
    }

    @Test
    fun cropPreset_keepsOnlyTheChosenHalf() {
        fun dark(preset: CropPreset) = PagedImageSource(label, halfBlack(400, 600), cropPreset = preset)
            .use { darkShare(it.renderPagePreview(0, 600)) }
        assertTrue("left half should be black", dark(CropPreset.LEFT_HALF) > 0.3f)
        assertTrue("right half should be blank", dark(CropPreset.RIGHT_HALF) < 0.02f)
    }

    @Test
    fun printedBands_alsoLeaveOutTheCroppedAwayPart() {
        // A half-page crop on its side must not leak the other half into the paper margins either.
        for ((w, h) in listOf(400 to 600, 900 to 300)) {
            PagedImageSource(label, halfBlack(w, h), cropPreset = CropPreset.RIGHT_HALF).use { source ->
                var y = 0
                while (y < source.pageHeightDots) {
                    val band = Bitmap.createBitmap(source.outputWidthDots, 256, Bitmap.Config.ARGB_8888)
                    source.renderPageBand(0, y, minOf(256, source.pageHeightDots - y), band)
                    assertTrue("${w}x$h band at $y", darkShare(band) < 0.02f)
                    y += 256
                }
            }
        }
    }

    @Test
    fun widePictureBanner_turnsSidewaysAndComesOutLonger() {
        fun length(rotate: Boolean) = ImageBannerSource(384, halfBlack(400, 100), rotate, dpi = 203).use { it.totalHeightDots }
        assertEquals(1536, length(true))
        assertEquals(96, length(false))
    }

    @Test
    fun megaBannerStrips_areDifferentPartsOfThePicture() {
        // Not rotated, two strips: the picture's black half is one strip and its white half the other.
        fun strip(index: Int) = ImageBannerSource(384, halfBlack(400, 400), false, verticalTiles = 2, tileIndex = index, dpi = 203)
            .use {
                val band = Bitmap.createBitmap(it.widthDots, 256, Bitmap.Config.ARGB_8888)
                it.renderBand(0, 256, band)
                darkShare(band)
            }
        val shares = listOf(strip(0), strip(1)).sorted()
        assertTrue("expected one blank and one black strip, got $shares", shares[0] < 0.05f && shares[1] > 0.9f)
    }

    @Test
    fun streamedLabel_sendsExactlyTheEstimatedBytesOnEveryDriver() = runBlocking {
        for (template in DriverRegistry.templates) {
            val driver = DriverRegistry.driverFor(template.protocolFamily)
            LabelCalibrationSource(label).use { source ->
                val out = ByteArrayOutputStream()
                source.streamToRaster(
                    mediaType = M832Protocol.MediaType.GAP_LABEL, darkness = M832Protocol.Darkness.DEFAULT,
                    ditherMode = M832Protocol.DitherMode.THRESHOLD, perPageFeedUnits = 0, copies = 2,
                    driver = driver, autoCutMode = template.autoCutMode
                ) { bytes, _ -> out.write(bytes) }
                val estimate = driver.estimatePagedJobBytes(
                    widthDots = source.outputWidthDots, pageHeightDots = source.pageHeightDots, pageCount = 2,
                    darkness = M832Protocol.Darkness.DEFAULT, mediaType = M832Protocol.MediaType.GAP_LABEL,
                    perPageFeedUnits = 0, autoCutMode = template.autoCutMode
                )
                assertEquals(template.id, estimate, out.size().toLong())
            }
        }
    }

    @Test
    fun testPrint_drawsSomethingOnEveryPrinterWidth() {
        for (width in DriverRegistry.templates.map { it.headWidthDots }.distinct()) {
            val share = CalibrationStripSource(width, 203).use { darkShare(it.renderPreview(600)) }
            assertTrue("$width dots: dark share $share", share in 0.01f..0.9f)
        }
    }

    @Test
    fun printLookPreview_isOnlyBlackAndWhite() {
        val grey = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.GRAY) }
        val out = renderThermalPreviewBitmap(grey, M832Protocol.DitherMode.FLOYD_STEINBERG, M832Protocol.ImageAdjustments())
        val px = IntArray(64 * 64).also { out.getPixels(it, 0, 64, 0, 0, 64, 64) }
        assertTrue(px.all { it == Color.BLACK || it == Color.WHITE })
        assertTrue("mid grey should be a mix of dots", darkShare(out) in 0.3f..0.7f)
    }

    @Test
    fun cleanBackgroundInvertAndMirror_changeThePreview() {
        val pale = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.rgb(220, 220, 220)) }
        val cleaned = renderAdjustedTonePreviewBitmap(pale, M832Protocol.ImageAdjustments(whiteClip = 200))
        assertEquals(Color.WHITE, cleaned.getPixel(8, 8))
        val source = halfBlack(16, 16)
        val inverted = renderAdjustedTonePreviewBitmap(source, M832Protocol.ImageAdjustments(invert = true))
        assertEquals(Color.WHITE, inverted.getPixel(0, 0))
        val mirrored = renderAdjustedTonePreviewBitmap(source, M832Protocol.ImageAdjustments(mirrorHorizontal = true))
        assertEquals(Color.WHITE, mirrored.getPixel(0, 0))
        assertEquals(Color.BLACK, mirrored.getPixel(15, 0))
    }

    @Test
    fun pdfBannerCropClip_excludesMarginsWhenZoomedOut() {
        val logicalMatrix = buildPdfBannerLogicalMatrix(
            cropLeftPx = 100f,
            cropTopPx = 100f,
            scaleX = 2f,
            scaleY = 2f,
            originX = 0f,
            originY = 0f,
            contentScale = 0.5f,
            drawYScaleFactor = 0.5f,
            scaleCenterX = 200f,
            scaleCenterY = 300f
        )
        val clip = clipPdfBannerRegion(
            bounds = Rect(0, 0, 400, 600),
            logicalToDest = logicalMatrix,
            cropLeftPx = 100f,
            cropTopPx = 100f,
            cropWidthPx = 200f,
            cropHeightPx = 300f
        )
        assertEquals(Rect(100, 150, 300, 450), clip)
        assertNull(
            clipPdfBannerRegion(
                bounds = Rect(0, 0, 90, 600),
                logicalToDest = logicalMatrix,
                cropLeftPx = 100f,
                cropTopPx = 100f,
                cropWidthPx = 200f,
                cropHeightPx = 300f
            )
        )
    }

    @Test
    fun icons_drawInEveryStyleFromSvgAndPng() {
        val svg = tempDir.newFile("icon.svg").apply {
            writeText("""<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 10 10"><rect x="2" y="2" width="6" height="6"/></svg>""")
        }
        val png = tempDir.newFile("icon.png")
        png.outputStream().use { halfBlack(40, 40).compress(Bitmap.CompressFormat.PNG, 100, it) }
        IconSpriteCache().use { cache ->
            for (ref in listOf(
                CachedIconRef("a", svg.path, "image/svg+xml", "Square"), CachedIconRef("b", png.path, "image/png", "Half")
            )) {
                val ink = IconThermalStyle.entries.associateWith { darkShare(cache.getOrRender(ref, 100, it)!!) }
                assertTrue("${ref.displayName} $ink", ink.values.all { it > 0.02f })
                assertTrue("${ref.displayName} $ink", ink.getValue(IconThermalStyle.OUTLINE) < ink.getValue(IconThermalStyle.SOLID))
            }
            assertNull(cache.getOrRender(CachedIconRef("c", "/no/such.svg", "image/svg+xml", "Gone"), 100, IconThermalStyle.SOLID))
            val broken = tempDir.newFile("bad.svg").apply { writeText("not an svg") }
            assertNull(cache.getOrRender(CachedIconRef("d", broken.path, "image/svg+xml", "Bad"), 100, IconThermalStyle.SOLID))
        }
    }
}
