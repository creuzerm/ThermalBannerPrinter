package com.creuzerm.thermalbanner

import com.creuzerm.thermalbanner.data.CustomMediaPreset
import com.creuzerm.thermalbanner.data.PrintHistoryEntry
import com.creuzerm.thermalbanner.data.PrintHistoryStore
import com.creuzerm.thermalbanner.data.PrintJobKind
import com.creuzerm.thermalbanner.data.PrintMediaCache
import com.creuzerm.thermalbanner.data.SavedPrinterProfile
import com.creuzerm.thermalbanner.printservice.ThermalPrintJobBridge
import com.creuzerm.thermalbanner.printservice.ThermalPrintService
import com.creuzerm.thermalbanner.protocol.CatBleProtocolDriver
import com.creuzerm.thermalbanner.protocol.EscPosRasterDriver
import com.creuzerm.thermalbanner.protocol.M832Protocol
import com.creuzerm.thermalbanner.protocol.PhomemoM832Driver
import com.creuzerm.thermalbanner.protocol.ProtocolFamily
import com.creuzerm.thermalbanner.protocol.StreamingMonochromeEncoder
import com.creuzerm.thermalbanner.render.parseSystemMediaSizeId
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.file.Files

class CiReliabilityAndPrintServiceTddTest {

    @Test
    fun printService_mediaSizeSpecs_keepsStdLetterAsOnlyDefaultAndParsesAllIds() {
        val customOk = CustomMediaPreset(
            id = "bin_2x1",
            name = "2x1 Bin",
            widthMm = 50f,
            heightMm = 25f
        )
        val customTooWide = CustomMediaPreset(
            id = "wide_4x6",
            name = "4x6 Label",
            widthMm = 101.6f,
            heightMm = 152.4f
        )

        val wideProfile = SavedPrinterProfile(
            id = "wide",
            name = "Wide 300 DPI",
            protocolFamily = ProtocolFamily.PHOMEMO_M832,
            dpi = 300,
            headWidthDots = 2352,
            activeRollWidthDots = 2352
        )
        val wideSpecs = ThermalPrintService.buildMediaSizeSpecs(wideProfile, listOf(customOk, customTooWide))
        assertEquals(listOf("STD_LETTER"), wideSpecs.filter { it.isDefault }.map { it.id })
        assertTrue(wideSpecs.any { it.id == "BANNER_32FT" })
        assertFalse(wideSpecs.any { it.id == "BANNER_6IN" })
        assertTrue(wideSpecs.any { it.id == "CUSTOM_bin_2x1" })
        assertTrue(wideSpecs.any { it.id == "CUSTOM_wide_4x6" })
        wideSpecs.forEach { spec ->
            assertNotNull("MediaSize ID '${spec.id}' must parse", parseSystemMediaSizeId(spec.id))
        }

        val narrowProfile = SavedPrinterProfile(
            id = "pocket",
            name = "Pocket 203 DPI",
            protocolFamily = ProtocolFamily.CAT_BLE_5178,
            dpi = 203,
            headWidthDots = 384,
            activeRollWidthDots = 384
        )
        val narrowSpecs = ThermalPrintService.buildMediaSizeSpecs(narrowProfile, listOf(customOk, customTooWide))
        assertEquals(listOf("STD_LETTER"), narrowSpecs.filter { it.isDefault }.map { it.id })
        assertTrue(narrowSpecs.any { it.id == "BANNER_6IN" })
        assertFalse(narrowSpecs.any { it.id == "BANNER_32FT" })
        assertTrue(narrowSpecs.any { it.id == "CUSTOM_bin_2x1" })
        assertFalse(narrowSpecs.any { it.id == "CUSTOM_wide_4x6" })
        narrowSpecs.forEach { spec ->
            assertNotNull("MediaSize ID '${spec.id}' must parse", parseSystemMediaSizeId(spec.id))
        }
    }

    @Test
    fun printService_localIdExtractors_parseBtUsbAndRejectOtherPrefixes() {
        assertEquals("00:11:22:33:44:55", ThermalPrintService.extractMacFromLocalId("bt:00:11:22:33:44:55"))
        assertNull(ThermalPrintService.extractMacFromLocalId("usb:42"))
        assertNull(ThermalPrintService.extractMacFromLocalId("profile:p1"))
        assertNull(ThermalPrintService.extractMacFromLocalId(null))

        assertEquals(42, ThermalPrintService.extractUsbFromLocalId("usb:42"))
        assertNull(ThermalPrintService.extractUsbFromLocalId("usb:bad"))
        assertNull(ThermalPrintService.extractUsbFromLocalId("bt:00:11:22:33:44:55"))
        assertNull(ThermalPrintService.extractUsbFromLocalId(null))
    }

    @Test
    fun atkinsonDither_matchesSinglePassAcrossBandBoundaries() = runBlocking {
        val width = 32
        val totalRows = 16
        val gradient = Array(totalRows) { y ->
            IntArray(width) { x -> ((x * 11 + y * 17) % 256) }
        }

        val singlePass = StreamingMonochromeEncoder(width, M832Protocol.DitherMode.ATKINSON)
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
            ditherMode = M832Protocol.DitherMode.ATKINSON,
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
        val headerLen = 7 + 8
        val rasterOnly = allBytes.copyOfRange(headerLen, headerLen + expected.size())
        assertArrayEquals(expected.toByteArray(), rasterOnly)
    }

    @Test
    fun allDrivers_handleOddWidthsFeedOnlyAndCorruptStatusBytesSafely() = runBlocking {
        val drivers = listOf(PhomemoM832Driver, EscPosRasterDriver, CatBleProtocolDriver)
        val oddWidth = 385 // 49 bytes/line
        val rows = 7

        for (driver in drivers) {
            for (feed in listOf(0, 1)) {
                val out = ByteArrayOutputStream()
                driver.streamRasterJob(
                    widthDots = oddWidth,
                    totalHeightDots = rows,
                    darkness = M832Protocol.Darkness.DEFAULT,
                    blockMode = M832Protocol.BlockMode.CHUNKED_255,
                    tearFeedUnits = feed,
                    bandHeight = 3,
                    ditherMode = M832Protocol.DitherMode.THRESHOLD,
                    renderBandLuma = { _, r -> IntArray(r * oddWidth) { idx -> if (idx % 2 == 0) 0 else 255 } },
                    emitBytes = { bytes, _ -> out.write(bytes) }
                )
                val expected = driver.estimateJobBytes(
                    widthDots = oddWidth,
                    totalHeightDots = rows,
                    blockMode = M832Protocol.BlockMode.CHUNKED_255,
                    darkness = M832Protocol.Darkness.DEFAULT,
                    tearFeedUnits = feed
                )
                assertEquals("Byte count mismatch for ${driver.family} feed=$feed", expected, out.size().toLong())
            }
        }

        assertEquals(9, PhomemoM832Driver.buildFeedOnly(4).size)
        assertEquals(5, EscPosRasterDriver.buildFeedOnly(4).size)
        assertEquals(10, CatBleProtocolDriver.buildFeedOnly(4).size)

        val noisyInputs = listOf(
            ByteArray(0),
            byteArrayOf(0x00),
            byteArrayOf(0x51, 0x78, 0xA3.toByte()),
            byteArrayOf(0xFF.toByte(), 0x00, 0x7F)
        )
        for (driver in drivers) {
            for (rx in noisyInputs) {
                val status = driver.parseStatusResponse(rx)
                assertNull("Expected null battery for noisy input on ${driver.family}", status.batteryPercent)
                assertNull("Expected null paperOk for noisy input on ${driver.family}", status.paperOk)
                assertNull("Expected null coverClosed for noisy input on ${driver.family}", status.coverClosed)
                assertNull("Expected null overheat for noisy input on ${driver.family}", status.overheat)
                assertTrue(status.rawHex.isNotBlank())
            }
        }
        // Truncated 1A header frame is safely ignored by PhomemoM832Driver
        assertNull(PhomemoM832Driver.parseStatusResponse(byteArrayOf(0x1A)).paperOk)
    }

    @Test
    fun printHistoryStore_jsonRoundTripDedupCapAndCorruptRecovery() {
        var list = emptyList<PrintHistoryEntry>()
        for (i in 1..12) {
            list = PrintHistoryStore.mergeEntry(
                existing = list,
                entry = PrintHistoryEntry(
                    id = "job_$i",
                    timestampMs = 1000L + i,
                    title = "Job $i",
                    summary = "Summary $i",
                    kind = PrintJobKind.entries[i % PrintJobKind.entries.size],
                    payloadJson = """{"n":$i}"""
                )
            )
        }
        assertEquals(10, list.size)
        assertEquals("job_12", list.first().id)

        // Duplicate ID moves to front without growing past 10
        val deduped = PrintHistoryStore.mergeEntry(
            existing = list,
            entry = PrintHistoryEntry(
                id = "job_5",
                timestampMs = 9999L,
                title = "Job 5 Updated",
                summary = "Updated",
                kind = PrintJobKind.TEXT_BANNER,
                payloadJson = "{}"
            )
        )
        assertEquals(10, deduped.size)
        assertEquals("job_5", deduped.first().id)
        assertEquals(1, deduped.count { it.id == "job_5" })

        val roundTripped = PrintHistoryStore.entriesFromJson(PrintHistoryStore.entriesToJson(deduped))
        assertEquals(deduped, roundTripped)

        assertTrue(PrintHistoryStore.entriesFromJson(null).isEmpty())
        assertTrue(PrintHistoryStore.entriesFromJson("not-json").isEmpty())
    }

    @Test
    fun printMediaCache_createsFilesAndPrunesOldestWhileProtectingActivePaths() {
        val tempRoot = Files.createTempDirectory("print_media_cache_count_").toFile()
        try {
            val f1 = PrintMediaCache.createStagedFile(tempRoot, prefix = "job_", suffix = ".pdf")
            f1.writeBytes(ByteArray(128))
            f1.setLastModified(1_000L)

            val f2 = PrintMediaCache.createStagedFile(tempRoot, prefix = "job_", suffix = ".pdf")
            f2.writeBytes(ByteArray(128))
            f2.setLastModified(2_000L)

            val f3 = PrintMediaCache.createStagedFile(tempRoot, prefix = "job_", suffix = ".pdf")
            f3.writeBytes(ByteArray(128))
            f3.setLastModified(3_000L)

            val f4 = PrintMediaCache.createStagedFile(tempRoot, prefix = "job_", suffix = ".pdf")
            f4.writeBytes(ByteArray(128))
            f4.setLastModified(4_000L)

            val deleted = PrintMediaCache.pruneCache(
                baseCacheDir = tempRoot,
                maxFiles = 2,
                maxTotalBytes = 1024L * 1024L,
                protectedPaths = setOf(f1.absolutePath)
            )
            assertEquals(1, deleted)
            assertTrue("Protected oldest file must remain", f1.exists())
            assertFalse("Unprotected file past maxFiles=2 should be pruned", f2.exists())
            assertTrue("Second newest file within maxFiles=2 should remain", f3.exists())
            assertTrue("Newest file must remain", f4.exists())
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun printMediaCache_enforcesByteBudgetWhileKeepingNewestAndProtected() {
        val tempRoot = Files.createTempDirectory("print_media_cache_bytes_").toFile()
        try {
            val oldProtected = PrintMediaCache.createStagedFile(tempRoot, prefix = "prot_", suffix = ".pdf")
            oldProtected.writeBytes(ByteArray(400))
            oldProtected.setLastModified(1_000L)

            val older = PrintMediaCache.createStagedFile(tempRoot, prefix = "old_", suffix = ".pdf")
            older.writeBytes(ByteArray(600))
            older.setLastModified(2_000L)

            val newest = PrintMediaCache.createStagedFile(tempRoot, prefix = "new_", suffix = ".pdf")
            newest.writeBytes(ByteArray(700))
            newest.setLastModified(3_000L)

            val deleted = PrintMediaCache.pruneCache(
                baseCacheDir = tempRoot,
                maxFiles = 10,
                maxTotalBytes = 1_000L,
                protectedPaths = setOf(oldProtected.absolutePath)
            )
            assertEquals(1, deleted)
            assertTrue("Newest file must always be kept", newest.exists())
            assertFalse("Older file exceeding byte budget must be pruned", older.exists())
            assertTrue("Protected file must always be kept", oldProtected.exists())
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun printMediaCache_resolveExtensionInfersPdfAndImageFormats() {
        assertEquals(".pdf", PrintMediaCache.resolveExtension(isPdf = true, displayName = "photo.jpg", mimeType = "image/jpeg"))
        assertEquals(".png", PrintMediaCache.resolveExtension(isPdf = false, displayName = "scan.png", mimeType = null))
        assertEquals(".jpg", PrintMediaCache.resolveExtension(isPdf = false, displayName = "VID_123", mimeType = "image/jpeg"))
        assertEquals(".webp", PrintMediaCache.resolveExtension(isPdf = false, displayName = "sticker.WEBP", mimeType = null))
        assertEquals(".gif", PrintMediaCache.resolveExtension(isPdf = false, displayName = null, mimeType = "image/gif"))
        assertEquals(".bmp", PrintMediaCache.resolveExtension(isPdf = false, displayName = "raw.bmp", mimeType = null))
        assertEquals(".img", PrintMediaCache.resolveExtension(isPdf = false, displayName = "unknown", mimeType = "application/octet-stream"))
    }

    @Test
    fun printMediaCache_handlesMissingDirAndRetainsOversizedNewestFile() {
        val tempRoot = Files.createTempDirectory("print_media_cache_edge_").toFile()
        try {
            assertEquals(0, PrintMediaCache.pruneCache(baseCacheDir = tempRoot))

            val cacheDir = PrintMediaCache.mediaCacheDir(tempRoot)
            assertTrue(cacheDir.exists())
            assertEquals(0, PrintMediaCache.pruneCache(baseCacheDir = tempRoot))

            val older = PrintMediaCache.createStagedFile(tempRoot, prefix = "old_", suffix = ".pdf")
            older.writeBytes(ByteArray(300))
            older.setLastModified(1_000L)

            val oversizedNewest = PrintMediaCache.createStagedFile(tempRoot, prefix = "big_", suffix = ".pdf")
            oversizedNewest.writeBytes(ByteArray(2_000))
            oversizedNewest.setLastModified(2_000L)

            val deleted = PrintMediaCache.pruneCache(
                baseCacheDir = tempRoot,
                maxFiles = 10,
                maxTotalBytes = 500L
            )
            assertEquals(1, deleted)
            assertTrue("Single newest file exceeding maxTotalBytes must still be kept", oversizedNewest.exists())
            assertFalse("Older file should be pruned when newest already exceeds byte budget", older.exists())
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun thermalPrintJobBridge_completeAndCancelAreSafeWhenIdle() {
        ThermalPrintJobBridge.completeCurrentJob()
        assertNull(ThermalPrintJobBridge.stagedJob.value)

        ThermalPrintJobBridge.cancelCurrentJob(reason = "test")
        assertNull(ThermalPrintJobBridge.stagedJob.value)
    }
}
