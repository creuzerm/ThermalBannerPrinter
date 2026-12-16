package com.creuzerm.thermalbanner

import com.google.zxing.BarcodeFormat
import com.creuzerm.thermalbanner.data.CustomMediaPreset
import com.creuzerm.thermalbanner.protocol.M832Protocol
import com.creuzerm.thermalbanner.protocol.StreamingMonochromeEncoder
import com.creuzerm.thermalbanner.render.LabelBarcodeHelper
import com.creuzerm.thermalbanner.render.computeLabelPlacement
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream

class M832ProtocolTest {

    @Test
    fun header_defaultDarkness_matchesPhomemoTools() {
        val header = M832Protocol.buildHeader(M832Protocol.Darkness.DEFAULT, continuous = true)
        assertArrayEquals(
            byteArrayOf(0x1F, 0x11, 0x0B, 0x1F, 0x11, 0x35, 0x00),
            header
        )
    }

    @Test
    fun header_gapLabelAndBlackMark_emitExactMediaOpcodes() {
        val gap = M832Protocol.buildHeader(M832Protocol.Darkness.DEFAULT, M832Protocol.MediaType.GAP_LABEL)
        assertArrayEquals(byteArrayOf(0x1F, 0x11, 0x0A, 0x1F, 0x11, 0x35, 0x00), gap)

        val blackMark = M832Protocol.buildHeader(M832Protocol.Darkness.DEFAULT, M832Protocol.MediaType.BLACK_MARK)
        assertArrayEquals(byteArrayOf(0x1F, 0x11, 0x26, 0x1F, 0x11, 0x35, 0x00), blackMark)
    }

    @Test
    fun header_darkMode_includesDensityCommand() {
        val header = M832Protocol.buildHeader(M832Protocol.Darkness.DARK, continuous = true)
        assertArrayEquals(
            byteArrayOf(0x1F, 0x11, 0x0B, 0x1F, 0x11, 0x02, 0x04, 0x1F, 0x11, 0x35, 0x00),
            header
        )
    }

    @Test
    fun rasterBlockHeader_encodesLittleEndianGeometry() {
        val cmd = M832Protocol.buildRasterBlockHeader(bytesPerLine = 294, lineCount = 1000)
        assertArrayEquals(
            byteArrayOf(0x1D, 0x76, 0x30, 0x00, 0x26, 0x01, 0xE8.toByte(), 0x03),
            cmd
        )
    }

    @Test
    fun label4x6_geometryAndRasterHeader_match300Dpi() {
        val label = M832Protocol.PaperProfile.LABEL_4X6
        assertEquals(1200, label.widthDots)
        assertEquals(1800, label.pageHeightDots)
        assertEquals(150, label.bytesPerLine)
        val cmd = M832Protocol.buildRasterBlockHeader(label.bytesPerLine, label.pageHeightDots!!)
        assertArrayEquals(
            byteArrayOf(0x1D, 0x76, 0x30, 0x00, 0x96.toByte(), 0x00, 0x08, 0x07),
            cmd
        )
    }

    @Test
    fun footer_defaultThreeUnits_matchesPhomemoTools() {
        val footer = M832Protocol.buildFooter(tearFeedUnits = 3)
        assertArrayEquals(
            byteArrayOf(0x1B, 0x64, 0x01, 0x1B, 0x64, 0x02, 0x1F, 0x11, 0x11),
            footer
        )
    }

    @Test
    fun encoder_packsMsbFirstWithZeroPaddingForTrailingBits() {
        val encoder = StreamingMonochromeEncoder(widthDots = 10, ditherMode = M832Protocol.DitherMode.THRESHOLD)
        assertEquals(2, encoder.bytesPerLine)
        val row = intArrayOf(0, 255, 0, 255, 255, 255, 255, 0, 0, 255)
        val packed = encoder.encodeLumaRow(row)
        assertArrayEquals(byteArrayOf(0xA1.toByte(), 0x80.toByte()), packed)
    }

    @Test
    fun argbToLuma_compositesTransparentPixelsOverWhite() {
        assertEquals(255, M832Protocol.argbToLuma(0x00000000))
        assertEquals(0, M832Protocol.argbToLuma(0xFF000000.toInt()))
        assertEquals(255, M832Protocol.argbToLuma(0xFFFFFFFF.toInt()))
    }

    @Test
    fun streamingDither_matchesSinglePassAcrossBandBoundaries() = runBlocking {
        val width = 32
        val totalRows = 12
        val gradient = Array(totalRows) { y ->
            IntArray(width) { x -> ((x * 7 + y * 19) % 256) }
        }

        val singlePass = StreamingMonochromeEncoder(width, M832Protocol.DitherMode.FLOYD_STEINBERG)
        val expected = ByteArrayOutputStream()
        for (y in 0 until totalRows) {
            expected.write(singlePass.encodeLumaRow(gradient[y]))
        }

        val streamed = ByteArrayOutputStream()
        M832Protocol.streamRasterJob(
            widthDots = width,
            totalHeightDots = totalRows,
            darkness = M832Protocol.Darkness.DEFAULT,
            blockMode = M832Protocol.BlockMode.SEAMLESS,
            tearFeedUnits = 3,
            bandHeight = 5,
            ditherMode = M832Protocol.DitherMode.FLOYD_STEINBERG,
            renderBandLuma = { startY, rows ->
                val flat = IntArray(rows * width)
                for (r in 0 until rows) {
                    System.arraycopy(gradient[startY + r], 0, flat, r * width, width)
                }
                flat
            },
            emitBytes = { bytes, _ -> streamed.write(bytes) }
        )

        val allBytes = streamed.toByteArray()
        val expectedTotal = M832Protocol.estimateJobBytes(
            widthDots = width,
            totalHeightDots = totalRows,
            blockMode = M832Protocol.BlockMode.SEAMLESS,
            darkness = M832Protocol.Darkness.DEFAULT,
            tearFeedUnits = 3
        )
        assertEquals(expectedTotal, allBytes.size.toLong())

        val headerLen = 7 + 8
        val rasterOnly = allBytes.copyOfRange(headerLen, headerLen + expected.size())
        assertArrayEquals(expected.toByteArray(), rasterOnly)
    }

    @Test
    fun streamRasterJob_splitsIntoMultipleBlocksInChunkedMode() = runBlocking {
        val width = 16
        val totalRows = 600
        val out = ByteArrayOutputStream()
        M832Protocol.streamRasterJob(
            widthDots = width,
            totalHeightDots = totalRows,
            darkness = M832Protocol.Darkness.DEFAULT,
            blockMode = M832Protocol.BlockMode.CHUNKED_255,
            tearFeedUnits = 3,
            bandHeight = 128,
            ditherMode = M832Protocol.DitherMode.THRESHOLD,
            renderBandLuma = { _, rows -> IntArray(rows * width) { 255 } },
            emitBytes = { bytes, _ -> out.write(bytes) }
        )

        val bytes = out.toByteArray()
        val expectedTotal = M832Protocol.estimateJobBytes(
            widthDots = width,
            totalHeightDots = totalRows,
            blockMode = M832Protocol.BlockMode.CHUNKED_255,
            darkness = M832Protocol.Darkness.DEFAULT,
            tearFeedUnits = 3
        )
        assertEquals(expectedTotal, bytes.size.toLong())

        var gsv0Count = 0
        for (i in 0..bytes.size - 3) {
            if (bytes[i] == 0x1D.toByte() && bytes[i + 1] == 0x76.toByte() && bytes[i + 2] == 0x30.toByte()) {
                gsv0Count++
            }
        }
        assertTrue("Expected 3 GS v 0 blocks, got $gsv0Count", gsv0Count == 3)
    }

    @Test
    fun streamPagedJob_emitsPerPageHeadersWithoutInterPageFeedAndSingleStatusQuery() = runBlocking {
        val width = 16
        val pageH = 10
        val pages = 3
        val out = ByteArrayOutputStream()

        M832Protocol.streamPagedJob(
            widthDots = width,
            pageHeightDots = pageH,
            pageCount = pages,
            darkness = M832Protocol.Darkness.DEFAULT,
            mediaType = M832Protocol.MediaType.GAP_LABEL,
            perPageFeedUnits = 0,
            bandHeight = 4,
            ditherMode = M832Protocol.DitherMode.THRESHOLD,
            renderPageBandLuma = { _, _, rows -> IntArray(rows * width) { 255 } },
            emitBytes = { bytes, _ -> out.write(bytes) }
        )

        val bytes = out.toByteArray()
        val expectedTotal = M832Protocol.estimatePagedJobBytes(
            widthDots = width,
            pageHeightDots = pageH,
            pageCount = pages,
            darkness = M832Protocol.Darkness.DEFAULT,
            mediaType = M832Protocol.MediaType.GAP_LABEL,
            perPageFeedUnits = 0
        )
        assertEquals(expectedTotal, bytes.size.toLong())

        var gapHeaders = 0
        var escFeeds = 0
        var statusQueries = 0
        for (i in 0..bytes.size - 3) {
            if (bytes[i] == 0x1F.toByte() && bytes[i + 1] == 0x11.toByte() && bytes[i + 2] == 0x0A.toByte()) gapHeaders++
            if (bytes[i] == 0x1F.toByte() && bytes[i + 1] == 0x11.toByte() && bytes[i + 2] == 0x11.toByte()) statusQueries++
        }
        for (i in 0..bytes.size - 2) {
            if (bytes[i] == 0x1B.toByte() && bytes[i + 1] == 0x64.toByte()) escFeeds++
        }
        assertEquals(3, gapHeaders)
        assertEquals(0, escFeeds)
        assertEquals(1, statusQueries)
    }

    @Test
    fun labelPlacement_computesNativeLeftCenterRightAndOffset() {
        val native = computeLabelPlacement(1200, 2352, M832Protocol.LabelAlignment.NATIVE_AUTO, 0f)
        assertEquals(1200, native.outputWidthDots)
        assertEquals(0, native.originX)

        val left = computeLabelPlacement(1200, 2352, M832Protocol.LabelAlignment.LEFT_ON_HEAD, 0f)
        assertEquals(2352, left.outputWidthDots)
        assertEquals(0, left.originX)

        val center = computeLabelPlacement(1200, 2352, M832Protocol.LabelAlignment.CENTER_ON_HEAD, 0f)
        assertEquals(2352, center.outputWidthDots)
        assertEquals(576, center.originX)

        val right = computeLabelPlacement(1200, 2352, M832Protocol.LabelAlignment.RIGHT_ON_HEAD, 0f)
        assertEquals(2352, right.outputWidthDots)
        assertEquals(1152, right.originX)

        val nudged = computeLabelPlacement(1200, 2352, M832Protocol.LabelAlignment.CENTER_ON_HEAD, 25.4f)
        assertEquals(876, nudged.originX)
    }

    @Test
    fun parsePageRange_handlesAllRangesOutOfBoundsAndReverse() {
        assertEquals(listOf(0, 1, 2, 3), M832Protocol.parsePageRange("", 4))
        assertEquals(listOf(3, 2, 1, 0), M832Protocol.parsePageRange("all", 4, reverseOrder = true))
        assertEquals(listOf(0, 1, 3), M832Protocol.parsePageRange("1-2, 4, 99", 5))
        assertEquals(listOf(2, 1, 0), M832Protocol.parsePageRange("1-5", 3, reverseOrder = true))
        assertEquals(emptyList<Int>(), M832Protocol.parsePageRange("99", 3))
    }

    @Test
    fun imageAdjustments_brightnessContrastInvertAndMirror() {
        val adjBright = M832Protocol.ImageAdjustments(brightness = 50, contrast = 1.0f, invert = false)
        assertEquals(178, M832Protocol.adjustLuma(128, adjBright))

        val adjContrast = M832Protocol.ImageAdjustments(brightness = 0, contrast = 2.0f, invert = false)
        assertEquals(228, M832Protocol.adjustLuma(178, adjContrast))

        val adjInvert = M832Protocol.ImageAdjustments(invert = true)
        assertEquals(255, M832Protocol.adjustLuma(0, adjInvert))

        val row = intArrayOf(10, 20, 30, 40)
        M832Protocol.mirrorLumaRow(row, 4)
        assertArrayEquals(intArrayOf(40, 30, 20, 10), row)
    }

    @Test
    fun parseStatusResponse_decodesBatteryPaperCoverOverheat() {
        val packet = byteArrayOf(
            0x1A, 0x04, 0x52, // battery 82%
            0x1A, 0x05, 0x88.toByte(), // paper OK
            0x1A, 0x06, 0x98.toByte(), // cover closed
            0x1A, 0x07, 0xA8.toByte() // temp OK (not 0xA9)
        )
        val status = M832Protocol.parseStatusResponse(packet)
        assertEquals(82, status.batteryPercent)
        assertEquals(true, status.paperOk)
        assertEquals(true, status.coverClosed)
        assertEquals(false, status.overheat)
        assertTrue(status.rawHex.contains("1A 04 52"))

        val empty = M832Protocol.parseStatusResponse(ByteArray(0))
        assertEquals("(no reply)", empty.rawHex)
        assertEquals(null, empty.batteryPercent)
    }

    @Test
    fun streamRasterJob_invokesCooldownPauseBetweenBands() = runBlocking {
        var pauses = 0
        M832Protocol.streamRasterJob(
            widthDots = 16,
            totalHeightDots = 100,
            darkness = M832Protocol.Darkness.DEFAULT,
            blockMode = M832Protocol.BlockMode.SEAMLESS,
            tearFeedUnits = 3,
            bandHeight = 25,
            ditherMode = M832Protocol.DitherMode.THRESHOLD,
            cooldownEveryLines = 40,
            cooldownSeconds = 2,
            onCooldownPause = { pauses++ },
            renderBandLuma = { _, rows -> IntArray(rows * 16) { 255 } },
            emitBytes = { _, _ -> }
        )
        // Rows: 25 (25), +25=50 (>=40 -> pause #1, reset), +25=75 (25), +25=100 (end reached -> no trailing pause)
        assertEquals(1, pauses)
    }

    @Test
    fun customMediaPreset_jsonRoundTripPreservesFields() {
        val presets = listOf(
            CustomMediaPreset(
                id = "bin1",
                name = "50x30 Bin Label",
                widthMm = 50f,
                heightMm = 30f,
                category = M832Protocol.MediaCategory.LABEL,
                mediaType = M832Protocol.MediaType.GAP_LABEL,
                alignment = M832Protocol.LabelAlignment.CENTER_ON_HEAD,
                horizontalOffsetMm = 1.5f,
                darkness = M832Protocol.Darkness.DARK
            )
        )
        val json = CustomMediaPreset.listToJson(presets)
        val parsed = CustomMediaPreset.listFromJson(json)
        assertEquals(1, parsed.size)
        assertEquals("50x30 Bin Label", parsed[0].name)
        assertEquals(M832Protocol.MediaType.GAP_LABEL, parsed[0].mediaType)
        assertEquals(M832Protocol.LabelAlignment.CENTER_ON_HEAD, parsed[0].alignment)
        assertEquals(1.5f, parsed[0].horizontalOffsetMm, 0.01f)
        assertEquals(M832Protocol.Darkness.DARK, parsed[0].darkness)
    }

    @Test
    fun zxingBarcodeHelper_generatesNonEmptyQrAndCode128Matrices() {
        val wifi = LabelBarcodeHelper.buildWifiPayload("HomeNet", "secret", "WPA")
        assertEquals("WIFI:T:WPA;S:HomeNet;P:secret;;", wifi)

        val qr = LabelBarcodeHelper.encodeMatrix(wifi, BarcodeFormat.QR_CODE, 128, 128)
        assertTrue(qr.width >= 21 && qr.height >= 21)
        var anySetQr = false
        for (y in 0 until qr.height) {
            for (x in 0 until qr.width) {
                if (qr[x, y]) anySetQr = true
            }
        }
        assertTrue(anySetQr)

        val c128 = LabelBarcodeHelper.encodeMatrix("1Z999AA10123456784", BarcodeFormat.CODE_128, 300, 80)
        assertTrue(c128.width >= 100 && c128.height >= 40)
        assertFalse(c128[0, 0]) // quiet zone edge should be white
    }
}
