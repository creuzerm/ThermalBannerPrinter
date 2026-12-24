package com.creuzerm.thermalbanner

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.creuzerm.thermalbanner.bluetooth.TransportMode
import com.creuzerm.thermalbanner.data.CropPreset
import com.creuzerm.thermalbanner.data.CustomMediaPreset
import com.creuzerm.thermalbanner.data.DriverSettings
import com.creuzerm.thermalbanner.data.PrintHistoryEntry
import com.creuzerm.thermalbanner.data.PrintHistoryStore
import com.creuzerm.thermalbanner.data.PrintJobKind
import com.creuzerm.thermalbanner.data.PrinterPrefs
import com.creuzerm.thermalbanner.data.SavedPrinterProfile
import com.creuzerm.thermalbanner.protocol.DriverRegistry
import com.creuzerm.thermalbanner.protocol.M832Protocol
import com.creuzerm.thermalbanner.protocol.ProtocolFamily
import com.creuzerm.thermalbanner.render.SystemPrintLengthMode
import com.creuzerm.thermalbanner.render.TextPrintMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Saves settings to real SharedPreferences and reads them back, as an app restart would. */
@RunWith(AndroidJUnit4::class)
class PrinterPrefsPersistenceTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun reload(): DriverSettings = PrinterPrefs(context).load()

    /** The settings file is private to PrinterPrefs, so find it after a save instead of hard-coding it. */
    private fun rawPrefs() = run {
        PrinterPrefs(context).save(DriverSettings())
        val names = java.io.File(context.applicationInfo.dataDir, "shared_prefs").list().orEmpty()
        val name = names.map { it.removeSuffix(".xml") }
            .single { context.getSharedPreferences(it, Context.MODE_PRIVATE).contains("saved_printers_json") }
        context.getSharedPreferences(name, Context.MODE_PRIVATE)
    }

    @Test
    fun freshInstall_startsInEasyModeWithNoPrinters() {
        val settings = reload()
        assertFalse(settings.advancedMode)
        assertTrue(settings.showHelpHints)
        assertTrue(settings.savedPrinters.isEmpty())
        assertNull(settings.activePrinter)
    }

    @Test
    fun everyAppLevelSettingSurvivesARestart() {
        val saved = DriverSettings(
            pdfStitchTrimMargins = false,
            pdfAutoRotateLandscape = true,
            smartCropLabels = false,
            cropMode = CropPreset.TOP_HALF,
            crispBarcodeMode = false,
            sharedTextDefaultMode = TextPrintMode.NOTE,
            systemPrintLengthMode = SystemPrintLengthMode.PICKED_LENGTH,
            showHelpHints = false,
            advancedMode = true,
            customPresets = listOf(
                CustomMediaPreset(
                    id = "p1", name = "Jar", widthMm = 50f, heightMm = 30f,
                    category = M832Protocol.MediaCategory.LABEL, mediaType = M832Protocol.MediaType.GAP_LABEL
                )
            )
        )
        PrinterPrefs(context).save(saved)
        assertEquals(saved, reload())
    }

    @Test
    fun everyTemplateSurvivesARestartUnchanged() {
        val printers = DriverRegistry.templates.map { SavedPrinterProfile.fromTemplate(it) }
        PrinterPrefs(context).save(DriverSettings(savedPrinters = printers, activePrinterId = printers[2].id))
        val loaded = reload()
        assertEquals(printers, loaded.savedPrinters)
        assertEquals(printers[2], loaded.activePrinter)
    }

    @Test
    fun switchingModes_neverChangesTheSavedPrinter() {
        val printer = SavedPrinterProfile(
            name = "Desk", protocolFamily = ProtocolFamily.ESC_POS_RASTER, transportMode = TransportMode.CLASSIC_SPP,
            bluetoothMac = "00:11:22:33:44:55", dpi = 203, headWidthDots = 576, activeRollWidthDots = 384, pacingDelayMs = 9L
        )
        val original = DriverSettings(savedPrinters = listOf(printer), activePrinterId = printer.id)
        for (advanced in listOf(true, false)) {
            PrinterPrefs(context).save(reload().copy(savedPrinters = original.savedPrinters, activePrinterId = printer.id, advancedMode = advanced))
            val loaded = reload()
            assertEquals(advanced, loaded.advancedMode)
            assertEquals(printer, loaded.activePrinter)
        }
    }

    @Test
    fun upgradeFromAVersionWithoutEasyMode_keepsPrintersAndStartsEasy() {
        val printer = SavedPrinterProfile(name = "Old faithful", bluetoothMac = "00:11:22:33:44:55")
        val raw = rawPrefs()
        PrinterPrefs(context).save(DriverSettings(savedPrinters = listOf(printer), activePrinterId = printer.id, advancedMode = true))
        raw.edit().remove("advanced_mode").commit()
        val loaded = reload()
        assertFalse(loaded.advancedMode)
        assertEquals(listOf(printer), loaded.savedPrinters)
    }

    @Test
    fun damagedOrUnknownValues_fallBackInsteadOfCrashing() {
        rawPrefs().edit()
            .putString("saved_printers_json", "{not json")
            .putString("custom_presets_json", "[[[")
            .putString("crop_mode", "NO_SUCH_CROP")
            .putString("shared_text_default_mode", "???")
            .commit()
        val loaded = reload()
        assertTrue(loaded.savedPrinters.isEmpty())
        assertTrue(loaded.customPresets.isEmpty())
        assertEquals(CropPreset.AUTO_SMART, loaded.cropMode)
        assertEquals(TextPrintMode.BANNER, loaded.sharedTextDefaultMode)
    }

    @Test
    fun activePrinterThatNoLongerExists_fallsBackToTheFirstOne() {
        val printer = SavedPrinterProfile(name = "Only one")
        PrinterPrefs(context).save(DriverSettings(savedPrinters = listOf(printer), activePrinterId = "gone"))
        assertEquals(printer.id, reload().activePrinterId)
    }

    @Test
    fun history_keepsNewestTenAcrossRestartsAndClears() {
        repeat(12) { i ->
            PrintHistoryStore(context).record(PrintHistoryEntry("id$i", i.toLong(), "Job $i", "", PrintJobKind.TEXT_BANNER, "{}"))
        }
        val loaded = PrintHistoryStore(context).load()
        assertEquals((11 downTo 2).map { "id$it" }, loaded.map { it.id })
        PrintHistoryStore(context).clear()
        assertTrue(PrintHistoryStore(context).load().isEmpty())
    }
}
