package com.creuzerm.thermalbanner

import com.creuzerm.thermalbanner.data.DriverSettings
import com.creuzerm.thermalbanner.ui.FeatureHelpCatalog
import com.creuzerm.thermalbanner.ui.HelpArea
import com.creuzerm.thermalbanner.ui.HelpTopicId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FeatureHelpCatalogTddTest {

    @Test
    fun allHelpTopicsExistWithCompleteConciseCopy() {
        val missing = HelpTopicId.entries.filterNot { FeatureHelpCatalog.entries.containsKey(it) }
        assertTrue("Missing FeatureHelpCatalog entries for: $missing", missing.isEmpty())

        for (topicId in HelpTopicId.entries) {
            val entry = FeatureHelpCatalog.get(topicId)
            assertEquals(topicId, entry.id)
            assertTrue("${topicId.name} title blank", entry.title.isNotBlank())
            assertTrue("${topicId.name} summary blank", entry.summary.isNotBlank())
            assertTrue("${topicId.name} whenToUse blank", entry.whenToUse.isNotBlank())
            assertTrue("${topicId.name} example blank", entry.example.isNotBlank())
            assertTrue(
                "${topicId.name} summary too long (${entry.summary.length} chars)",
                entry.summary.length <= 180
            )
        }
    }

    @Test
    fun navigationGuideCoversSystemPrintAndAllFiveTabs() {
        val areasCovered = FeatureHelpCatalog.entries.keys.map { it.area }.toSet()
        assertEquals(HelpArea.entries.toSet(), areasCovered)

        val guide = FeatureHelpCatalog.navigationGuide
        assertTrue(guide.any { it.tabIndex == null })
        val tabIndices = guide.mapNotNull { it.tabIndex }.toSet()
        assertEquals(setOf(0, 1, 2, 3, 4), tabIndices)
        for (section in guide) {
            assertTrue(section.tabLabel.isNotBlank())
            assertTrue(section.headline.isNotBlank())
            assertTrue(section.description.isNotBlank())
        }
    }

    @Test
    fun helpCatalogContainsNoVendorBrandNamesOrPii() {
        val forbiddenTokens = listOf(
            "phomemo",
            "core innovations",
            "ctp500",
            "epson",
            "brother",
            "dymo",
            "zebra",
            "niimbot",
            "c:\\users",
            "creuzerm@"
        )
        for ((topicId, entry) in FeatureHelpCatalog.entries) {
            val combined = "${entry.title} ${entry.summary} ${entry.whenToUse} ${entry.example}".lowercase()
            for (token in forbiddenTokens) {
                assertFalse("Help entry '${topicId.name}' contains forbidden token '$token'", combined.contains(token))
            }
        }
        for (section in FeatureHelpCatalog.navigationGuide) {
            val combined = "${section.tabLabel} ${section.headline} ${section.description}".lowercase()
            for (token in forbiddenTokens) {
                assertFalse("Navigation guide '${section.tabLabel}' contains forbidden token '$token'", combined.contains(token))
            }
        }
    }

    @Test
    fun driverSettingsShowHelpHintsDefaultsTrueAndCopiesCleanly() {
        val defaults = DriverSettings()
        assertTrue(defaults.showHelpHints)
        val hidden = defaults.copy(showHelpHints = false)
        assertFalse(hidden.showHelpHints)
    }
}
