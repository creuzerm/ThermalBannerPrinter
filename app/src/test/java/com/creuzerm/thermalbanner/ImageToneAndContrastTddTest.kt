package com.creuzerm.thermalbanner

import com.creuzerm.thermalbanner.protocol.M832Protocol
import com.creuzerm.thermalbanner.protocol.StreamingMonochromeEncoder
import com.creuzerm.thermalbanner.render.ImageToneAnalyzer
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ImageToneAndContrastTddTest {

    private fun buildSyntheticImage(
        width: Int,
        height: Int,
        pixelAt: (x: Int, y: Int) -> Int
    ): IntArray {
        val pixels = IntArray(width * height)
        for (y in 0 until height) {
            for (x in 0 until width) {
                pixels[y * width + x] = pixelAt(x, y)
            }
        }
        return pixels
    }

    @Test
    fun adjustLuma_whiteClipForcesLightGraysToPureWhiteBeforeInvert() {
        val clipAdj = M832Protocol.ImageAdjustments(whiteClip = 215)
        assertFalse(clipAdj.isLumaIdentity)
        assertTrue(clipAdj.isRemoveBackgroundEnabled)
        assertEquals(255, M832Protocol.adjustLuma(232, clipAdj))
        assertEquals(255, M832Protocol.adjustLuma(215, clipAdj))
        assertEquals(214, M832Protocol.adjustLuma(214, clipAdj))
        assertEquals(20, M832Protocol.adjustLuma(20, clipAdj))

        val invertedClip = M832Protocol.ImageAdjustments(invert = true, whiteClip = 215)
        assertEquals(0, M832Protocol.adjustLuma(232, invertedClip))
        assertEquals(255 - 100, M832Protocol.adjustLuma(100, invertedClip))

        val offAdj = M832Protocol.ImageAdjustments(whiteClip = 255)
        assertTrue(offAdj.isLumaIdentity)
        assertFalse(offAdj.isRemoveBackgroundEnabled)
    }

    @Test
    fun floydSteinberg_whiteClipEliminatesCreamBackgroundSpeckle() {
        val width = 128
        val rows = 16
        val rawCreamRow = IntArray(width) { 232 }

        val defaultEncoder = StreamingMonochromeEncoder(width, M832Protocol.DitherMode.FLOYD_STEINBERG)
        var rawBlackDots = 0
        repeat(rows) {
            val rawPacked = defaultEncoder.encodeLumaRow(rawCreamRow.copyOf())
            rawBlackDots += rawPacked.sumOf { Integer.bitCount(it.toInt() and 0xFF) }
        }
        assertTrue("Expected cream (232) to dither into muddy black dots without whiteClip", rawBlackDots > 0)

        val clipAdj = M832Protocol.ImageAdjustments(whiteClip = 215)
        val clippedRow = IntArray(width) { M832Protocol.adjustLuma(rawCreamRow[it], clipAdj) }
        val cleanEncoder = StreamingMonochromeEncoder(width, M832Protocol.DitherMode.FLOYD_STEINBERG)
        var cleanBlackDots = 0
        repeat(rows) {
            val cleanPacked = cleanEncoder.encodeLumaRow(clippedRow.copyOf())
            cleanBlackDots += cleanPacked.sumOf { Integer.bitCount(it.toInt() and 0xFF) }
        }
        assertEquals("Expected clipped background to emit zero black dots", 0, cleanBlackDots)
    }

    @Test
    fun grayPercentAndWhiteClipConversions_roundTripAndClamp() {
        assertEquals(0, ImageToneAnalyzer.whiteClipToGrayPercent(255))
        assertEquals(255, ImageToneAnalyzer.grayPercentToWhiteClip(0))

        assertEquals(50, ImageToneAnalyzer.whiteClipToGrayPercent(128))
        assertEquals(128, ImageToneAnalyzer.grayPercentToWhiteClip(50))

        // Out-of-range inputs clamp safely to 0..50% / 128..255
        assertEquals(50, ImageToneAnalyzer.whiteClipToGrayPercent(40))
        assertEquals(128, ImageToneAnalyzer.grayPercentToWhiteClip(80))
        assertEquals(255, ImageToneAnalyzer.grayPercentToWhiteClip(-10))

        for (pct in listOf(0, 10, 20, 30, 40, 50)) {
            val clip = ImageToneAnalyzer.grayPercentToWhiteClip(pct)
            val roundTripped = ImageToneAnalyzer.whiteClipToGrayPercent(clip)
            assertTrue("Expected round-trip within 1% for $pct%, got $roundTripped%", kotlin.math.abs(pct - roundTripped) <= 1)
        }
    }

    @Test
    fun autoContrast_creamOffWhiteFlyerForcesBackgroundWhiteAndPopsText() {
        val w = 64
        val h = 64
        val pixels = buildSyntheticImage(w, h) { x, y ->
            if (x in 16..47 && y in 24..39) 20 else 232
        }
        val stats = ImageToneAnalyzer.computeStats(pixels, w, h)
        val result = ImageToneAnalyzer.computeAutoContrast(stats)

        assertNotNull(result.detectedBackgroundLuma)
        assertTrue("Expected contrast pop >= 1.3x", result.adjustments.contrast >= 1.3f)
        assertEquals(255, M832Protocol.adjustLuma(232, result.adjustments))
        val textLuma = M832Protocol.adjustLuma(20, result.adjustments)
        assertTrue("Expected dark text to map to deep black (<= 8), was $textLuma", textLuma <= 8)
    }

    @Test
    fun autoContrast_pastelLessThan50PercentGrayBackgroundClearedWhileKeepingMidtonesVisible() {
        val w = 64
        val h = 64
        val pixels = buildSyntheticImage(w, h) { x, y ->
            when {
                x in 18..45 && y in 20..26 -> 25 // dark text
                x in 18..45 && y in 30..44 -> 85 // midtone illustration
                else -> 155 // ~39% gray / pastel background (<50% gray)
            }
        }
        val stats = ImageToneAnalyzer.computeStats(pixels, w, h)
        val result = ImageToneAnalyzer.computeAutoContrast(stats)

        assertEquals(255, M832Protocol.adjustLuma(155, result.adjustments))
        assertEquals(0, M832Protocol.adjustLuma(25, result.adjustments))
        val artLuma = M832Protocol.adjustLuma(85, result.adjustments)
        assertTrue("Expected midtone art (85) to stay visible (< 220), was $artLuma", artLuma < 220)
    }

    @Test
    fun autoContrast_heavyLightGrayBackgroundClearedWithoutDroppingBelow50PercentFloor() {
        val w = 64
        val h = 64
        val pixels = buildSyntheticImage(w, h) { x, y ->
            if (x in 16..47 && y in 20..44) 15 else 140
        }
        val stats = ImageToneAnalyzer.computeStats(pixels, w, h)
        val result = ImageToneAnalyzer.computeAutoContrast(stats)

        assertTrue("whiteClip must respect 50% gray floor (>= 128)", result.adjustments.whiteClip >= ImageToneAnalyzer.MIN_WHITE_CLIP)
        assertEquals(255, M832Protocol.adjustLuma(140, result.adjustments))
        assertEquals(0, M832Protocol.adjustLuma(15, result.adjustments))
    }

    @Test
    fun autoContrast_pdfWithWhiteMarginsAndInteriorCreamCardDetectsInteriorCard() {
        val w = 64
        val h = 64
        val pixels = buildSyntheticImage(w, h) { x, y ->
            when {
                x < 8 || x >= 56 || y < 8 || y >= 56 -> 255 // white PDF margin
                x in 20..43 && y in 24..39 -> 20 // dark text
                else -> 185 // interior cream/gray card
            }
        }
        val stats = ImageToneAnalyzer.computeStats(pixels, w, h)
        val result = ImageToneAnalyzer.computeAutoContrast(stats)

        assertNotNull(result.detectedBackgroundLuma)
        assertEquals(255, M832Protocol.adjustLuma(185, result.adjustments))
        val textLuma = M832Protocol.adjustLuma(20, result.adjustments)
        assertTrue("Expected dark text to map to deep black (<= 8), was $textLuma", textLuma <= 8)
    }

    @Test
    fun autoContrast_sparseFaintSketchOnCreamPaperPopsForeground() {
        val w = 100
        val h = 100
        // ~4% faint pencil strokes (115) on 96% cream paper (230)
        val pixels = buildSyntheticImage(w, h) { x, y ->
            if (x in 40..59 && y in 40..59) 115 else 230
        }
        val stats = ImageToneAnalyzer.computeStats(pixels, w, h)
        val result = ImageToneAnalyzer.computeAutoContrast(stats)

        assertEquals(255, M832Protocol.adjustLuma(230, result.adjustments))
        val strokeLuma = M832Protocol.adjustLuma(115, result.adjustments)
        assertTrue("Expected faint pencil stroke (115) to darken significantly (< 80), was $strokeLuma", strokeLuma < 80)
    }

    @Test
    fun autoContrast_highContrastBwAndDarkAndUniformImagesHandledSafely() {
        // High-contrast B&W
        val bwPixels = buildSyntheticImage(32, 32) { x, _ -> if (x < 16) 0 else 255 }
        val bwResult = ImageToneAnalyzer.computeAutoContrast(ImageToneAnalyzer.computeStats(bwPixels, 32, 32))
        assertTrue(bwResult.adjustments.contrast >= ImageToneAnalyzer.MIN_POP_CONTRAST)
        assertEquals(0, M832Protocol.adjustLuma(0, bwResult.adjustments))
        assertEquals(255, M832Protocol.adjustLuma(255, bwResult.adjustments))

        // Very dark photo (p95 < 128)
        val darkPixels = buildSyntheticImage(32, 32) { x, _ -> 20 + (x * 80 / 31) }
        val darkResult = ImageToneAnalyzer.computeAutoContrast(ImageToneAnalyzer.computeStats(darkPixels, 32, 32))
        assertNull(darkResult.detectedBackgroundLuma)
        assertTrue("Dark image should lift brightness > 0", darkResult.adjustments.brightness > 0)
        assertEquals(ImageToneAnalyzer.WHITE_CLIP_OFF, darkResult.adjustments.whiteClip)

        // Uniform solid image + preserves invert/mirror flags
        val uniformPixels = IntArray(32 * 32) { 210 }
        val base = M832Protocol.ImageAdjustments(invert = true, mirrorHorizontal = true)
        val uniformResult = ImageToneAnalyzer.computeAutoContrast(
            ImageToneAnalyzer.computeStats(uniformPixels, 32, 32),
            base = base
        )
        assertTrue(uniformResult.adjustments.invert)
        assertTrue(uniformResult.adjustments.mirrorHorizontal)
        assertEquals(ImageToneAnalyzer.MIN_POP_CONTRAST, uniformResult.adjustments.contrast, 0.01f)
    }

    @Test
    fun suggestRemoveBackgroundWhiteClip_adaptsToDetectedBgAndToneSettingsOrFallsBack() {
        assertEquals(
            ImageToneAnalyzer.DEFAULT_REMOVE_BG_WHITE_CLIP,
            ImageToneAnalyzer.suggestRemoveBackgroundWhiteClip(null)
        )

        val pureWhitePixels = buildSyntheticImage(32, 32) { x, y ->
            if (x in 10..20 && y in 10..20) 10 else 255
        }
        val pureWhiteStats = ImageToneAnalyzer.computeStats(pureWhitePixels, 32, 32)
        assertEquals(
            ImageToneAnalyzer.DEFAULT_REMOVE_BG_WHITE_CLIP,
            ImageToneAnalyzer.suggestRemoveBackgroundWhiteClip(pureWhiteStats)
        )

        val creamPixels = buildSyntheticImage(32, 32) { x, y ->
            if (x in 10..20 && y in 10..20) 15 else 220
        }
        val creamStats = ImageToneAnalyzer.computeStats(creamPixels, 32, 32)
        val clipNeutral = ImageToneAnalyzer.suggestRemoveBackgroundWhiteClip(creamStats)
        assertEquals(255, M832Protocol.adjustLuma(220, M832Protocol.ImageAdjustments(whiteClip = clipNeutral)))

        val tonedAdj = M832Protocol.ImageAdjustments(brightness = -15, contrast = 1.4f)
        val clipToned = ImageToneAnalyzer.suggestRemoveBackgroundWhiteClip(creamStats, tonedAdj)
        assertEquals(255, M832Protocol.adjustLuma(220, tonedAdj.copy(whiteClip = clipToned)))
    }

    @Test
    fun computeStats_handlesEmptyDimensionsAndCountsBorderPixels() {
        val emptyStats = ImageToneAnalyzer.computeStats(IntArray(0), 0, 0)
        assertEquals(0, emptyStats.totalPixels)
        assertEquals(0, emptyStats.borderPixels)

        // 16x16 grid -> borderX = 1, borderY = 1 -> 14x14 = 196 interior, 256 - 196 = 60 border pixels
        val pixels = IntArray(16 * 16) { 200 }
        val stats = ImageToneAnalyzer.computeStats(pixels, 16, 16)
        assertEquals(256, stats.totalPixels)
        assertEquals(60, stats.borderPixels)
        assertEquals(256, stats.fullHistogram[200])
        assertEquals(60, stats.borderHistogram[200])
    }

    @Test
    fun autoContrast_isIdempotentWhenReappliedWithSameStats() {
        val w = 64
        val h = 64
        val pixels = buildSyntheticImage(w, h) { x, y ->
            if (x in 16..47 && y in 20..44) 24 else 218
        }
        val stats = ImageToneAnalyzer.computeStats(pixels, w, h)
        val first = ImageToneAnalyzer.computeAutoContrast(stats)
        val second = ImageToneAnalyzer.computeAutoContrast(stats, base = first.adjustments)
        assertEquals(first.adjustments, second.adjustments)
    }

    @Test
    fun streamRasterJob_appliesWhiteClipEndToEndForCreamBanner() = runBlocking {
        val widthDots = 128
        val totalHeightDots = 16
        val expectedBytes = M832Protocol.estimateJobBytes(
            widthDots = widthDots,
            totalHeightDots = totalHeightDots,
            blockMode = M832Protocol.BlockMode.SEAMLESS,
            darkness = M832Protocol.Darkness.DEFAULT,
            tearFeedUnits = 3
        )
        val headerPrefixLen = M832Protocol.buildHeader(
            M832Protocol.Darkness.DEFAULT,
            M832Protocol.MediaType.CONTINUOUS
        ).size + M832Protocol.buildRasterBlockHeader(widthDots / 8, totalHeightDots).size
        val footerLen = M832Protocol.buildFooter(3).size

        suspend fun runJob(adj: M832Protocol.ImageAdjustments): ByteArray {
            val out = java.io.ByteArrayOutputStream()
            M832Protocol.streamRasterJob(
                widthDots = widthDots,
                totalHeightDots = totalHeightDots,
                darkness = M832Protocol.Darkness.DEFAULT,
                blockMode = M832Protocol.BlockMode.SEAMLESS,
                tearFeedUnits = 3,
                bandHeight = 8,
                ditherMode = M832Protocol.DitherMode.FLOYD_STEINBERG,
                adjustments = adj,
                renderBandLuma = { _, rows -> IntArray(rows * widthDots) { 232 } },
                emitBytes = { bytes, _ -> out.write(bytes) }
            )
            return out.toByteArray()
        }

        val rawJob = runJob(M832Protocol.ImageAdjustments())
        assertEquals(expectedBytes, rawJob.size.toLong())
        val rawRaster = rawJob.copyOfRange(headerPrefixLen, rawJob.size - footerLen)
        assertTrue("Expected non-zero black dots in unclipped cream raster", rawRaster.any { it.toInt() != 0 })

        val clippedJob = runJob(M832Protocol.ImageAdjustments(whiteClip = 215))
        assertEquals(expectedBytes, clippedJob.size.toLong())
        val clippedRaster = clippedJob.copyOfRange(headerPrefixLen, clippedJob.size - footerLen)
        assertTrue("Expected all-zero (pure white) raster payload with whiteClip=215", clippedRaster.all { it.toInt() == 0 })
    }
}
