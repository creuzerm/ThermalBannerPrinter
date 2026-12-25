package com.creuzerm.thermalbanner

import com.creuzerm.thermalbanner.bluetooth.BtDeviceItem
import com.creuzerm.thermalbanner.data.CustomMediaPreset
import com.creuzerm.thermalbanner.data.SavedPrinterProfile
import com.creuzerm.thermalbanner.printservice.StagedPrintJob
import com.creuzerm.thermalbanner.printservice.stagedJobIdForPrint
import com.creuzerm.thermalbanner.protocol.DriverRegistry
import com.creuzerm.thermalbanner.protocol.ProtocolFamily
import com.creuzerm.thermalbanner.ui.FirstPrinterSuggestion
import com.creuzerm.thermalbanner.ui.suggestFirstPrinter
import com.creuzerm.thermalbanner.usb.UsbPrinterDevice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Checks for the TODO items finished on 2026-12-25 (T-31, T-32, T-33, T-36, D-10). */
class TodoCleanupTest {

    @Test
    fun everydayBluetoothDevices_areNotTakenForPrinters() {
        // T-32: short words in other devices' names used to match.
        listOf("Soundcore Life Q30", "Catalina Speaker", "Starlink", "Positivo", "Galaxy Buds2 Pro", "JBL Flip 6")
            .forEach { name ->
                assertNull("$name is not a printer", DriverRegistry.detectProtocolForBluetoothName(name))
                assertFalse(DriverRegistry.isLikelyThermalPrinter(name))
            }
    }

    @Test
    fun printerNames_stillPickTheirProtocol() {
        val expected = mapOf(
            "M832D-1234" to ProtocolFamily.PHOMEMO_M832,
            "Phomemo M02S" to ProtocolFamily.PHOMEMO_M832,
            "M02 Pro" to ProtocolFamily.PHOMEMO_M832,
            "MX06-9911" to ProtocolFamily.CAT_BLE_5178,
            "GB01" to ProtocolFamily.CAT_BLE_5178,
            "Cat Printer" to ProtocolFamily.CAT_BLE_5178,
            "CTP500" to ProtocolFamily.ESC_POS_RASTER,
            "CorePrint-A1" to ProtocolFamily.ESC_POS_RASTER,
            "Core Innovations" to ProtocolFamily.ESC_POS_RASTER,
            "POS-58" to ProtocolFamily.ESC_POS_RASTER,
            "POS58" to ProtocolFamily.ESC_POS_RASTER,
            "RPP02N" to ProtocolFamily.ESC_POS_RASTER,
            "STAR mC-Print3" to ProtocolFamily.ESC_POS_RASTER,
            "ZJ-5802" to ProtocolFamily.ESC_POS_RASTER,
            "PT-210" to ProtocolFamily.ESC_POS_RASTER,
            "Thermal Printer" to ProtocolFamily.ESC_POS_RASTER,
        )
        expected.forEach { (name, family) ->
            assertEquals(name, family, DriverRegistry.detectProtocolForBluetoothName(name))
        }
    }

    @Test
    fun aDamagedSavedPrinter_doesNotEmptyTheList() {
        // T-33: the second entry has no name, so reading it fails on its own.
        val json = """[
            {"id":"a1","name":"Kitchen printer","protocolFamily":"ESC_POS_RASTER"},
            {"id":"b2","protocolFamily":"PHOMEMO_M832"},
            "not an object",
            {"id":"c3","name":"Shop label printer","protocolFamily":"PHOMEMO_M832"}
        ]"""
        val parsed = SavedPrinterProfile.listFromJson(json)
        assertEquals(listOf("a1", "c3"), parsed.map { it.id })
        assertEquals("Kitchen printer", parsed.first().name)
    }

    @Test
    fun aDamagedCustomSize_doesNotEmptyTheList() {
        val json = """[
            {"id":"s1","name":"Shipping label","widthMm":100.0,"heightMm":150.0},
            {"id":"s2","name":"Broken","widthMm":"wide"},
            {"id":"s3","name":"Price tag","widthMm":40.0,"heightMm":30.0}
        ]"""
        assertEquals(listOf("s1", "s3"), CustomMediaPreset.listFromJson(json).map { it.id })
    }

    @Test
    fun unreadableLists_stillComeBackEmpty() {
        assertTrue(SavedPrinterProfile.listFromJson("{not json").isEmpty())
        assertTrue(CustomMediaPreset.listFromJson("").isEmpty())
    }

    @Test
    fun usbPrinters_useTheSharedRule() {
        // T-36: the app's own USB setup now goes through detectProtocolForUsb, like the print service.
        assertEquals(ProtocolFamily.PHOMEMO_M832, DriverRegistry.detectProtocolForUsb(null, 0x0483))
        assertEquals(ProtocolFamily.ESC_POS_RASTER, DriverRegistry.detectProtocolForUsb("USB Printer", 0x1234))
    }

    @Test
    fun printingAnotherFile_doesNotFinishTheWaitingJob() {
        // T-31: only a print of the waiting job's own PDF is linked to it.
        val staged = StagedPrintJob(
            jobId = "job-7",
            label = "Flyer",
            pdfFile = File("/cache/staged_media/print_job_7.pdf"),
            targetProfileId = null,
            fallbackMac = null,
            fallbackUsbDeviceId = null,
            mediaSizeId = null,
            copies = 1,
            createdAtMs = 0L
        )
        assertEquals("job-7", stagedJobIdForPrint(staged, "/cache/staged_media/print_job_7.pdf"))
        assertNull("another PDF", stagedJobIdForPrint(staged, "/cache/staged_media/other.pdf"))
        assertNull("a picture from another app", stagedJobIdForPrint(staged, null))
        assertNull("no waiting job", stagedJobIdForPrint(null, "/cache/staged_media/print_job_7.pdf"))
    }

    @Test
    fun aFoundPrinter_isOfferedNotSaved() {
        // D-10: the first likely printer is offered; "Not now" skips it.
        val headphones = BtDeviceItem("Soundcore Life Q30", "AA:00", isPaired = true, detectedProtocol = null)
        val printer = BtDeviceItem("M832D-1234", "BB:11", isPaired = true, detectedProtocol = ProtocolFamily.PHOMEMO_M832)
        val usb = UsbPrinterDevice(deviceId = 7, name = "USB Printer", vendorId = 0x0416, productId = 0x5011, hasPermission = false)

        val offered = suggestFirstPrinter(hasSavedPrinters = false, paired = listOf(headphones, printer), usb = listOf(usb), dismissedKeys = emptySet())
        assertEquals(FirstPrinterSuggestion.Bluetooth(printer), offered)

        val afterNotNow = suggestFirstPrinter(false, listOf(headphones, printer), listOf(usb), dismissedKeys = setOf(offered!!.key))
        assertEquals(FirstPrinterSuggestion.Usb(usb), afterNotNow)
        assertNull(suggestFirstPrinter(false, listOf(printer), listOf(usb), setOf(offered.key, afterNotNow!!.key)))

        assertNull("never once a printer is saved", suggestFirstPrinter(true, listOf(printer), listOf(usb), emptySet()))
        assertNull("headphones are not offered", suggestFirstPrinter(false, listOf(headphones), emptyList(), emptySet()))
    }
}
