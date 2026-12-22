package com.creuzerm.thermalbanner

import com.creuzerm.thermalbanner.data.DriverSettings
import com.creuzerm.thermalbanner.render.BannerBorderStyle
import com.creuzerm.thermalbanner.render.TextBannerConfig
import com.creuzerm.thermalbanner.render.TextNoteLayoutHelper
import com.creuzerm.thermalbanner.render.TextPrintMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TextNoteModeTddTest {

    private fun monoMeasure(text: String): Float = text.length * 10f

    @Test
    fun wrapText_preservesParagraphsBlankLinesAndHangingBulletIndent() {
        val rules = """
            • Don't add to the population (no unplanned pregnancies)
            • Don't subtract from the population (no deaths or losing body parts)

            1. Stay out of the hospital, the newspaper, and jail
            - If you do end up in jail, establish dominance quickly
            [ ] Remember the judge isn't in until Monday
        """.trimIndent()

        val maxWidthPx = 220f // 22 chars max at 10px/char
        val lines = TextNoteLayoutHelper.wrapText(rules, maxWidthPx, ::monoMeasure)

        assertTrue("Expected wrapped lines", lines.size > 6)
        assertTrue("Blank line should be preserved", lines.any { it.text.isEmpty() })

        // First line of bullet starts at 0 indent with bullet prefix; continuation lines get hanging indent.
        val firstLine = lines.first()
        assertEquals(0f, firstLine.indentPx, 0.01f)
        assertTrue(firstLine.text.startsWith("• "))
        assertTrue("Continuation line should indent to align under bullet text", lines[1].indentPx > 0f)
        assertTrue(lines[1].indentPx <= maxWidthPx * 0.25f + 0.01f)

        // Every non-blank line + its indent must stay inside maxWidthPx.
        for (line in lines) {
            if (line.text.isNotEmpty()) {
                assertTrue(
                    "Line '${line.text}' (indent=${line.indentPx}) exceeded $maxWidthPx",
                    line.indentPx + monoMeasure(line.text) <= maxWidthPx + 0.01f
                )
            }
        }
    }

    @Test
    fun wrapText_splitsLongUnbrokenTokensWithoutOverflowingRollWidth() {
        val url = "https://example.com/very-long-tracking-token-0123456789abcdef0123456789"
        val maxWidthPx = 150f // 15 chars max at 10px/char (e.g. narrow 57mm pocket roll)
        val lines = TextNoteLayoutHelper.wrapText(url, maxWidthPx, ::monoMeasure)

        assertTrue(lines.size >= 4)
        for (line in lines) {
            assertTrue(
                "Token slice '${line.text}' exceeded $maxWidthPx",
                line.indentPx + monoMeasure(line.text) <= maxWidthPx + 0.01f
            )
        }
        assertEquals(url, lines.joinToString("") { it.text })
    }

    @Test
    fun wrapText_handlesEmptyAndBlankInputSafely() {
        val empty = TextNoteLayoutHelper.wrapText("", 300f, ::monoMeasure)
        assertEquals(1, empty.size)

        val blanks = TextNoteLayoutHelper.wrapText("   \n\t\n  ", 300f, ::monoMeasure)
        assertEquals(1, blanks.size)
    }

    @Test
    fun noteSizingMath_scalesCleanlyForPocket203DpiAndWide300Dpi() {
        assertEquals(8f, TextNoteLayoutHelper.clampNoteFontSizePt(2f), 0.01f)
        assertEquals(48f, TextNoteLayoutHelper.clampNoteFontSizePt(90f), 0.01f)
        assertEquals(18f, TextNoteLayoutHelper.clampNoteFontSizePt(18f), 0.01f)

        // 18pt at 300 DPI = 75px; 18pt at 203 DPI = 50.75px
        assertEquals(75f, TextNoteLayoutHelper.noteFontSizePx(18f, 300), 0.01f)
        assertEquals(50.75f, TextNoteLayoutHelper.noteFontSizePx(18f, 203), 0.01f)

        val pocketMargin = TextNoteLayoutHelper.computeNoteMarginPx(widthDots = 384, dpi = 203)
        val wideMargin = TextNoteLayoutHelper.computeNoteMarginPx(widthDots = 2352, dpi = 300)
        assertTrue(pocketMargin in 20f..92f)
        assertTrue(wideMargin in 30f..135f)
        assertTrue(wideMargin > pocketMargin)

        val shortH = TextNoteLayoutHelper.computeNoteTotalHeightDots(
            lineCount = 1,
            lineAdvancePx = 30f,
            topPadPx = 20f,
            bottomPadPx = 20f,
            headerIconPx = 0f,
            footerIconPx = 0f,
            dpi = 300
        )
        assertEquals(150, shortH) // min 0.5 inch = 150 dots at 300 DPI

        val maxH = TextNoteLayoutHelper.computeNoteTotalHeightDots(
            lineCount = 50_000,
            lineAdvancePx = 80f,
            topPadPx = 60f,
            bottomPadPx = 60f,
            headerIconPx = 0f,
            footerIconPx = 0f,
            dpi = 300
        )
        assertEquals(32 * 12 * 300, maxH)

        assertEquals("7.2 in", TextNoteLayoutHelper.formatScrollLengthLabel(0.6f))
        assertEquals("2.5 ft", TextNoteLayoutHelper.formatScrollLengthLabel(2.5f))
    }

    @Test
    fun textBannerConfig_defaultsToBannerAndIsolatesNoteBorderStyle() {
        val defaults = TextBannerConfig()
        assertEquals(TextPrintMode.BANNER, defaults.printMode)
        assertEquals(BannerBorderStyle.DOUBLE_LINE, defaults.borderStyle)
        assertEquals(BannerBorderStyle.NONE, defaults.noteBorderStyle)

        val asNote = defaults.copy(printMode = TextPrintMode.NOTE)
        assertEquals(BannerBorderStyle.NONE, asNote.noteBorderStyle)
        assertEquals(BannerBorderStyle.DOUBLE_LINE, asNote.borderStyle)
    }

    @Test
    fun driverSettings_defaultsSharedTextModeToBannerAndRemembersShareSwitches() {
        val settings = DriverSettings()
        assertEquals(TextPrintMode.BANNER, settings.sharedTextDefaultMode)
        assertEquals(setOf(TextPrintMode.BANNER, TextPrintMode.NOTE), TextPrintMode.entries.toSet())
        assertEquals(TextPrintMode.NOTE, TextNoteLayoutHelper.resolveSharedTextMode(TextPrintMode.NOTE))
        assertTrue(TextNoteLayoutHelper.shouldRememberShareModeSwitch(true))
        assertFalse(TextNoteLayoutHelper.shouldRememberShareModeSwitch(false))
    }
}
