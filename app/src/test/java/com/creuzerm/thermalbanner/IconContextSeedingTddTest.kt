package com.creuzerm.thermalbanner

import com.creuzerm.thermalbanner.icons.IconPluginContract
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IconContextSeedingTddTest {

    @Test
    fun extractBannerContextText_handlesSimpleMultilineBlankAndLengthCap() {
        assertNull(IconPluginContract.extractBannerContextText(null))
        assertNull(IconPluginContract.extractBannerContextText(""))
        assertNull(IconPluginContract.extractBannerContextText("   \n\t  "))

        assertEquals(
            "HAPPY BIRTHDAY!",
            IconPluginContract.extractBannerContextText("  HAPPY BIRTHDAY! \n")
        )

        val multiline = "• Rule 1: Stay safe\n• Rule 2: Have fun"
        assertEquals(multiline, IconPluginContract.extractBannerContextText("\n$multiline  "))

        val exact500 = "x".repeat(500)
        assertEquals(exact500, IconPluginContract.extractBannerContextText(exact500))

        val over500 = "y".repeat(640)
        val capped = IconPluginContract.extractBannerContextText(over500)
        assertNotNull(capped)
        assertEquals(500, capped!!.length)
    }

    @Test
    fun extractLabelContextText_combinesTitleAndSubtitleForNonSensitiveTemplates() {
        assertEquals(
            "GARAGE BIN #04 - Holiday Lights & Extension Cords",
            IconPluginContract.extractLabelContextText(
                templateName = "STORAGE_BIN",
                title = " GARAGE BIN #04 ",
                subtitle = " Holiday Lights & Extension Cords "
            )
        )
        assertEquals(
            "Event Pass",
            IconPluginContract.extractLabelContextText("QR_TEXT", "Event Pass", "   ")
        )
        assertEquals(
            "Warehouse Aisle 3",
            IconPluginContract.extractLabelContextText("BARCODE_128", null, "Warehouse Aisle 3")
        )
        assertNull(IconPluginContract.extractLabelContextText("STORAGE_BIN", "  ", ""))

        val longTitle = "A".repeat(300)
        val longSub = "B".repeat(300)
        val capped = IconPluginContract.extractLabelContextText("QR_TEXT", longTitle, longSub)
        assertNotNull(capped)
        assertEquals(500, capped!!.length)
    }

    @Test
    fun extractLabelContextText_protectsWifiSecretsAndDeduplicatesWifiPrefix() {
        val guestWifi = IconPluginContract.extractLabelContextText(
            templateName = "WIFI_QR",
            title = "Guest Network",
            subtitle = "CorrectHorseBatteryStaple99!"
        )
        assertEquals("Wi-Fi - Guest Network", guestWifi)
        assertFalse(guestWifi!!.contains("CorrectHorseBatteryStaple99!"))

        assertEquals(
            "Wi-Fi",
            IconPluginContract.extractLabelContextText("wifi_qr", "Wi-Fi", "SecretPass")
        )
        assertEquals(
            "Wi-Fi",
            IconPluginContract.extractLabelContextText("WIFI_QR", "wi-fi", "SecretPass")
        )
        assertEquals(
            "Wi-Fi",
            IconPluginContract.extractLabelContextText("WIFI_QR", "   ", "SecretPass")
        )
    }

    @Test
    fun extractLabelContextText_neverLeaksPersonalAddressFields() {
        val upper = IconPluginContract.extractLabelContextText(
            templateName = "ADDRESS",
            title = "Alice Example\n123 Maple St",
            subtitle = "Bob Example\n999 Oak Blvd, Austin TX"
        )
        assertEquals("mail shipping address", upper)
        assertFalse(upper!!.contains("Maple"))
        assertFalse(upper.contains("Austin"))

        val lower = IconPluginContract.extractLabelContextText("address", "Private", "Home")
        assertEquals("mail shipping address", lower)
    }

    @Test
    fun extractMediaContextText_acceptsSemanticFilenamesAndRejectsGenericCameraNames() {
        assertEquals("Summer BBQ Flyer", IconPluginContract.extractMediaContextText("Summer_BBQ_Flyer.pdf"))
        assertEquals("Birthday Invite 2026", IconPluginContract.extractMediaContextText("Birthday-Invite-2026.png"))
        assertEquals("Photo Booth Banner", IconPluginContract.extractMediaContextText("Photo_Booth_Banner.webp"))
        assertEquals("Garage.Sale.Sign", IconPluginContract.extractMediaContextText("Garage.Sale.Sign.jpg"))

        val rejected = listOf(
            null,
            "",
            "   ",
            "Selected File",
            "Untitled.pdf",
            "document.pdf",
            "image.png",
            "photo.jpg",
            "IMG_20261221_123456.jpg",
            "PXL_20261221_123456789.jpg",
            "DSC_0042.JPG",
            "Screenshot_20261221-181709.png",
            "scan_001.pdf",
            "WhatsApp_20261221.jpg",
            "123456789.png",
            "550e8400-e29b-41d4-a716-446655440000.jpg"
        )
        for (candidate in rejected) {
            assertNull("Expected null for '$candidate'", IconPluginContract.extractMediaContextText(candidate))
        }
    }

    @Test
    fun contextContract_usesExpectedExtraKeyAndVendorNeutralAddons() {
        assertEquals(
            "com.creuzerm.thermalbanner.extra.CONTEXT_TEXT",
            IconPluginContract.EXTRA_CONTEXT_TEXT
        )
        assertTrue(IconPluginContract.CURATED_ADDONS.isNotEmpty())
        for (addon in IconPluginContract.CURATED_ADDONS) {
            assertFalse(addon.repoUrl.contains("192.168."))
            assertFalse(addon.releasesUrl.contains("192.168."))
            assertTrue(addon.repoUrl.startsWith("https://"))
        }
    }
}
