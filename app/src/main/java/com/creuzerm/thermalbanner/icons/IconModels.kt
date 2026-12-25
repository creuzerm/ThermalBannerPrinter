package com.creuzerm.thermalbanner.icons

import org.json.JSONObject
import java.net.URLEncoder

enum class IconThermalStyle(val displayName: String) {
    SOLID("Solid"),
    OUTLINE("Hollow Outline"),
    INVERT("Invert Badge")
}

enum class IconPickerTarget {
    TEXT_BANNER_LEFT,
    TEXT_BANNER_RIGHT,
    TEXT_BANNER_OVERLAY,
    LABEL_BADGE,
    LABEL_OVERLAY,
    MEDIA_OVERLAY
}

data class CachedIconRef(
    val iconId: String,
    val localFilePath: String,
    val mimeType: String,
    val displayName: String,
    val sourceLibrary: String = "local",
    val author: String? = null,
    val license: String? = null,
    val sourceUrl: String? = null
) {
    val isSvg: Boolean
        get() = mimeType.contains("svg", ignoreCase = true) ||
            localFilePath.endsWith(".svg", ignoreCase = true)
}

data class BannerIconSlot(
    val icon: CachedIconRef,
    val thermalStyle: IconThermalStyle = IconThermalStyle.SOLID,
    val mirrorHorizontal: Boolean = false,
    val scaleFraction: Float = 0.78f
)

data class LabelIconSlot(
    val icon: CachedIconRef,
    val thermalStyle: IconThermalStyle = IconThermalStyle.SOLID,
    val mirrorHorizontal: Boolean = false,
    val scaleFraction: Float = 0.22f
)

data class IconOverlay(
    val id: String,
    val icon: CachedIconRef,
    val normalizedX: Float = 0.5f,
    val normalizedY: Float = 0.5f,
    val scaleFraction: Float = 0.25f,
    val rotationDeg: Float = 0f,
    val thermalStyle: IconThermalStyle = IconThermalStyle.SOLID,
    val mirrorHorizontal: Boolean = false,
    val mirrorVertical: Boolean = false
)

data class IconPluginInfo(
    val packageName: String,
    val authority: String?,
    val pickerActivityClass: String?,
    val packId: String,
    val displayName: String,
    val version: String,
    val description: String,
    val iconCount: Int,
    val supportsSvg: Boolean,
    val supportsPng: Boolean,
    val requiresInternet: Boolean
)

data class CuratedAddonEntry(
    val id: String,
    val name: String,
    val author: String,
    val repoUrl: String,
    val releasesUrl: String,
    val description: String,
    val requiresInternet: Boolean
)

data class IconImportMeta(
    val iconId: String? = null,
    val displayName: String? = null,
    val sourceLibrary: String = "local",
    val author: String? = null,
    val license: String? = null,
    val sourceUrl: String? = null,
    val recommendedInvert: Boolean = false,
    val recommendedStyle: String? = null
)

object IconPluginContract {
    const val ACTION_ICON_PACK = "com.creuzerm.thermalbanner.ACTION_ICON_PACK"
    const val ACTION_PICK_ICON = "com.creuzerm.thermalbanner.ACTION_PICK_ICON"
    const val META_PACK_AUTHORITY = "com.creuzerm.thermalbanner.ICON_PACK_AUTHORITY"

    const val EXTRA_TARGET_SURFACE = "com.creuzerm.thermalbanner.extra.TARGET_SURFACE"
    const val EXTRA_TARGET_DPI = "com.creuzerm.thermalbanner.extra.TARGET_DPI"
    const val EXTRA_PREFERRED_FORMAT = "com.creuzerm.thermalbanner.extra.PREFERRED_FORMAT"
    const val EXTRA_CONTEXT_TEXT = "com.creuzerm.thermalbanner.extra.CONTEXT_TEXT"

    private const val MAX_CONTEXT_TEXT_CHARS = 500
    private const val MAX_BANNER_CONTEXT_WORDS = 8
    private const val MAX_BANNER_CONTEXT_CHARS = 80
    private val BANNER_STOP_WORDS = setOf(
        "password", "passwords", "passcode", "pw", "pin", "wifi", "wi-fi", "ssid", "login"
    )
    private val GENERIC_MEDIA_FILENAME_REGEX = Regex(
        "^(img|pxl|dsc|screenshot|scan|vid|mov|whatsapp|signal|image|photo|doc)[\\s_\\-0-9]*$",
        RegexOption.IGNORE_CASE
    )
    private val PURE_DIGITS_OR_SEPARATOR_REGEX = Regex("^[0-9\\s_\\-]+$")
    private val UUID_REGEX = Regex("^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$", RegexOption.IGNORE_CASE)

    const val EXTRA_ICON_ID = "com.creuzerm.thermalbanner.extra.ICON_ID"
    const val EXTRA_DISPLAY_NAME = "com.creuzerm.thermalbanner.extra.DISPLAY_NAME"
    const val EXTRA_SOURCE_LIBRARY = "com.creuzerm.thermalbanner.extra.SOURCE_LIBRARY"
    const val EXTRA_AUTHOR = "com.creuzerm.thermalbanner.extra.AUTHOR"
    const val EXTRA_LICENSE = "com.creuzerm.thermalbanner.extra.LICENSE"
    const val EXTRA_SOURCE_URL = "com.creuzerm.thermalbanner.extra.SOURCE_URL"
    const val EXTRA_RECOMMENDED_INVERT = "com.creuzerm.thermalbanner.extra.RECOMMENDED_INVERT"
    const val EXTRA_RECOMMENDED_STYLE = "com.creuzerm.thermalbanner.extra.RECOMMENDED_STYLE"

    val CURATED_ADDONS: List<CuratedAddonEntry> = listOf(
        CuratedAddonEntry(
            id = "com.creuzerm.thermalbanner.icons",
            name = "Thermal Banner Icons (Companion)",
            author = "creuzerm",
            repoUrl = "https://github.com/creuzerm/ThermalBannerIcons",
            releasesUrl = "https://github.com/creuzerm/ThermalBannerIcons/releases/latest",
            description = "30,000+ searchable icons across 8 open-source libraries, on-demand SVG fetch, local cache, and optional on-device AI printability inspector.",
            requiresInternet = true
        )
    )

    fun buildObtainiumDeepLink(addon: CuratedAddonEntry): String {
        val json = JSONObject().apply {
            put("id", addon.id)
            put("url", addon.repoUrl)
            put("author", addon.author)
            put("name", addon.name)
        }.toString()
        val encoded = URLEncoder.encode(json, Charsets.UTF_8.name()).replace("+", "%20")
        return "obtainium://app/$encoded"
    }

    fun parseRecommendedStyle(raw: String?, recommendedInvert: Boolean): IconThermalStyle {
        val normalized = raw?.trim()?.uppercase()
        return when (normalized) {
            "OUTLINE" -> IconThermalStyle.OUTLINE
            "INVERT" -> IconThermalStyle.INVERT
            "SOLID" -> if (recommendedInvert) IconThermalStyle.INVERT else IconThermalStyle.SOLID
            else -> if (recommendedInvert) IconThermalStyle.INVERT else IconThermalStyle.SOLID
        }
    }

    /**
     * A few words of banner or note text for an icon plugin to search with, never the whole message (T-34): only the
     * first line, nothing from a word like "password" or "Wi-Fi" onward, and no word holding a digit, "@" or a link,
     * so phone numbers, house numbers, emails, codes and web addresses stay behind. At most 8 words and 80 characters.
     */
    fun extractBannerContextText(rawText: String?): String? {
        val firstLine = rawText?.lineSequence()?.map { it.trim() }?.firstOrNull { it.isNotEmpty() } ?: return null
        val kept = mutableListOf<String>()
        for (word in firstLine.split(Regex("\\s+"))) {
            val bare = word.trim { !it.isLetterOrDigit() }.lowercase()
            if (bare in BANNER_STOP_WORDS) break
            if (word.any { it.isDigit() } || '@' in word || "://" in word || word.lowercase().startsWith("www.")) continue
            if (word.none { it.isLetter() }) continue
            kept += word
            if (kept.size == MAX_BANNER_CONTEXT_WORDS) break
        }
        return kept.joinToString(" ").take(MAX_BANNER_CONTEXT_CHARS).trim().takeIf { it.isNotEmpty() }
    }

    fun extractLabelContextText(templateName: String, title: String?, subtitle: String?): String? {
        return when (templateName.trim().uppercase()) {
            "WIFI_QR" -> {
                val safeTitle = title?.trim()?.takeIf { it.isNotEmpty() }
                listOfNotNull("Wi-Fi", safeTitle)
                    .distinctBy { it.lowercase() }
                    .joinToString(" - ")
                    .take(MAX_CONTEXT_TEXT_CHARS)
            }
            "ADDRESS" -> "mail shipping address"
            else -> {
                val parts = listOfNotNull(
                    title?.trim()?.takeIf { it.isNotEmpty() },
                    subtitle?.trim()?.takeIf { it.isNotEmpty() }
                )
                if (parts.isEmpty()) null else parts.joinToString(" - ").take(MAX_CONTEXT_TEXT_CHARS)
            }
        }
    }

    fun extractMediaContextText(displayName: String?): String? {
        val raw = displayName?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val noExt = raw.substringBeforeLast('.', raw)
        val cleaned = noExt
            .replace('_', ' ')
            .replace('-', ' ')
            .replace(Regex("\\s+"), " ")
            .trim()
        if (cleaned.isEmpty()) return null
        val lower = cleaned.lowercase()
        if (lower in setOf("selected file", "image", "photo", "document", "untitled", "file")) {
            return null
        }
        if (PURE_DIGITS_OR_SEPARATOR_REGEX.matches(cleaned) ||
            UUID_REGEX.matches(noExt.trim()) ||
            GENERIC_MEDIA_FILENAME_REGEX.matches(cleaned)
        ) {
            return null
        }
        return cleaned.take(MAX_CONTEXT_TEXT_CHARS)
    }
}
