package com.creuzerm.thermalbanner

import com.creuzerm.thermalbanner.bluetooth.TransportLockManager
import com.creuzerm.thermalbanner.bluetooth.TransportMode
import com.creuzerm.thermalbanner.data.SavedPrinterProfile
import com.creuzerm.thermalbanner.protocol.AutoCutMode
import com.creuzerm.thermalbanner.protocol.BitOrder
import com.creuzerm.thermalbanner.protocol.CatBleProtocolDriver
import com.creuzerm.thermalbanner.protocol.DriverRegistry
import com.creuzerm.thermalbanner.protocol.M832Protocol
import com.creuzerm.thermalbanner.protocol.PhomemoM832Driver
import com.creuzerm.thermalbanner.protocol.ProtocolFamily
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.concurrent.atomic.AtomicInteger

class TransportAndProfileTddTest {

    @Test
    fun transportLockManager_runsDistinctKeysConcurrentlyAndSerializesSameKey() = runBlocking {
        val activeOnSame = AtomicInteger(0)
        val maxConcurrentOnSame = AtomicInteger(0)

        val sameTasks = (1..3).map {
            async {
                TransportLockManager.withDeviceLock("bt:same_device") {
                    val now = activeOnSame.incrementAndGet()
                    maxConcurrentOnSame.updateAndGet { prev -> maxOf(prev, now) }
                    delay(35L)
                    activeOnSame.decrementAndGet()
                }
            }
        }
        sameTasks.awaitAll()
        assertEquals(1, maxConcurrentOnSame.get())

        val activeAcrossDistinct = AtomicInteger(0)
        val maxConcurrentDistinct = AtomicInteger(0)
        val distinctTasks = listOf("bt:device_a", "bt:device_b").map { key ->
            async {
                TransportLockManager.withDeviceLock(key) {
                    val now = activeAcrossDistinct.incrementAndGet()
                    maxConcurrentDistinct.updateAndGet { prev -> maxOf(prev, now) }
                    delay(60L)
                    activeAcrossDistinct.decrementAndGet()
                }
            }
        }
        distinctTasks.awaitAll()
        assertEquals(2, maxConcurrentDistinct.get())
    }

    @Test
    fun driverRegistryTemplates_produceValidSavedPrinterProfiles() {
        val forbiddenBrandTokens = listOf("phomemo", "core innovations", "ctp500", "epson")
        assertTrue(DriverRegistry.templates.isNotEmpty())
        for (tpl in DriverRegistry.templates) {
            val combined = "${tpl.id} ${tpl.displayName} ${tpl.subtitle}".lowercase()
            for (brand in forbiddenBrandTokens) {
                assertTrue("Shipped template '${tpl.id}' should not contain brand '$brand'", !combined.contains(brand))
            }
            val profile = SavedPrinterProfile.fromTemplate(tpl)
            assertTrue("${tpl.id} name blank", profile.name.isNotBlank())
            assertTrue("${tpl.id} invalid dpi", profile.dpi in 72..600)
            assertTrue("${tpl.id} invalid headWidthDots", profile.headWidthDots >= 64)
            assertTrue("${tpl.id} missing bleCharHints", profile.bleCharHints.isNotEmpty())
            val caps = profile.capabilities
            assertEquals(profile.dpi, caps.dpi)
            assertEquals(profile.headWidthDots, caps.headWidthDots)
            assertTrue("${tpl.id} has no rollWidths", caps.rollWidths.isNotEmpty())
            assertTrue("${tpl.id} has no paperProfiles", caps.paperProfiles.isNotEmpty())
        }
        for (fam in ProtocolFamily.entries) {
            val famName = fam.displayName.lowercase()
            for (brand in forbiddenBrandTokens) {
                assertTrue("ProtocolFamily '${fam.name}' displayName should not contain brand '$brand'", !famName.contains(brand))
            }
        }
    }

    @Test
    fun savedPrinterProfile_deviceLockKeyDistinguishesEndpoints() {
        val bt = SavedPrinterProfile(
            id = "p1",
            name = "BT Printer",
            transportMode = TransportMode.BLE_GATT,
            bluetoothMac = "00:11:22:33:44:55"
        )
        val usb = SavedPrinterProfile(
            id = "p2",
            name = "USB Printer",
            transportMode = TransportMode.USB_OTG,
            usbDeviceId = 42,
            usbVendorId = 0x0483,
            usbProductId = 0x5740
        )
        val unlinked = SavedPrinterProfile(
            id = "p3",
            name = "Unlinked Profile",
            protocolFamily = ProtocolFamily.ESC_POS_RASTER
        )

        assertEquals("bt:00:11:22:33:44:55", bt.deviceLockKey)
        assertEquals("usb:0483:5740:42", usb.deviceLockKey)
        assertEquals("profile:p3", unlinked.deviceLockKey)
        assertNotEquals(bt.deviceLockKey, usb.deviceLockKey)
        assertNotEquals(bt.deviceLockKey, unlinked.deviceLockKey)
        assertNotEquals(usb.deviceLockKey, unlinked.deviceLockKey)
    }

    @Test
    fun phomemoM832Driver_matchesEstimateWithAutoCutAndLsbBitOrderOverride() = runBlocking {
        val width = 16
        val rows = 8
        val rasterOut = ByteArrayOutputStream()

        PhomemoM832Driver.streamRasterJob(
            widthDots = width,
            totalHeightDots = rows,
            darkness = M832Protocol.Darkness.DARK,
            blockMode = M832Protocol.BlockMode.SEAMLESS,
            tearFeedUnits = 2,
            autoCutMode = AutoCutMode.PARTIAL,
            bitOrderOverride = BitOrder.LSB_FIRST,
            bandHeight = 4,
            ditherMode = M832Protocol.DitherMode.THRESHOLD,
            renderBandLuma = { _, r ->
                IntArray(r * width) { idx -> if (idx % width == 0) 0 else 255 }
            },
            emitBytes = { bytes, _ -> rasterOut.write(bytes) }
        )

        val rasterBytes = rasterOut.toByteArray()
        val expectedRaster = PhomemoM832Driver.estimateJobBytes(
            widthDots = width,
            totalHeightDots = rows,
            blockMode = M832Protocol.BlockMode.SEAMLESS,
            darkness = M832Protocol.Darkness.DARK,
            tearFeedUnits = 2,
            autoCutMode = AutoCutMode.PARTIAL
        )
        assertEquals(expectedRaster, rasterBytes.size.toLong())

        // Verify LSB_FIRST set bit 0 (0x01) on column 0 in first raster row, and PARTIAL cut precedes trailing 1F 11 11
        val headerAndBlockHeaderLen = 11 + 8
        assertEquals(0x01.toByte(), rasterBytes[headerAndBlockHeaderLen])
        assertEquals(0x1D.toByte(), rasterBytes[rasterBytes.size - 6])
        assertEquals(0x56.toByte(), rasterBytes[rasterBytes.size - 5])
        assertEquals(0x01.toByte(), rasterBytes[rasterBytes.size - 4])
        assertEquals(0x1F.toByte(), rasterBytes[rasterBytes.size - 3])
        assertEquals(0x11.toByte(), rasterBytes[rasterBytes.size - 2])
        assertEquals(0x11.toByte(), rasterBytes[rasterBytes.size - 1])

        val pagedOut = ByteArrayOutputStream()
        PhomemoM832Driver.streamPagedJob(
            widthDots = width,
            pageHeightDots = 6,
            pageCount = 2,
            darkness = M832Protocol.Darkness.DEFAULT,
            mediaType = M832Protocol.MediaType.GAP_LABEL,
            perPageFeedUnits = 1,
            autoCutMode = AutoCutMode.PARTIAL,
            bitOrderOverride = BitOrder.LSB_FIRST,
            bandHeight = 3,
            ditherMode = M832Protocol.DitherMode.THRESHOLD,
            renderPageBandLuma = { _, _, r -> IntArray(r * width) { 255 } },
            emitBytes = { bytes, _ -> pagedOut.write(bytes) }
        )
        val expectedPaged = PhomemoM832Driver.estimatePagedJobBytes(
            widthDots = width,
            pageHeightDots = 6,
            pageCount = 2,
            darkness = M832Protocol.Darkness.DEFAULT,
            mediaType = M832Protocol.MediaType.GAP_LABEL,
            perPageFeedUnits = 1,
            autoCutMode = AutoCutMode.PARTIAL
        )
        assertEquals(expectedPaged, pagedOut.size().toLong())
    }

    @Test
    fun catBleProtocolDriver_parses5178StatusFlagsCorrectly() {
        val allOkPkt = CatBleProtocolDriver.buildPacket(0xA3, byteArrayOf(0x00))
        val okStatus = CatBleProtocolDriver.parseStatusResponse(allOkPkt)
        assertEquals(true, okStatus.paperOk)
        assertEquals(true, okStatus.coverClosed)
        assertEquals(false, okStatus.overheat)

        // bit 0 = paper out, bit 1 = cover open, bit 2 = overheat -> 0x07
        val faultPkt = CatBleProtocolDriver.buildPacket(0xA3, byteArrayOf(0x07))
        val faultStatus = CatBleProtocolDriver.parseStatusResponse(faultPkt)
        assertEquals(false, faultStatus.paperOk)
        assertEquals(false, faultStatus.coverClosed)
        assertEquals(true, faultStatus.overheat)

        val paperOutOnly = CatBleProtocolDriver.parseStatusResponse(
            CatBleProtocolDriver.buildPacket(0xA3, byteArrayOf(0x01))
        )
        assertEquals(false, paperOutOnly.paperOk)
        assertEquals(true, paperOutOnly.coverClosed)
        assertEquals(false, paperOutOnly.overheat)
    }
}
