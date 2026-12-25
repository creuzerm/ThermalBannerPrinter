package com.creuzerm.thermalbanner

import com.creuzerm.thermalbanner.icons.BannerIconSlot
import com.creuzerm.thermalbanner.icons.CachedIconRef
import com.creuzerm.thermalbanner.icons.IconLayoutMath
import com.creuzerm.thermalbanner.icons.IconOverlay
import com.creuzerm.thermalbanner.icons.IconPluginContract
import com.creuzerm.thermalbanner.icons.IconThermalStyle
import com.creuzerm.thermalbanner.icons.SvgSanitizer
import com.creuzerm.thermalbanner.render.LabelTemplate
import com.creuzerm.thermalbanner.render.TextBannerConfig
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.URLDecoder

class IconPluginAndLayoutTddTest {

    private fun sampleIconRef(id: String = "tabler:star"): CachedIconRef = CachedIconRef(
        iconId = id,
        localFilePath = "/tmp/sample.svg",
        mimeType = "image/svg+xml",
        displayName = "Star"
    )

    @Test
    fun obtainiumDeepLink_encodesRequiredJsonFieldsAndAvoidsPii() {
        assertTrue(IconPluginContract.CURATED_ADDONS.isNotEmpty())
        for (addon in IconPluginContract.CURATED_ADDONS) {
            val link = IconPluginContract.buildObtainiumDeepLink(addon)
            assertTrue(link.startsWith("obtainium://app/"))
            assertFalse("Deep link must not contain raw spaces", link.contains(" "))
            assertFalse(link.contains("192.168."))
            val encodedPayload = link.removePrefix("obtainium://app/")
            val decoded = URLDecoder.decode(encodedPayload, Charsets.UTF_8.name())
            val obj = JSONObject(decoded)
            assertEquals(addon.id, obj.getString("id"))
            assertEquals(addon.repoUrl, obj.getString("url"))
            assertEquals(addon.author, obj.getString("author"))
            assertEquals(addon.name, obj.getString("name"))
        }
    }

    @Test
    fun parseRecommendedStyle_mapsExplicitAndInvertFallback() {
        assertEquals(IconThermalStyle.SOLID, IconPluginContract.parseRecommendedStyle("SOLID", false))
        assertEquals(IconThermalStyle.INVERT, IconPluginContract.parseRecommendedStyle("SOLID", true))
        assertEquals(IconThermalStyle.OUTLINE, IconPluginContract.parseRecommendedStyle("outline", false))
        assertEquals(IconThermalStyle.INVERT, IconPluginContract.parseRecommendedStyle("INVERT", false))
        assertEquals(IconThermalStyle.INVERT, IconPluginContract.parseRecommendedStyle(null, true))
        assertEquals(IconThermalStyle.SOLID, IconPluginContract.parseRecommendedStyle(null, false))
    }

    @Test
    fun svgSanitizer_preservesSafeGeometryAndSynthesizesViewBox() {
        val raw = """<svg width="24" height="24"><g stroke="#000"><path d="M12 2L15 8H9Z"/><circle cx="12" cy="12" r="4"/></g></svg>"""
        val res = SvgSanitizer.sanitize(raw)
        assertEquals(0, res.strippedElementCount)
        assertEquals(0, res.strippedAttributeCount)
        assertFalse(res.strippedDarkBackground)
        assertTrue(res.sanitizedSvg.contains("""viewBox="0 0 24 24""""))
        assertTrue(res.sanitizedSvg.contains("""xmlns="http://www.w3.org/2000/svg""""))
        assertTrue(res.sanitizedSvg.contains("<path "))
        assertTrue(res.sanitizedSvg.contains("<circle "))
    }

    @Test(expected = IllegalArgumentException::class)
    fun svgSanitizer_rejectsDoctypeEntityPayloads() {
        val malicious = """<!DOCTYPE svg [ <!ENTITY xxe SYSTEM "file:///etc/passwd"> ]><svg viewBox="0 0 10 10"><path d="M0 0"/></svg>"""
        SvgSanitizer.sanitize(malicious)
    }

    @Test
    fun svgSanitizer_stripsScriptForeignObjectEventsAndRemoteUrls() {
        val raw = """
            <svg viewBox="0 0 100 100" onload="alert(1)">
                <script>evil()</script>
                <foreignObject x="0" y="0" width="50" height="50"><div>hi</div></foreignObject>
                <g onclick="steal()">
                    <path d="M10 10H90V90H10Z" fill="https://evil.example/bg.png" stroke="#000"/>
                </g>
            </svg>
        """.trimIndent()
        val res = SvgSanitizer.sanitize(raw)
        assertTrue(res.strippedElementCount >= 2)
        assertTrue(res.strippedAttributeCount >= 3)
        assertFalse(res.sanitizedSvg.contains("<script"))
        assertFalse(res.sanitizedSvg.contains("foreignObject"))
        assertFalse(res.sanitizedSvg.contains("onload"))
        assertFalse(res.sanitizedSvg.contains("onclick"))
        assertFalse(res.sanitizedSvg.contains("https://evil.example"))
        assertTrue(res.sanitizedSvg.contains("""stroke="#000""""))
    }

    @Test
    fun svgSanitizer_stripsGameIconsBlackBackgroundAndRewritesWhiteForeground() {
        val gameIcon = """
            <svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 512 512">
                <path d="M0 0h512v512H0z" fill="#000"/>
                <g>
                    <path fill="#fff" d="M128 128h256v256H128z"/>
                </g>
            </svg>
        """.trimIndent()
        val res = SvgSanitizer.sanitize(gameIcon, normalizeDarkBackground = true)
        assertTrue(res.strippedDarkBackground)
        assertFalse(res.sanitizedSvg.contains("M0 0h512v512H0z"))
        assertFalse(res.sanitizedSvg.contains("#fff"))
        assertTrue(res.sanitizedSvg.contains("#000000"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun svgSanitizer_rejectsOversizedPayloads() {
        val big = "<svg viewBox=\"0 0 10 10\">" + (" ".repeat(SvgSanitizer.MAX_SVG_BYTES + 32)) + "</svg>"
        SvgSanitizer.sanitize(big)
    }

    @Test(expected = IllegalArgumentException::class)
    fun svgSanitizer_rejectsNonSvgRootElement() {
        SvgSanitizer.sanitize("<html><body><p>not an svg</p></body></html>")
    }

    @Test
    fun textBannerConfig_effectiveRightIconMirrorsWhenEnabled() {
        val left = BannerIconSlot(icon = sampleIconRef(), mirrorHorizontal = false)
        val explicitRight = BannerIconSlot(icon = sampleIconRef("mdi:flag"), mirrorHorizontal = false)
        val mirroredCfg = TextBannerConfig(leftIcon = left, rightIcon = explicitRight, mirrorLeftToRight = true)
        assertEquals(left.icon.iconId, mirroredCfg.effectiveRightIcon?.icon?.iconId)
        assertTrue(mirroredCfg.effectiveRightIcon?.mirrorHorizontal == true)

        val unmirroredCfg = mirroredCfg.copy(mirrorLeftToRight = false)
        assertEquals("mdi:flag", unmirroredCfg.effectiveRightIcon?.icon?.iconId)
        assertFalse(unmirroredCfg.effectiveRightIcon?.mirrorHorizontal ?: true)
    }

    @Test
    fun iconLayoutMath_bookendLayoutReservesSpaceAndCentersText() {
        val slot = BannerIconSlot(icon = sampleIconRef(), scaleFraction = 0.8f)
        val both = IconLayoutMath.computeTextBannerBookendLayout(
            bannerLenPx = 6000f,
            bannerCrossPx = 2352f,
            paddingPx = 105f,
            borderInsetPx = 47f,
            leftSlot = slot,
            effectiveRightSlot = slot.copy(mirrorHorizontal = true)
        )
        assertNotNull(both.leftSlotRect)
        assertNotNull(both.rightSlotRect)
        assertEquals(both.reservedLeftPx, both.reservedRightPx, 1f)
        assertEquals(3000f, both.textCenterX, 2f)

        val leftOnly = IconLayoutMath.computeTextBannerBookendLayout(
            bannerLenPx = 6000f,
            bannerCrossPx = 2352f,
            paddingPx = 105f,
            borderInsetPx = 47f,
            leftSlot = slot,
            effectiveRightSlot = null
        )
        assertNotNull(leftOnly.leftSlotRect)
        assertNull(leftOnly.rightSlotRect)
        assertEquals(0f, leftOnly.reservedRightPx, 0.01f)
        assertTrue(leftOnly.textCenterX > 3000f)

        val rightOnly = IconLayoutMath.computeTextBannerBookendLayout(
            bannerLenPx = 6000f,
            bannerCrossPx = 2352f,
            paddingPx = 105f,
            borderInsetPx = 47f,
            leftSlot = null,
            effectiveRightSlot = slot
        )
        assertNull(rightOnly.leftSlotRect)
        assertNotNull(rightOnly.rightSlotRect)
        assertEquals(0f, rightOnly.reservedLeftPx, 0.01f)
        assertTrue(rightOnly.textCenterX < 3000f)

        val neither = IconLayoutMath.computeTextBannerBookendLayout(
            bannerLenPx = 6000f,
            bannerCrossPx = 2352f,
            paddingPx = 105f,
            borderInsetPx = 47f,
            leftSlot = null,
            effectiveRightSlot = null
        )
        assertNull(neither.leftSlotRect)
        assertNull(neither.rightSlotRect)
        assertEquals(0f, neither.reservedLeftPx, 0.01f)
        assertEquals(0f, neither.reservedRightPx, 0.01f)
        assertEquals(3000f, neither.textCenterX, 1f)
    }

    @Test
    fun iconLayoutMath_labelBadgeStaysWithinInnerBoundsForAllTemplates() {
        val innerL = 50f
        val innerT = 50f
        val innerW = 1000f
        val innerH = 1500f
        for (tpl in LabelTemplate.entries) {
            val rect = IconLayoutMath.computeLabelBadgeRect(tpl, innerL, innerT, innerW, innerH, 0.22f)
            assertTrue("$tpl left out of bounds", rect.left >= innerL)
            assertTrue("$tpl top out of bounds", rect.top >= innerT)
            assertTrue("$tpl right out of bounds", rect.right <= innerL + innerW)
            assertTrue("$tpl bottom out of bounds", rect.bottom <= innerT + innerH)
            assertTrue(rect.width > 0f && rect.height > 0f)
        }
    }

    @Test
    fun iconLayoutMath_overlayClampingAndBandIntersectionWorkAtBoundaries() {
        val raw = IconOverlay(
            id = "o1",
            icon = sampleIconRef(),
            normalizedX = 1.5f,
            normalizedY = -0.2f,
            scaleFraction = 2.0f,
            rotationDeg = 270f
        )
        val clamped = IconLayoutMath.clampOverlay(raw)
        assertEquals(1.0f, clamped.normalizedX, 0.001f)
        assertEquals(0.0f, clamped.normalizedY, 0.001f)
        assertEquals(0.85f, clamped.scaleFraction, 0.001f)
        assertEquals(180f, clamped.rotationDeg, 0.001f)

        val box = IconLayoutMath.computeOverlayBox(
            canvasW = 2000f,
            canvasH = 1000f,
            overlay = IconOverlay(
                id = "o2",
                icon = sampleIconRef(),
                normalizedX = 0.5f,
                normalizedY = 0.5f,
                scaleFraction = 0.2f,
                rotationDeg = 45f
            )
        )
        assertEquals(200f, box.width, 0.1f)
        assertTrue(IconLayoutMath.rectIntersectsBand(box.boundingTop, box.boundingBottom, bandStartY = 256, bandHeight = 256))
        assertFalse(IconLayoutMath.rectIntersectsBand(box.boundingTop, box.boundingBottom, bandStartY = 0, bandHeight = 256))
    }

    @Test
    fun contextTextExtractors_trimBannerTextAndProtectSensitiveFields() {
        val bullets = """
            • Don't add to the population (no unplanned pregnancies)
            • Don't subtract from the population (no deaths or losing body parts)
            • Stay out of the hospital, the newspaper, and jail
            • If you do end up in jail, establish dominance quickly (and remember the judge isn't in until Monday)
        """.trimIndent()
        val extracted = IconPluginContract.extractBannerContextText("  $bullets  ")
        // T-34: a few words from the first line only, never the whole text.
        assertEquals("Don't add to the population (no unplanned pregnancies)", extracted)
        assertNull(IconPluginContract.extractBannerContextText("   \n  "))

        val longText = "a".repeat(650)
        assertEquals(80, IconPluginContract.extractBannerContextText(longText)?.length)

        assertEquals(
            "GARAGE BIN #04 - Holiday Lights & Extension Cords",
            IconPluginContract.extractLabelContextText(
                "STORAGE_BIN",
                "GARAGE BIN #04",
                "Holiday Lights & Extension Cords"
            )
        )
        val wifiContext = IconPluginContract.extractLabelContextText(
            "WIFI_QR",
            "Guest Network",
            "SuperSecretPassword123!"
        )
        assertNotNull(wifiContext)
        assertFalse(wifiContext!!.contains("SuperSecretPassword123!"))
        assertTrue(wifiContext.contains("Wi-Fi"))
        assertTrue(wifiContext.contains("Guest Network"))

        val addrContext = IconPluginContract.extractLabelContextText(
            "ADDRESS",
            "Jane Doe\n742 Evergreen Terrace",
            "John Smith\n100 Main St"
        )
        assertEquals("mail shipping address", addrContext)
        assertFalse(addrContext!!.contains("Evergreen"))

        assertEquals("Summer BBQ Flyer", IconPluginContract.extractMediaContextText("Summer_BBQ_Flyer.pdf"))
        assertNull(IconPluginContract.extractMediaContextText("IMG_20261221_123456.jpg"))
        assertNull(IconPluginContract.extractMediaContextText("PXL_20261221_123456789.jpg"))
        assertNull(IconPluginContract.extractMediaContextText("Screenshot_20261221.png"))
        assertNull(IconPluginContract.extractMediaContextText("Selected File"))
    }
}
