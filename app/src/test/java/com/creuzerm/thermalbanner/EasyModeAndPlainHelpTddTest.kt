package com.creuzerm.thermalbanner

import com.creuzerm.thermalbanner.data.CropPreset
import com.creuzerm.thermalbanner.data.DriverSettings
import com.creuzerm.thermalbanner.icons.IconThermalStyle
import com.creuzerm.thermalbanner.protocol.DriverRegistry
import com.creuzerm.thermalbanner.protocol.M832Protocol
import com.creuzerm.thermalbanner.render.BannerTextStyle
import com.creuzerm.thermalbanner.render.LabelTemplate
import com.creuzerm.thermalbanner.render.TextPrintMode
import com.creuzerm.thermalbanner.ui.EasyLabels
import com.creuzerm.thermalbanner.ui.GlossaryTerm
import com.creuzerm.thermalbanner.ui.HelpTopicId
import com.creuzerm.thermalbanner.ui.PlainLanguageHelp
import com.creuzerm.thermalbanner.ui.PrintStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EasyModeAndPlainHelpTddTest {

    private val brands = listOf(
        "phomemo", "core innovations", "ctp500", "epson", "brother", "dymo", "zebra", "niimbot"
    )

    /** Terms that must be taught through the word list, never dropped into a plain explanation. */
    private val jargon = Regex(
        "\\b(dither\\w*|raster|luma|drain|buffer|gatt|spp|mtu|protocol|firmware|dpi|1-bit|die-cut|telemetry|payload|0x\\w+|esc/pos|msb|lsb)\\b",
        RegexOption.IGNORE_CASE
    )

    private val hexOrWireDetail = Regex("0x|\\b1F 11\\b|\\b51 78\\b|GS v|ESC/POS|\\bDPI\\b|\\bpx\\b", RegexOption.IGNORE_CASE)

    /** Flesch-Kincaid grade with a vowel-group syllable estimate; good enough to catch dense copy. */
    private fun gradeLevel(text: String): Double {
        val sentences = text.split(Regex("[.!?](\\s|$)")).count { it.isNotBlank() }.coerceAtLeast(1)
        val words = Regex("[A-Za-z']+").findAll(text).map { it.value.lowercase() }.toList()
        val syllables = words.sumOf { word ->
            val trimmed = if (word.length > 3 && word.endsWith("e") && !word.endsWith("le")) word.dropLast(1) else word
            Regex("[aeiouy]+").findAll(trimmed).count().coerceAtLeast(1)
        }
        return 0.39 * words.size / sentences + 11.8 * syllables / words.size - 15.59
    }

    @Test
    fun everyHelpTopicHasPlainLanguageCopy() {
        val missing = HelpTopicId.entries.filterNot { PlainLanguageHelp.entries.containsKey(it) }
        assertTrue("Missing plain help for: $missing", missing.isEmpty())
        for ((topic, help) in PlainLanguageHelp.entries) {
            assertTrue("${topic.name} label", help.label.isNotBlank() && help.label.length <= 40)
            assertTrue("${topic.name} text too long (${help.text.length})", help.text.length in 20..200)
        }
    }

    @Test
    fun plainCopyReadsAtAnEarlyTeenLevel() {
        val tooHard = PlainLanguageHelp.entries.mapValues { gradeLevel(it.value.text) }.filterValues { it > 8.0 }
        assertTrue("Above 8th grade: $tooHard", tooHard.isEmpty())
        val hardTerms = GlossaryTerm.entries.associateWith { gradeLevel(it.meaning) }.filterValues { it > 9.0 }
        assertTrue("Definitions above 9th grade: $hardTerms", hardTerms.isEmpty())
    }

    @Test
    fun plainCopyAvoidsUnexplainedJargonAndBrands() {
        for ((topic, help) in PlainLanguageHelp.entries) {
            val copy = "${help.label} ${help.text}"
            assertNull("${topic.name} uses jargon: ${jargon.find(copy)?.value}", jargon.find(copy))
            assertTrue("${topic.name} names a brand", brands.none { copy.lowercase().contains(it) })
        }
        for (term in GlossaryTerm.entries) {
            assertTrue("${term.name} names a brand", brands.none { "${term.word} ${term.meaning}".lowercase().contains(it) })
        }
    }

    @Test
    fun everyGlossaryTermIsTaughtBesideAControl() {
        val taught = PlainLanguageHelp.entries.values.flatMap { it.terms }.toSet()
        assertEquals(emptyList<GlossaryTerm>(), GlossaryTerm.entries.filterNot { it in taught })
    }

    @Test
    fun easyModeIsTheDefaultAndSwitchingKeepsEverythingElse() {
        val defaults = DriverSettings()
        assertFalse(defaults.advancedMode)
        val switched = defaults.copy(advancedMode = true).copy(advancedMode = false)
        assertEquals(defaults, switched)
    }

    @Test
    fun easyLabelsHideWireDetails() {
        val labels = TextPrintMode.entries.map { EasyLabels.of(it) } +
            BannerTextStyle.entries.map { EasyLabels.of(it) } +
            M832Protocol.MediaCategory.entries.map { EasyLabels.of(it) } +
            M832Protocol.MediaType.entries.map { EasyLabels.of(it) } +
            M832Protocol.Darkness.entries.map { EasyLabels.of(it) } +
            CropPreset.entries.map { EasyLabels.of(it) } +
            LabelTemplate.entries.map { EasyLabels.of(it) } +
            IconThermalStyle.entries.map { EasyLabels.of(it) } +
            DriverRegistry.templates.map { EasyLabels.of(it) }
        for (label in labels) {
            assertFalse("Easy label '$label' shows a wire detail", hexOrWireDetail.containsMatchIn(label))
        }
        val templates = DriverRegistry.templates.map { EasyLabels.of(it) }
        assertEquals("Template names must be distinct", templates.size, templates.toSet().size)
    }

    @Test
    fun easyProgressNeverShowsBytesOrDrainWording() {
        val states = listOf(
            PrintStatus(isPrinting = true),
            PrintStatus(isPrinting = true, progress = 0.5f, bytesSent = 5_000, totalBytes = 10_000, kbPerSec = 12f),
            PrintStatus(isPrinting = true, isFlowPaused = true),
            PrintStatus(isPrinting = true, isDraining = true, drainRemainingSec = 5, drainTotalSec = 10),
            PrintStatus(isPrinting = true, isDraining = true, drainConfirmedByPrinter = true)
        )
        for (status in states) {
            val copy = "${EasyLabels.progressTitle(status)} ${EasyLabels.progressDetail(status)}"
            assertFalse(copy, Regex("KB|bytes|drain|buffer", RegexOption.IGNORE_CASE).containsMatchIn(copy))
        }
        assertTrue(EasyLabels.progressDetail(states[1]).contains("50%"))
    }

    @Test
    fun easyErrorsNeverShowTechnicalDetail() {
        val technical = Regex("\\b(GATT|BLE|SPP|USB|status|bulk|socket|content|null|EACCES|SVG|URI)\\b|[0-9]{2,}|_", RegexOption.IGNORE_CASE)
        val raw = listOf(
            "GATT service discovery failed (133)", "Could not open SPP connection: read failed, socket might closed, read ret: -1",
            "BLE characteristic write failed with status=14", "USB bulk transfer failed at 4096 bytes (code=-1)",
            "Unable to open image URI: content://media/external/images/42",
            "Missing BLUETOOTH_CONNECT permission", "open failed: EACCES (Permission denied)", "null"
        )
        for (detail in raw) {
            for (copy in listOf(
                EasyLabels.idleMessage("Failed: $detail"), EasyLabels.idleMessage("Error: $detail"),
                EasyLabels.mediaError(detail)
            )) {
                assertFalse("'$detail' became '$copy'", technical.containsMatchIn(copy.orEmpty()))
                assertTrue("'$copy' must say what to do", Regex("again|Allow|another").containsMatchIn(copy.orEmpty()))
            }
        }
    }

    @Test
    fun easyErrorsKeepASpecificFixWhenTheCauseIsKnown() {
        assertTrue(EasyLabels.idleMessage("Failed: Bluetooth is turned off")!!.contains("Turn it on"))
        assertTrue(EasyLabels.idleMessage("Failed: Missing BLUETOOTH_CONNECT permission")!!.contains("Allow"))
        assertTrue(EasyLabels.idleMessage("Failed: USB printer disconnected")!!.contains("cable"))
        val gone = "Cached document is no longer available — please share or pick the file again."
        assertTrue(EasyLabels.idleMessage("Failed: $gone")!!.contains("Choose it again"))
        assertTrue(EasyLabels.mediaError(gone).contains("Choose it again"))
    }

    @Test
    fun easyIdleMessages() {
        assertNull(EasyLabels.idleMessage("Ready"))
        assertEquals("All done!", EasyLabels.idleMessage("Banner complete"))
        assertEquals("Something new", EasyLabels.idleMessage("Something new"))
    }

    @Test
    fun printerStatusOnlyReportsWhatThePrinterSaid() {
        val status = M832Protocol.PrinterHardwareStatus(null, paperOk = false, coverClosed = null, overheat = null, rawHex = "AA")
        assertEquals(listOf("Out of paper"), EasyLabels.statusLines(status))
        val silent = M832Protocol.PrinterHardwareStatus(null, null, null, null, rawHex = "")
        assertEquals(1, EasyLabels.statusLines(silent).size)
        assertTrue(EasyLabels.statusLines(silent).single().contains("did not say"))
    }
}
