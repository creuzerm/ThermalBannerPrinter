package com.creuzerm.thermalbanner

import com.creuzerm.thermalbanner.data.PrintMediaCache
import com.creuzerm.thermalbanner.protocol.DriverRegistry
import com.creuzerm.thermalbanner.protocol.ProtocolFamily
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

/** Pure checks for the TODO items finished after the December 2026 review. */
class ReviewFollowUpsTest {

    @Test
    fun usbDetection_isOneRuleForTheAppAndThePrintService() {
        // T-8: a named printer goes by its name.
        assertEquals(ProtocolFamily.CAT_BLE_5178, DriverRegistry.detectProtocolForUsb("MX10", 0x1234))
        // Unnamed printers: two known vendor IDs use the M832-style protocol, everything else ESC/POS.
        assertEquals(ProtocolFamily.PHOMEMO_M832, DriverRegistry.detectProtocolForUsb("USB Printer", 0x0483))
        assertEquals(ProtocolFamily.PHOMEMO_M832, DriverRegistry.detectProtocolForUsb(null, 0x0493))
        assertEquals(ProtocolFamily.ESC_POS_RASTER, DriverRegistry.detectProtocolForUsb("USB Printer", 0x1234))
        assertEquals(ProtocolFamily.ESC_POS_RASTER, DriverRegistry.detectProtocolForUsb(null, null))
    }

    @Test
    fun boundedCopy_copiesSmallFilesWhole() {
        val data = ByteArray(200_000) { (it % 251).toByte() }
        val out = ByteArrayOutputStream()
        assertTrue(PrintMediaCache.copyBounded(ByteArrayInputStream(data), out, maxBytes = 200_000))
        assertArrayEquals(data, out.toByteArray())
    }

    @Test
    fun boundedCopy_stopsWhenAFileIsTooBig() {
        // T-30: a huge shared file must not fill storage.
        val data = ByteArray(300_000)
        val out = ByteArrayOutputStream()
        assertFalse(PrintMediaCache.copyBounded(ByteArrayInputStream(data), out, maxBytes = 100_000))
        assertTrue(out.size() <= 100_000)
    }
}
