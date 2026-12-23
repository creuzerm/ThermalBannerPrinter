package com.creuzerm.thermalbanner

import com.creuzerm.thermalbanner.bluetooth.TransportMode
import com.creuzerm.thermalbanner.data.CustomMediaPreset
import com.creuzerm.thermalbanner.data.SavedPrinterProfile
import com.creuzerm.thermalbanner.protocol.AutoCutMode
import com.creuzerm.thermalbanner.protocol.BitOrder
import com.creuzerm.thermalbanner.protocol.CatBleProtocolDriver
import com.creuzerm.thermalbanner.protocol.DriverRegistry
import com.creuzerm.thermalbanner.protocol.EscPosRasterDriver
import com.creuzerm.thermalbanner.protocol.M832Protocol
import com.creuzerm.thermalbanner.protocol.PhomemoM832Driver
import com.creuzerm.thermalbanner.protocol.ProtocolFamily
import com.creuzerm.thermalbanner.protocol.resolveSelected
import com.creuzerm.thermalbanner.protocol.StreamingMonochromeEncoder
import com.creuzerm.thermalbanner.render.computeLabelPlacement
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream

class MultiPrinterDriverTest {

    @Test
    fun encoder_supportsBothMsbFirstAndLsbFirstBitOrders() {
        val row = intArrayOf(0, 255, 255, 255, 255, 255, 255, 0, 0, 255)
        val msb = StreamingMonochromeEncoder(10, M832Protocol.DitherMode.THRESHOLD, bitOrder = BitOrder.MSB_FIRST)
            .encodeLumaRow(row)
        val lsb = StreamingMonochromeEncoder(10, M832Protocol.DitherMode.THRESHOLD, bitOrder = BitOrder.LSB_FIRST)
            .encodeLumaRow(row)

        assertArrayEquals(byteArrayOf(0x81.toByte(), 0x80.toByte()), msb)
        assertArrayEquals(byteArrayOf(0x81.toByte(), 0x01.toByte()), lsb)

        val asymmetric = intArrayOf(0, 255, 255, 255, 255, 255, 255, 255)
        val msbAsym = StreamingMonochromeEncoder(8, M832Protocol.DitherMode.THRESHOLD, bitOrder = BitOrder.MSB_FIRST)
            .encodeLumaRow(asymmetric)
        val lsbAsym = StreamingMonochromeEncoder(8, M832Protocol.DitherMode.THRESHOLD, bitOrder = BitOrder.LSB_FIRST)
            .encodeLumaRow(asymmetric)
        assertArrayEquals(byteArrayOf(0x80.toByte()), msbAsym)
        assertArrayEquals(byteArrayOf(0x01.toByte()), lsbAsym)
    }

    @Test
    fun escPosRasterDriver_emitsInitGsv0FeedAndAutoCutWithExactByteEstimate() = runBlocking {
        val width = 384 // 48 bytes/line for 57mm 203 DPI printer
        val height = 10
        val out = ByteArrayOutputStream()

        EscPosRasterDriver.streamRasterJob(
            widthDots = width,
            totalHeightDots = height,
            darkness = M832Protocol.Darkness.DEFAULT,
            blockMode = M832Protocol.BlockMode.CHUNKED_255,
            tearFeedUnits = 4,
            autoCutMode = AutoCutMode.PARTIAL,
            bandHeight = 4,
            ditherMode = M832Protocol.DitherMode.THRESHOLD,
            renderBandLuma = { _, rows -> IntArray(rows * width) { 255 } },
            emitBytes = { bytes, _ -> out.write(bytes) }
        )

        val bytes = out.toByteArray()
        val expected = EscPosRasterDriver.estimateJobBytes(
            widthDots = width,
            totalHeightDots = height,
            blockMode = M832Protocol.BlockMode.CHUNKED_255,
            darkness = M832Protocol.Darkness.DEFAULT,
            tearFeedUnits = 4,
            autoCutMode = AutoCutMode.PARTIAL
        )
        assertEquals(expected, bytes.size.toLong())

        // Starts with ESC @ (1B 40) followed by GS v 0 00 (48, 10)
        assertEquals(0x1B.toByte(), bytes[0])
        assertEquals(0x40.toByte(), bytes[1])
        assertArrayEquals(
            byteArrayOf(0x1D, 0x76, 0x30, 0x00, 48, 0x00, 10, 0x00),
            bytes.copyOfRange(2, 10)
        )
        // Ends with ESC d 04 followed by GS V 01 (partial cut)
        val tail = bytes.copyOfRange(bytes.size - 6, bytes.size)
        assertArrayEquals(byteArrayOf(0x1B, 0x64, 0x04, 0x1D, 0x56, 0x01), tail)
    }

    @Test
    fun escPosRasterDriver_pagedJobMatchesEstimateAndHandlesAllCutModes() = runBlocking {
        for (cutMode in AutoCutMode.entries) {
            val out = ByteArrayOutputStream()
            EscPosRasterDriver.streamPagedJob(
                widthDots = 384,
                pageHeightDots = 8,
                pageCount = 2,
                darkness = M832Protocol.Darkness.MEDIUM,
                mediaType = M832Protocol.MediaType.CONTINUOUS,
                perPageFeedUnits = 2,
                autoCutMode = cutMode,
                bandHeight = 4,
                ditherMode = M832Protocol.DitherMode.THRESHOLD,
                renderPageBandLuma = { _, _, rows -> IntArray(rows * 384) { 255 } },
                emitBytes = { bytes, _ -> out.write(bytes) }
            )
            val expected = EscPosRasterDriver.estimatePagedJobBytes(
                widthDots = 384,
                pageHeightDots = 8,
                pageCount = 2,
                darkness = M832Protocol.Darkness.MEDIUM,
                mediaType = M832Protocol.MediaType.CONTINUOUS,
                perPageFeedUnits = 2,
                autoCutMode = cutMode
            )
            assertEquals("Mismatch for $cutMode", expected, out.size().toLong())
        }
    }

    @Test
    fun escPosRasterDriver_parsesDleEot4PaperStatus() {
        val ok = EscPosRasterDriver.parseStatusResponse(byteArrayOf(0x12))
        assertEquals(true, ok.paperOk)

        val out = EscPosRasterDriver.parseStatusResponse(byteArrayOf(0x72))
        assertEquals(false, out.paperOk)
    }

    @Test
    fun catBleProtocolDriver_computesCrc8AndFrames5178PacketsExactly() = runBlocking {
        // Known CRC-8/SMBUS (poly 0x07, init 0x00) check: "123456789" -> 0xF4
        val check = CatBleProtocolDriver.crc8("123456789".toByteArray(Charsets.US_ASCII))
        assertEquals(0xF4.toByte(), check)

        val pkt = CatBleProtocolDriver.buildPacket(0xA1, byteArrayOf(0x18, 0x00))
        assertEquals(10, pkt.size)
        assertEquals(0x51.toByte(), pkt[0])
        assertEquals(0x78.toByte(), pkt[1])
        assertEquals(0xA1.toByte(), pkt[2])
        assertEquals(0x00.toByte(), pkt[3])
        assertEquals(0x02.toByte(), pkt[4])
        assertEquals(0x00.toByte(), pkt[5])
        assertEquals(0x18.toByte(), pkt[6])
        assertEquals(0x00.toByte(), pkt[7])
        assertEquals(CatBleProtocolDriver.crc8(byteArrayOf(0x18, 0x00)), pkt[8])
        assertEquals(0xFF.toByte(), pkt[9])

        val out = ByteArrayOutputStream()
        CatBleProtocolDriver.streamRasterJob(
            widthDots = 384,
            totalHeightDots = 6,
            darkness = M832Protocol.Darkness.DARK,
            blockMode = M832Protocol.BlockMode.CHUNKED_255,
            tearFeedUnits = 2,
            bandHeight = 4,
            ditherMode = M832Protocol.DitherMode.THRESHOLD,
            renderBandLuma = { startY, rows ->
                IntArray(rows * 384) { idx -> if (idx % 384 == 0 && startY == 0) 0 else 255 }
            },
            emitBytes = { bytes, _ -> out.write(bytes) }
        )
        val expected = CatBleProtocolDriver.estimateJobBytes(
            widthDots = 384,
            totalHeightDots = 6,
            blockMode = M832Protocol.BlockMode.CHUNKED_255,
            darkness = M832Protocol.Darkness.DARK,
            tearFeedUnits = 2
        )
        assertEquals(expected, out.size().toLong())

        val pagedOut = ByteArrayOutputStream()
        CatBleProtocolDriver.streamPagedJob(
            widthDots = 384,
            pageHeightDots = 5,
            pageCount = 2,
            darkness = M832Protocol.Darkness.DEFAULT,
            mediaType = M832Protocol.MediaType.CONTINUOUS,
            perPageFeedUnits = 1,
            bandHeight = 3,
            ditherMode = M832Protocol.DitherMode.THRESHOLD,
            renderPageBandLuma = { _, _, rows -> IntArray(rows * 384) { 255 } },
            emitBytes = { bytes, _ -> pagedOut.write(bytes) }
        )
        val expectedPaged = CatBleProtocolDriver.estimatePagedJobBytes(
            widthDots = 384,
            pageHeightDots = 5,
            pageCount = 2,
            darkness = M832Protocol.Darkness.DEFAULT,
            mediaType = M832Protocol.MediaType.CONTINUOUS,
            perPageFeedUnits = 1
        )
        assertEquals(expectedPaged, pagedOut.size().toLong())
    }

    @Test
    fun driverRegistry_detectsProtocolsAndBuildsScaledCapabilities() {
        assertEquals(ProtocolFamily.PHOMEMO_M832, DriverRegistry.detectProtocolForBluetoothName("M832D-1234"))
        assertEquals(ProtocolFamily.ESC_POS_RASTER, DriverRegistry.detectProtocolForBluetoothName("CTP500"))
        assertEquals(ProtocolFamily.ESC_POS_RASTER, DriverRegistry.detectProtocolForBluetoothName("CorePrint-A1"))
        assertEquals(ProtocolFamily.CAT_BLE_5178, DriverRegistry.detectProtocolForBluetoothName("MX06-9911"))
        assertEquals(ProtocolFamily.ESC_POS_RASTER, DriverRegistry.detectProtocolForBluetoothName("POS-58"))

        val escCaps = EscPosRasterDriver.capabilitiesFor(203, 384)
        assertEquals(203, escCaps.dpi)
        assertEquals(384, escCaps.headWidthDots)
        assertTrue(escCaps.supportsAutoCut)
        assertTrue(escCaps.paperProfiles.none { it.widthDots > 384 })

        val m832Caps = PhomemoM832Driver.capabilitiesFor(300, 2352)
        assertEquals(300, m832Caps.dpi)
        assertEquals(2352, m832Caps.headWidthDots)
        assertTrue(m832Caps.supportsGapSensor)
        assertTrue(m832Caps.supportsBlackMark)
    }

    @Test
    fun savedPrinterProfile_jsonRoundTripPreservesMultiPrinterRoster() {
        val m832 = SavedPrinterProfile(
            id = "p_m832",
            name = "Phomemo M832D",
            protocolFamily = ProtocolFamily.PHOMEMO_M832,
            transportMode = TransportMode.AUTO,
            bluetoothMac = "AA:BB:CC:DD:EE:01",
            dpi = 300,
            headWidthDots = 2352,
            activeRollWidthDots = 2352,
            disconnectTimeoutSec = 8,
            autoCutMode = AutoCutMode.DISABLED
        )
        val core = SavedPrinterProfile(
            id = "p_core",
            name = "Core Innovations CTP500",
            protocolFamily = ProtocolFamily.ESC_POS_RASTER,
            transportMode = TransportMode.BLE_GATT,
            bluetoothMac = "11:22:33:44:55:66",
            dpi = 203,
            headWidthDots = 384,
            activeRollWidthDots = 384,
            disconnectTimeoutSec = 30,
            autoCutMode = AutoCutMode.DISABLED,
            bitOrderOverride = BitOrder.LSB_FIRST
        )

        val json = SavedPrinterProfile.listToJson(listOf(m832, core))
        val parsed = SavedPrinterProfile.listFromJson(json)
        assertEquals(2, parsed.size)

        assertEquals("p_m832", parsed[0].id)
        assertEquals(300, parsed[0].dpi)
        assertEquals(2352, parsed[0].headWidthDots)
        assertEquals(8, parsed[0].disconnectTimeoutSec)

        assertEquals("p_core", parsed[1].id)
        assertEquals(ProtocolFamily.ESC_POS_RASTER, parsed[1].protocolFamily)
        assertEquals(203, parsed[1].dpi)
        assertEquals(384, parsed[1].headWidthDots)
        assertEquals(30, parsed[1].disconnectTimeoutSec)
        assertEquals(AutoCutMode.DISABLED, parsed[1].autoCutMode)
        assertEquals(BitOrder.LSB_FIRST, parsed[1].bitOrderOverride)
    }

    @Test
    fun customPresetAndLabelPlacement_scaleWithDpi() {
        val preset = CustomMediaPreset(
            id = "test",
            name = "2x1",
            widthMm = 50.8f,
            heightMm = 25.4f
        )
        assertEquals(600, preset.widthDotsFor(300, 2352))
        assertEquals(406, preset.widthDotsFor(203, 576))
        assertEquals(384, preset.widthDotsFor(203, 384))
        assertEquals(203, preset.heightDotsFor(203))

        val place203 = computeLabelPlacement(
            labelWidthDots = 200,
            headWidthDots = 384,
            alignment = M832Protocol.LabelAlignment.CENTER_ON_HEAD,
            horizontalOffsetMm = 25.4f,
            dpi = 203
        )
        assertEquals(384, place203.outputWidthDots)
        // (384 - 200) / 2 + 203 = 92 + 203 = 295
        assertEquals(295, place203.originX)
    }

    @Test
    fun resolveSelected_neverPicksASizeFromAnotherPaperTypeAndAlwaysPicksOneThatFits() {
        for (template in DriverRegistry.templates) {
            val sizes = DriverRegistry.driverFor(template.protocolFamily)
                .capabilitiesFor(template.dpi, template.headWidthDots).paperProfiles
            val labels = sizes.filter { it.category == M832Protocol.MediaCategory.LABEL }
            for (size in labels) {
                assertEquals(size, sizes.resolveSelected(M832Protocol.MediaCategory.LABEL, size.id, "LABEL_4X6"))
            }
            val fallback = sizes.resolveSelected(M832Protocol.MediaCategory.LABEL, "NOT_ON_THIS_PRINTER", "NOR_THIS")
            assertEquals(template.id, labels.firstOrNull(), fallback)
        }
        assertEquals(null, emptyList<com.creuzerm.thermalbanner.protocol.PaperProfileOption>().resolveSelected(M832Protocol.MediaCategory.LABEL, null, "X"))
    }
}
