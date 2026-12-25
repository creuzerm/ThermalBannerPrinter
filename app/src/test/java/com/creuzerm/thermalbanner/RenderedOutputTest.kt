package com.creuzerm.thermalbanner

import android.graphics.Bitmap
import android.graphics.Color
import android.media.ExifInterface
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.creuzerm.thermalbanner.protocol.M832Protocol
import com.creuzerm.thermalbanner.render.BandSource
import com.creuzerm.thermalbanner.render.BannerBorderStyle
import com.creuzerm.thermalbanner.render.BannerTextStyle
import com.creuzerm.thermalbanner.render.ImageUriDecoder
import com.creuzerm.thermalbanner.render.LabelMakerConfig
import com.creuzerm.thermalbanner.render.LabelMakerSource
import com.creuzerm.thermalbanner.render.LabelTemplate
import com.creuzerm.thermalbanner.render.PageGeometry
import com.creuzerm.thermalbanner.render.TextBannerConfig
import com.creuzerm.thermalbanner.render.TextBannerSource
import com.creuzerm.thermalbanner.render.TextPrintMode
import com.creuzerm.thermalbanner.render.streamToRaster
import com.creuzerm.thermalbanner.protocol.DriverRegistry
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import java.io.ByteArrayOutputStream
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith

/** Checks real pixels: what is drawn, not just the maths behind it. */
@RunWith(AndroidJUnit4::class)
class RenderedOutputTest {

    @get:Rule
    val tempDir = TemporaryFolder()

    private val pocketWidth = 384

    private fun pixels(bmp: Bitmap) = IntArray(bmp.width * bmp.height).also {
        bmp.getPixels(it, 0, bmp.width, 0, 0, bmp.width, bmp.height)
    }

    private fun darkCount(pixels: IntArray) = pixels.count { Color.red(it) < 128 }

    private fun renderAll(source: BandSource, bandHeight: Int): IntArray {
        val out = IntArray(source.widthDots * source.totalHeightDots)
        val band = Bitmap.createBitmap(source.widthDots, bandHeight, Bitmap.Config.ARGB_8888)
        var y = 0
        while (y < source.totalHeightDots) {
            val rows = minOf(bandHeight, source.totalHeightDots - y)
            band.eraseColor(Color.WHITE)
            source.renderBand(y, rows, band)
            band.getPixels(out, y * source.widthDots, source.widthDots, 0, 0, source.widthDots, rows)
            y += rows
        }
        return out
    }

    @Test
    fun bannerAndNote_looksTheSameWhateverTheBandSize() {
        for (mode in TextPrintMode.entries) {
            TextBannerSource(pocketWidth, TextBannerConfig(text = "Hi there", printMode = mode), 203).use { source ->
                val small = renderAll(source, 64)
                val large = renderAll(source, 256)
                assertTrue("$mode drew nothing", darkCount(large) > 500)
                // Anti-aliasing at band edges may shift a few pixels; a visible seam would shift many.
                val different = small.indices.count { (Color.red(small[it]) < 128) != (Color.red(large[it]) < 128) }
                assertTrue("$mode differs in $different dots", different < large.size / 1000)
            }
        }
    }

    @Test
    fun outlineLetters_useLessInkThanSolid() {
        fun ink(style: BannerTextStyle) = TextBannerSource(
            pocketWidth, TextBannerConfig(text = "HELLO", textStyle = style, borderStyle = BannerBorderStyle.NONE), 203
        ).use { darkCount(renderAll(it, 256)) }
        assertTrue(ink(BannerTextStyle.OUTLINE) < ink(BannerTextStyle.SOLID))
    }

    @Test
    fun fourStripText_drawsFourDifferentStripsOfTheSameLength() {
        // TODO T-14: the fourth strip used to be a copy of the third.
        fun strip(tiles: Int, index: Int) = TextBannerSource(
            pocketWidth, TextBannerConfig(text = "HI", verticalTiles = tiles, tileIndex = index), 203
        )
        val strips = (0..3).map { index -> strip(4, index).use { renderAll(it, 256) } }
        assertEquals("Strips must line up when taped together", 1, strips.map { it.size }.toSet().size)
        for ((index, strip) in strips.withIndex()) assertTrue("Strip ${index + 1} is blank", darkCount(strip) > 500)
        for (a in 0..3) for (b in a + 1..3) assertFalse("Strips ${a + 1} and ${b + 1} match", strips[a].contentEquals(strips[b]))
        val three = strip(3, 0).use { it.lengthFeet }
        assertTrue("4× letters are bigger, so the banner is longer", strip(4, 0).use { it.lengthFeet } > three)
    }

    @Test
    fun aMessageTooLongForTheRoll_isShrunkInsteadOfLosingItsEnds() {
        val config = TextBannerConfig(text = "W".repeat(120), verticalTiles = 4, tileIndex = 1, borderStyle = BannerBorderStyle.NONE)
        TextBannerSource(pocketWidth, config, 203).use { source ->
            assertEquals(32f, source.lengthFeet, 0.5f)
            fun inkAt(startY: Int): Int {
                val band = Bitmap.createBitmap(pocketWidth, 64, Bitmap.Config.ARGB_8888)
                source.renderBand(startY, 64, band)
                // Leaves out the small seam ticks at both edges, so only letters count.
                return pixels(band).withIndex().count { (i, p) -> i % pocketWidth in 24 until pocketWidth - 24 && Color.red(p) < 128 }
            }
            assertEquals("The first letter is cut off", 0, inkAt(0))
            assertEquals("The last letter is cut off", 0, inkAt(source.totalHeightDots - 64))
            assertTrue("Nothing printed in the middle", (0..9).sumOf { inkAt(source.totalHeightDots / 2 + it * 64) } > 0)
        }
    }

    @Test
    fun fixedLength_isHonouredAndNotesGrowWithText() {
        TextBannerSource(pocketWidth, TextBannerConfig(autoLength = false, fixedLengthFeet = 2f), 203).use {
            assertEquals(2f, it.lengthFeet, 0.02f)
        }
        fun noteLength(lines: Int) = TextBannerSource(
            pocketWidth, TextBannerConfig(text = List(lines) { "Line $it" }.joinToString("\n"), printMode = TextPrintMode.NOTE), 203
        ).use { it.totalHeightDots }
        assertTrue(noteLength(10) > noteLength(2))
    }

    @Test
    fun streamedBanner_sendsExactlyTheEstimatedBytesOnEveryDriver() = runBlocking {
        for (template in DriverRegistry.templates) {
            val driver = DriverRegistry.driverFor(template.protocolFamily)
            TextBannerSource(pocketWidth, TextBannerConfig(text = "OK"), template.dpi).use { source ->
                val out = ByteArrayOutputStream()
                source.streamToRaster(
                    darkness = M832Protocol.Darkness.DEFAULT, blockMode = template.blockMode,
                    ditherMode = M832Protocol.DitherMode.THRESHOLD, tearFeedUnits = 2,
                    driver = driver, autoCutMode = template.autoCutMode
                ) { bytes, _ -> out.write(bytes) }
                val estimate = driver.estimateJobBytes(
                    source.widthDots, source.totalHeightDots, template.blockMode,
                    M832Protocol.Darkness.DEFAULT, 2, template.autoCutMode
                )
                assertEquals(template.id, estimate, out.size().toLong())
            }
        }
    }

    private fun scan(config: LabelMakerConfig): String {
        val geometry = PageGeometry.fromProfile(M832Protocol.PaperProfile.LABEL_4X6)
        val bmp = LabelMakerSource(geometry, config).use { it.renderPagePreview(0, 1800) }
        val source = RGBLuminanceSource(bmp.width, bmp.height, pixels(bmp))
        return MultiFormatReader().decode(
            BinaryBitmap(HybridBinarizer(source)), mapOf(DecodeHintType.TRY_HARDER to true)
        ).text
    }

    @Test
    fun printedCodes_actuallyScan() {
        assertEquals("https://example.com/a", scan(LabelMakerConfig(LabelTemplate.QR_TEXT, payload = "https://example.com/a")))
        assertEquals("ABC-123", scan(LabelMakerConfig(LabelTemplate.BARCODE_128, payload = "ABC-123")))
        assertEquals(
            "WIFI:T:WPA;S:Home\\;Net;P:a\\,b\\\\c;;",
            scan(LabelMakerConfig(LabelTemplate.WIFI_QR, wifiSsid = "Home;Net", wifiPassword = "a,b\\c"))
        )
    }

    @Test
    fun everyLabelTemplate_drawsOnEverySize() {
        val sizes = M832Protocol.PaperProfile.entries.filter { it.category == M832Protocol.MediaCategory.LABEL }
        for (template in LabelTemplate.entries) for (size in sizes) {
            LabelMakerSource(PageGeometry.fromProfile(size), LabelMakerConfig(template)).use {
                assertTrue("$template on $size is blank", darkCount(pixels(it.renderPagePreview(0, 600))) > 100)
            }
        }
    }

    private fun imageUri(width: Int, height: Int): Uri {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(Color.WHITE)
        for (x in 0 until width / 2) for (y in 0 until height) bmp.setPixel(x, y, Color.BLACK)
        val file = tempDir.newFile("img_${width}x${height}_${System.nanoTime()}.png")
        file.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return Uri.fromFile(file)
    }

    private val resolver get() = ApplicationProvider.getApplicationContext<android.content.Context>().contentResolver

    @Test
    fun pictures_openAtFullSizeAndHugeOnesAreShrunk() {
        val normal = ImageUriDecoder.decodeOriented(resolver, imageUri(80, 40))
        assertEquals(80 to 40, normal.width to normal.height)
        assertEquals(Color.BLACK, normal.getPixel(5, 5))
        assertEquals(Color.WHITE, normal.getPixel(75, 5))
        val big = ImageUriDecoder.decodeOriented(resolver, imageUri(400, 100), maxSourceDimension = 100)
        assertTrue("Decoded ${big.width} wide", big.width <= 200)
    }

    @Test
    fun aFileThatIsNotAPicture_failsCleanly() {
        val file = tempDir.newFile("bad.png").apply { writeText("not a picture") }
        assertThrows(IllegalArgumentException::class.java) { ImageUriDecoder.decodeOriented(resolver, Uri.fromFile(file)) }
        assertThrows(IllegalArgumentException::class.java) {
            ImageUriDecoder.decodeOriented(resolver, Uri.fromFile(File("/no/such/file.png")))
        }
    }

    @Test
    fun photosTakenSideways_areTurnedUpright() {
        fun turned(orientation: Int): Bitmap {
            val src = Bitmap.createBitmap(2, 1, Bitmap.Config.ARGB_8888)
            src.setPixel(0, 0, Color.BLACK)
            src.setPixel(1, 0, Color.WHITE)
            return ImageUriDecoder.applyOrientation(src, orientation)
        }
        assertArrayEquals(intArrayOf(Color.BLACK, Color.WHITE), pixels(turned(ExifInterface.ORIENTATION_NORMAL)))
        assertArrayEquals(intArrayOf(Color.WHITE, Color.BLACK), pixels(turned(ExifInterface.ORIENTATION_ROTATE_180)))
        turned(ExifInterface.ORIENTATION_ROTATE_90).let {
            assertEquals(1 to 2, it.width to it.height)
            assertArrayEquals(intArrayOf(Color.BLACK, Color.WHITE), pixels(it))
        }
    }
}
