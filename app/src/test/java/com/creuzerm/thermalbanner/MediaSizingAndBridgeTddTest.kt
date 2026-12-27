package com.creuzerm.thermalbanner

import android.graphics.Color
import com.creuzerm.thermalbanner.data.CropPreset
import com.creuzerm.thermalbanner.render.BannerTextStyle
import com.creuzerm.thermalbanner.render.NormalizedCrop
import com.creuzerm.thermalbanner.render.alignTrimmedPages
import com.creuzerm.thermalbanner.render.findInkBounds
import com.creuzerm.thermalbanner.render.ParsedSystemMediaSize
import com.creuzerm.thermalbanner.render.PixelCropRect
import com.creuzerm.thermalbanner.render.TextPassStyle
import com.creuzerm.thermalbanner.render.buildBannerPrintUnits
import com.creuzerm.thermalbanner.render.SystemPrintLengthMode
import com.creuzerm.thermalbanner.render.buildBannerTextPasses
import com.creuzerm.thermalbanner.render.clampBannerLengthFeet
import com.creuzerm.thermalbanner.render.clampScalePercent
import com.creuzerm.thermalbanner.render.computeBannerStrokeMetrics
import com.creuzerm.thermalbanner.render.computeCroppedPixelRect
import com.creuzerm.thermalbanner.render.computeFittedBounds
import com.creuzerm.thermalbanner.render.linesSinceRestAfterStrip
import com.creuzerm.thermalbanner.render.restsBeforeNextStrip
import com.creuzerm.thermalbanner.render.computeSampleSize
import com.creuzerm.thermalbanner.render.computeTileIndices
import com.creuzerm.thermalbanner.render.parseSystemMediaSizeId
import com.creuzerm.thermalbanner.render.pickedBannerLengthFeet
import com.creuzerm.thermalbanner.render.resolveStaticCrop
import com.creuzerm.thermalbanner.render.startsAtPickedLength
import com.creuzerm.thermalbanner.render.styleTrackingBonus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaSizingAndBridgeTddTest {

    @Test
    fun clampBannerLengthFeet_snapsToQuarterFootStepsWithinBounds() {
        assertEquals(0.25f, clampBannerLengthFeet(0.05f), 0.001f)
        assertEquals(0.50f, clampBannerLengthFeet(0.45f), 0.001f)
        assertEquals(1.25f, clampBannerLengthFeet(1.24f), 0.001f)
        assertEquals(32.0f, clampBannerLengthFeet(99.0f), 0.001f)
    }

    @Test
    fun clampScalePercent_boundsBetween25And150() {
        assertEquals(25, clampScalePercent(0))
        assertEquals(75, clampScalePercent(75))
        assertEquals(150, clampScalePercent(300))
    }

    @Test
    fun computeSampleSize_powersOfTwoKeepDimensionWithinLimit() {
        assertEquals(1, computeSampleSize(3000, 2000, 4096))
        assertEquals(2, computeSampleSize(6000, 4000, 4096))
        assertEquals(4, computeSampleSize(12000, 4000, 4096))
        assertEquals(1, computeSampleSize(0, 0, 4096))
    }

    @Test
    fun parseSystemMediaSizeId_handlesBannerRollProfileAndCustomTokens() {
        assertEquals(
            ParsedSystemMediaSize.BannerLengthFeet(0.5f),
            parseSystemMediaSizeId("BANNER_6IN")
        )
        assertEquals(
            ParsedSystemMediaSize.BannerLengthFeet(3.0f),
            parseSystemMediaSizeId("BANNER_3FT")
        )
        assertEquals(
            ParsedSystemMediaSize.BannerLengthFeet(32.0f),
            parseSystemMediaSizeId("BANNER_32FT")
        )
        assertEquals(
            ParsedSystemMediaSize.RollWidth("58mm"),
            parseSystemMediaSizeId("ROLL_58mm")
        )
        assertEquals(
            ParsedSystemMediaSize.PaperProfileId("LABEL_4X6"),
            parseSystemMediaSizeId("PROFILE_LABEL_4X6")
        )
        assertEquals(
            ParsedSystemMediaSize.CustomPresetId("preset_1"),
            parseSystemMediaSizeId("CUSTOM_preset_1")
        )
        assertNull(parseSystemMediaSizeId(null))
        assertNull(parseSystemMediaSizeId("  "))
        assertNull(parseSystemMediaSizeId("UNKNOWN_XYZ"))
    }

    @Test
    fun pickedBannerLength_isKnownForEverySizeThatIsALengthOfRoll() {
        assertEquals(10f, pickedBannerLengthFeet(parseSystemMediaSizeId("BANNER_10FT")))
        assertEquals(0.5f, pickedBannerLengthFeet(parseSystemMediaSizeId("BANNER_6IN")))
        assertEquals(3f, pickedBannerLengthFeet(parseSystemMediaSizeId("ROLL_58mm")))
        for (other in listOf("STD_LETTER", "PROFILE_LABEL_4X6", "CUSTOM_preset_1", null)) {
            assertNull(other, pickedBannerLengthFeet(parseSystemMediaSizeId(other)))
        }
    }

    @Test
    fun pickedBannerLength_isForcedOnlyWhenAskedForAndOnlyOnOnePage() {
        assertTrue(startsAtPickedLength(SystemPrintLengthMode.PICKED_LENGTH, 10f, pageCount = 1))
        assertFalse(startsAtPickedLength(SystemPrintLengthMode.KEEP_SHAPE, 10f, pageCount = 1))
        assertFalse("Several pages must not be squashed", startsAtPickedLength(SystemPrintLengthMode.PICKED_LENGTH, 10f, pageCount = 3))
        assertFalse("Page count unknown", startsAtPickedLength(SystemPrintLengthMode.PICKED_LENGTH, 10f, pageCount = 0))
        assertFalse(startsAtPickedLength(SystemPrintLengthMode.PICKED_LENGTH, null, pageCount = 1))
    }

    @Test
    fun computeFittedBounds_respectsFitFillAndScalePercent() {
        // 200x100 source into 400x400 destination
        val fit100 = computeFittedBounds(200f, 100f, 0f, 0f, 400f, 400f, fillAndCrop = false, scalePercent = 100)
        assertEquals(0f, fit100.left, 0.01f)
        assertEquals(100f, fit100.top, 0.01f)
        assertEquals(400f, fit100.width, 0.01f)
        assertEquals(200f, fit100.height, 0.01f)

        val fill100 = computeFittedBounds(200f, 100f, 0f, 0f, 400f, 400f, fillAndCrop = true, scalePercent = 100)
        assertEquals(-200f, fill100.left, 0.01f)
        assertEquals(0f, fill100.top, 0.01f)
        assertEquals(800f, fill100.width, 0.01f)
        assertEquals(400f, fill100.height, 0.01f)

        val fit50 = computeFittedBounds(200f, 100f, 0f, 0f, 400f, 400f, fillAndCrop = false, scalePercent = 50)
        assertEquals(100f, fit50.left, 0.01f)
        assertEquals(150f, fit50.top, 0.01f)
        assertEquals(200f, fit50.width, 0.01f)
        assertEquals(100f, fit50.height, 0.01f)
    }

    @Test
    fun parseSystemMediaSizeId_parsesStandardFullPageAndPhotoSizes() {
        assertEquals(
            ParsedSystemMediaSize.StandardPage("STD_LETTER"),
            parseSystemMediaSizeId("STD_LETTER")
        )
        assertEquals(
            ParsedSystemMediaSize.StandardPage("STD_PHOTO_4X6"),
            parseSystemMediaSizeId("STD_PHOTO_4X6")
        )
        assertEquals(
            ParsedSystemMediaSize.StandardPage("STD_SQUARE"),
            parseSystemMediaSizeId("STD_SQUARE")
        )
    }

    @Test
    fun resolveStaticCrop_returnsNormalizedRectsAndClampsManual() {
        assertNull(resolveStaticCrop(CropPreset.AUTO_SMART))
        assertEquals(NormalizedCrop(0f, 0f, 1f, 1f), resolveStaticCrop(CropPreset.FULL_PAGE))
        assertEquals(NormalizedCrop(0f, 0f, 1f, 0.5f), resolveStaticCrop(CropPreset.TOP_HALF))
        assertEquals(NormalizedCrop(0f, 0.5f, 1f, 1f), resolveStaticCrop(CropPreset.BOTTOM_HALF))
        assertEquals(NormalizedCrop(0f, 0f, 0.5f, 1f), resolveStaticCrop(CropPreset.LEFT_HALF))
        assertEquals(NormalizedCrop(0.5f, 0f, 1f, 1f), resolveStaticCrop(CropPreset.RIGHT_HALF))

        val clamped = resolveStaticCrop(CropPreset.MANUAL, manualLeft = 0.95f, manualTop = -0.2f, manualRight = 0.5f, manualBottom = 1.5f)
        assertEquals(0.90f, clamped!!.left, 0.001f)
        assertEquals(0.0f, clamped.top, 0.001f)
        assertEquals(0.95f, clamped.right, 0.001f)
        assertEquals(1.0f, clamped.bottom, 0.001f)
    }

    @Test
    fun computeCroppedPixelRect_clampsEdgesAndTinyBitmaps() {
        assertEquals(
            PixelCropRect(250, 100, 500, 400),
            computeCroppedPixelRect(1000, 800, NormalizedCrop(0.25f, 0.125f, 0.75f, 0.625f))
        )
        val tiny = computeCroppedPixelRect(1, 1, NormalizedCrop(0.9f, 0.9f, 0.95f, 0.95f))
        assertTrue(tiny.width >= 1 && tiny.height >= 1)
        assertTrue(tiny.x + tiny.width <= 1 && tiny.y + tiny.height <= 1)
    }

    @Test
    fun computeTileIndices_handlesAllOrSingleStripsAcrossFourTiles() {
        assertEquals(listOf(0), computeTileIndices(verticalTiles = 1, printAllTiles = true, tileIndex = 0))
        assertEquals(listOf(0, 1, 2, 3), computeTileIndices(verticalTiles = 4, printAllTiles = true, tileIndex = 2))
        assertEquals(listOf(0, 1, 2, 3), computeTileIndices(verticalTiles = 9, printAllTiles = true, tileIndex = 0))
        assertEquals(listOf(2), computeTileIndices(verticalTiles = 4, printAllTiles = false, tileIndex = 2))
        assertEquals(listOf(3), computeTileIndices(verticalTiles = 4, printAllTiles = false, tileIndex = 10))
    }

    /** Prints [strips] in order and lists the ones that wait for the printhead first. */
    private fun restsBefore(strips: List<Int>, every: Int): List<Int> {
        var sinceRest = 0
        return strips.withIndex().mapNotNull { (index, lines) ->
            val rests = restsBeforeNextStrip(sinceRest, lines, every)
            if (rests) sinceRest = 0
            sinceRest = linesSinceRestAfterStrip(sinceRest, lines, every)
            index.takeIf { rests }
        }
    }

    @Test
    fun cooldown_countsAcrossStripsSoShortOnesStillRest() {
        assertEquals("No pauses when cooldown is off", emptyList<Int>(), restsBefore(listOf(900, 900, 900, 900), every = 0))
        assertEquals("Each strip nearly uses up the distance", listOf(1, 2, 3), restsBefore(listOf(900, 900, 900, 900), every = 1000))
        assertEquals("Three short strips fit in one distance", listOf(3), restsBefore(listOf(300, 300, 300, 300), every = 1000))
        assertEquals("Long strips pause by themselves, then once more between", listOf(1), restsBefore(listOf(2500, 2500), every = 1000))
        assertEquals("A strip as long as the distance is due a rest", listOf(1, 2), restsBefore(listOf(1000, 1000, 1000), every = 1000))
        assertEquals("So is an exact multiple", listOf(1), restsBefore(listOf(3000, 200), every = 1000))
        assertEquals("One strip never waits before it starts", emptyList<Int>(), restsBefore(listOf(5000), every = 1000))
    }

    @Test
    fun outlineTextPasses_usesOuterStrokePlusWhiteKnockoutFillToEliminateOverlappingContours() {
        val solidMetrics = computeBannerStrokeMetrics(BannerTextStyle.SOLID, textSizePx = 800f)
        val solidPasses = buildBannerTextPasses(BannerTextStyle.SOLID, textSizePx = 800f)
        assertEquals(0f, solidMetrics.horizontalBleedPx, 0.001f)
        assertEquals(0f, styleTrackingBonus(BannerTextStyle.SOLID), 0.001f)
        assertEquals(1, solidPasses.size)
        assertEquals(TextPassStyle.FILL, solidPasses[0].style)
        assertEquals(Color.BLACK, solidPasses[0].colorArgb)
        assertEquals(0f, solidPasses[0].strokeWidthPx, 0.001f)

        val outlineMetrics = computeBannerStrokeMetrics(BannerTextStyle.OUTLINE, textSizePx = 1000f)
        val outlinePasses = buildBannerTextPasses(BannerTextStyle.OUTLINE, textSizePx = 1000f)
        assertEquals(2, outlinePasses.size)
        assertEquals(TextPassStyle.STROKE, outlinePasses[0].style)
        assertEquals(Color.BLACK, outlinePasses[0].colorArgb)
        assertTrue(outlinePasses[0].strokeWidthPx > 0f)
        assertEquals(outlineMetrics.horizontalBleedPx * 2f, outlinePasses[0].strokeWidthPx, 0.001f)
        assertEquals(TextPassStyle.FILL, outlinePasses[1].style)
        assertEquals(Color.WHITE, outlinePasses[1].colorArgb)
        assertEquals(0f, outlinePasses[1].strokeWidthPx, 0.001f)

        val doubleMetrics = computeBannerStrokeMetrics(BannerTextStyle.DOUBLE_OUTLINE, textSizePx = 1000f)
        val doublePasses = buildBannerTextPasses(BannerTextStyle.DOUBLE_OUTLINE, textSizePx = 1000f)
        assertEquals(3, doublePasses.size)
        assertEquals(TextPassStyle.STROKE, doublePasses[0].style)
        assertEquals(Color.BLACK, doublePasses[0].colorArgb)
        assertEquals(TextPassStyle.STROKE, doublePasses[1].style)
        assertEquals(Color.WHITE, doublePasses[1].colorArgb)
        assertEquals(TextPassStyle.FILL, doublePasses[2].style)
        assertEquals(Color.BLACK, doublePasses[2].colorArgb)
        assertTrue(doubleMetrics.outerStrokeWidthPx > doubleMetrics.innerGapStrokeWidthPx)
        assertTrue(doubleMetrics.innerGapStrokeWidthPx > 0f)
        assertEquals(doubleMetrics.outerStrokeWidthPx, doublePasses[0].strokeWidthPx, 0.001f)
        assertEquals(doubleMetrics.innerGapStrokeWidthPx, doublePasses[1].strokeWidthPx, 0.001f)
        assertEquals(0f, doublePasses[2].strokeWidthPx, 0.001f)
    }

    @Test
    fun outlineStrokeMetrics_scalesCleanlyAcrossPocketWideAndMegaBanners() {
        val pocket = computeBannerStrokeMetrics(BannerTextStyle.OUTLINE, textSizePx = 55f, tiles = 1)
        assertEquals(1.5f, pocket.horizontalBleedPx, 0.001f)
        assertEquals(3.0f, pocket.outerStrokeWidthPx, 0.001f)

        val wide = computeBannerStrokeMetrics(BannerTextStyle.OUTLINE, textSizePx = 1675f, tiles = 1)
        assertEquals(28f, wide.horizontalBleedPx, 0.001f)
        assertEquals(56f, wide.outerStrokeWidthPx, 0.001f)

        val mega2 = computeBannerStrokeMetrics(BannerTextStyle.OUTLINE, textSizePx = 3400f, tiles = 2)
        assertEquals(56f, mega2.horizontalBleedPx, 0.001f)
        assertEquals(112f, mega2.outerStrokeWidthPx, 0.001f)

        val mega3 = computeBannerStrokeMetrics(BannerTextStyle.OUTLINE, textSizePx = 5200f, tiles = 3)
        assertEquals(84f, mega3.horizontalBleedPx, 0.001f)
        assertEquals(168f, mega3.outerStrokeWidthPx, 0.001f)

        val mega4 = computeBannerStrokeMetrics(BannerTextStyle.OUTLINE, textSizePx = 7000f, tiles = 4)
        assertEquals(112f, mega4.horizontalBleedPx, 0.001f)
        assertEquals(224f, mega4.outerStrokeWidthPx, 0.001f)

        assertEquals(0f, styleTrackingBonus(BannerTextStyle.SOLID), 0.001f)
        assertTrue(styleTrackingBonus(BannerTextStyle.OUTLINE) > 0f)
        assertTrue(styleTrackingBonus(BannerTextStyle.DOUBLE_OUTLINE) > styleTrackingBonus(BannerTextStyle.OUTLINE))
    }

    @Test
    fun buildBannerPrintUnits_repeatsStripsAcrossCopiesInOrder() {
        val single = buildBannerPrintUnits(tileIndices = listOf(0), copies = 1)
        assertEquals(1, single.size)
        assertEquals(0, single[0].copyIndex)
        assertEquals(1, single[0].totalCopies)
        assertEquals(0, single[0].tileIndex)
        assertEquals(0, single[0].stripPosition)
        assertEquals(1, single[0].totalStripsPerCopy)

        val multiCopy = buildBannerPrintUnits(tileIndices = listOf(0), copies = 3)
        assertEquals(listOf(0, 1, 2), multiCopy.map { it.copyIndex })
        assertEquals(listOf(0, 0, 0), multiCopy.map { it.tileIndex })
        assertTrue(multiCopy.all { it.totalCopies == 3 && it.totalStripsPerCopy == 1 })

        val tiledMultiCopy = buildBannerPrintUnits(tileIndices = listOf(0, 1), copies = 2)
        assertEquals(4, tiledMultiCopy.size)
        assertEquals(listOf(0 to 0, 0 to 1, 1 to 0, 1 to 1), tiledMultiCopy.map { it.copyIndex to it.tileIndex })
        assertEquals(listOf(0, 1, 0, 1), tiledMultiCopy.map { it.stripPosition })
        assertTrue(tiledMultiCopy.all { it.totalCopies == 2 && it.totalStripsPerCopy == 2 })

        val clampedLow = buildBannerPrintUnits(tileIndices = emptyList(), copies = 0)
        assertEquals(1, clampedLow.size)
        assertEquals(0, clampedLow[0].tileIndex)
        assertEquals(1, clampedLow[0].totalCopies)

        val clampedHigh = buildBannerPrintUnits(tileIndices = listOf(2), copies = 999)
        assertEquals(50, clampedHigh.size)
        assertEquals(49, clampedHigh.last().copyIndex)
        assertEquals(50, clampedHigh.last().totalCopies)
    }

    @Test
    fun findInkBounds_isExactAndFindsNothingOnABlankPage() {
        // One black dot column at x=40..42, rows 10..19, on a 100 x 50 page.
        val bounds = findInkBounds(100, 50) { y, row ->
            row.fill(-1)
            if (y in 10..19) for (x in 40..42) row[x] = 0xFF000000.toInt()
        }
        assertEquals(NormalizedCrop(0.40f, 0.20f, 0.43f, 0.40f), bounds)
        assertNull(findInkBounds(100, 50) { _, row -> row.fill(-1) })
    }

    @Test
    fun alignTrimmedPages_enlargesEveryPageEqually() {
        val pages = listOf(NormalizedCrop(0.2f, 0.1f, 0.7f, 0.9f), NormalizedCrop(0.4f, 0.1f, 0.8f, 0.2f))
        assertEquals(
            listOf(NormalizedCrop(0.2f, 0.1f, 0.8f, 0.9f), NormalizedCrop(0.2f, 0.1f, 0.8f, 0.2f)),
            alignTrimmedPages(pages)
        )
        assertEquals(
            "A blank page must not turn trimming off for the rest",
            listOf(NormalizedCrop(0.2f, 0.1f, 0.7f, 0.9f), NormalizedCrop(0.2f, 0f, 0.7f, 1f)),
            alignTrimmedPages(listOf(pages[0], null))
        )
        assertEquals(listOf(NormalizedCrop(0f, 0f, 1f, 1f)), alignTrimmedPages(listOf(null)))
    }
}
