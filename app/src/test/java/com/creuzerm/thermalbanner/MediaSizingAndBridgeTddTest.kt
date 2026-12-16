package com.creuzerm.thermalbanner

import com.creuzerm.thermalbanner.data.CropPreset
import com.creuzerm.thermalbanner.render.NormalizedCrop
import com.creuzerm.thermalbanner.render.ParsedSystemMediaSize
import com.creuzerm.thermalbanner.render.PixelCropRect
import com.creuzerm.thermalbanner.render.clampBannerLengthFeet
import com.creuzerm.thermalbanner.render.clampScalePercent
import com.creuzerm.thermalbanner.render.computeCroppedPixelRect
import com.creuzerm.thermalbanner.render.computeFittedBounds
import com.creuzerm.thermalbanner.render.computeSampleSize
import com.creuzerm.thermalbanner.render.computeTileIndices
import com.creuzerm.thermalbanner.render.parseSystemMediaSizeId
import com.creuzerm.thermalbanner.render.resolveStaticCrop
import org.junit.Assert.assertEquals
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
}
