package com.creuzerm.thermalbanner.icons

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import com.creuzerm.thermalbanner.render.ImageUriDecoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest

class IconPluginRepository(private val context: Context) {

    private val cacheDir: File by lazy {
        File(context.filesDir, "icon_cache").apply { mkdirs() }
    }

    fun discoverInstalledPlugins(): List<IconPluginInfo> {
        val pm = context.packageManager
        val packProviders = queryIntentContentProvidersCompat(pm, Intent(IconPluginContract.ACTION_ICON_PACK))
        val pickerActivities = queryIntentActivitiesCompat(pm, Intent(IconPluginContract.ACTION_PICK_ICON))

        val byPkg = LinkedHashMap<String, MutablePluginBuilder>()

        for (ri in packProviders) {
            val pi = ri.providerInfo ?: continue
            val b = byPkg.getOrPut(pi.packageName) {
                MutablePluginBuilder(
                    packageName = pi.packageName,
                    defaultName = pi.loadLabel(pm).toString().ifBlank { pi.packageName }
                )
            }
            b.authority = pi.authority
        }

        for (ri in pickerActivities) {
            val ai = ri.activityInfo ?: continue
            val b = byPkg.getOrPut(ai.packageName) {
                MutablePluginBuilder(
                    packageName = ai.packageName,
                    defaultName = ai.loadLabel(pm).toString().ifBlank { ai.packageName }
                )
            }
            b.pickerActivityClass = ai.name
            val metaAuthority = ai.metaData?.getString(IconPluginContract.META_PACK_AUTHORITY)
            if (b.authority.isNullOrBlank() && !metaAuthority.isNullOrBlank()) {
                b.authority = metaAuthority
            }
        }

        return byPkg.values.map { builder ->
            val pkgVersion = runCatching {
                @Suppress("DEPRECATION")
                val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.getPackageInfo(builder.packageName, PackageManager.PackageInfoFlags.of(0))
                } else {
                    pm.getPackageInfo(builder.packageName, 0)
                }
                pkgInfo.versionName ?: "1.0"
            }.getOrDefault("1.0")

            var packId = builder.packageName
            var displayName = builder.defaultName
            var version = pkgVersion
            var description = ""
            var iconCount = 0
            var supportsSvg = true
            var supportsPng = true
            var requiresInternet = false

            val authority = builder.authority
            if (!authority.isNullOrBlank()) {
                runCatching {
                    val packUri = Uri.parse("content://$authority/pack")
                    context.contentResolver.query(packUri, null, null, null, null)?.use { cursor ->
                        if (cursor.moveToFirst()) {
                            cursor.getStringOrNull("pack_id")?.let { packId = it }
                            cursor.getStringOrNull("display_name")?.let { displayName = it }
                            cursor.getStringOrNull("version")?.let { version = it }
                            cursor.getStringOrNull("description")?.let { description = it }
                            cursor.getIntOrNull("icon_count")?.let { iconCount = it }
                            cursor.getIntOrNull("supports_svg")?.let { supportsSvg = it != 0 }
                            cursor.getIntOrNull("supports_png")?.let { supportsPng = it != 0 }
                            cursor.getIntOrNull("requires_internet")?.let { requiresInternet = it != 0 }
                        }
                    }
                }
            }

            IconPluginInfo(
                packageName = builder.packageName,
                authority = authority,
                pickerActivityClass = builder.pickerActivityClass,
                packId = packId,
                displayName = displayName,
                version = version,
                description = description,
                iconCount = iconCount,
                supportsSvg = supportsSvg,
                supportsPng = supportsPng,
                requiresInternet = requiresInternet
            )
        }.sortedBy { it.displayName.lowercase() }
    }

    fun isPackageInstalled(packageName: String): Boolean = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.packageManager.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(packageName, 0)
        }
        true
    }.getOrDefault(false)

    suspend fun importFromUri(uri: Uri, meta: IconImportMeta = IconImportMeta()): CachedIconRef =
        withContext(Dispatchers.IO) {
            val resolver = context.contentResolver
            val resolvedMime = resolver.getType(uri)?.lowercase()
            val displayName = meta.displayName?.takeIf { it.isNotBlank() }
                ?: queryDisplayName(uri)
                ?: uri.lastPathSegment?.substringAfterLast('/')
                ?: "Custom Icon"

            val rawBytes = resolver.openInputStream(uri)?.use { input ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(8192)
                var total = 0
                while (true) {
                    val read = input.read(buf)
                    if (read <= 0) break
                    total += read
                    require(total <= MAX_IMPORT_BYTES) {
                        "Icon file exceeds ${MAX_IMPORT_BYTES / (1024 * 1024)} MB limit"
                    }
                    out.write(buf, 0, read)
                }
                out.toByteArray()
            } ?: throw IllegalStateException("Cannot open icon stream from URI")

            require(rawBytes.isNotEmpty()) { "Selected icon file is empty" }

            val looksLikeSvg = resolvedMime?.contains("svg") == true ||
                displayName.endsWith(".svg", ignoreCase = true) ||
                looksLikeSvgPayload(rawBytes)

            if (looksLikeSvg) {
                val rawText = rawBytes.toString(Charsets.UTF_8)
                val sanitized = SvgSanitizer.sanitize(rawText, normalizeDarkBackground = true)
                val outBytes = sanitized.sanitizedSvg.toByteArray(Charsets.UTF_8)
                val hash = sha256Hex(outBytes).take(16)
                val targetFile = File(cacheDir, "icon_$hash.svg")
                targetFile.writeBytes(outBytes)
                CachedIconRef(
                    iconId = meta.iconId ?: "local:$hash",
                    localFilePath = targetFile.absolutePath,
                    mimeType = "image/svg+xml",
                    displayName = displayName.removeSuffix(".svg").removeSuffix(".SVG"),
                    sourceLibrary = meta.sourceLibrary,
                    author = meta.author,
                    license = meta.license,
                    sourceUrl = meta.sourceUrl
                )
            } else {
                val decoded = ImageUriDecoder.decodeRawAndOrientation(resolver, uri, maxSourceDimension = 1400)
                val bmp = decoded.bitmap
                try {
                    val pngStream = ByteArrayOutputStream()
                    bmp.compress(Bitmap.CompressFormat.PNG, 100, pngStream)
                    val outBytes = pngStream.toByteArray()
                    val hash = sha256Hex(outBytes).take(16)
                    val targetFile = File(cacheDir, "icon_$hash.png")
                    FileOutputStream(targetFile).use { it.write(outBytes) }
                    CachedIconRef(
                        iconId = meta.iconId ?: "local:$hash",
                        localFilePath = targetFile.absolutePath,
                        mimeType = "image/png",
                        displayName = displayName.substringBeforeLast('.'),
                        sourceLibrary = meta.sourceLibrary,
                        author = meta.author,
                        license = meta.license,
                        sourceUrl = meta.sourceUrl
                    )
                } finally {
                    if (!bmp.isRecycled) bmp.recycle()
                }
            }
        }

    private fun queryDisplayName(uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()

    private fun looksLikeSvgPayload(bytes: ByteArray): Boolean {
        val head = bytes.copyOfRange(0, minOf(bytes.size, 512))
            .toString(Charsets.UTF_8)
            .trimStart()
            .lowercase()
        return head.startsWith("<svg") || (head.startsWith("<?xml") && head.contains("<svg"))
    }

    private fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }

    private data class MutablePluginBuilder(
        val packageName: String,
        val defaultName: String,
        var authority: String? = null,
        var pickerActivityClass: String? = null
    )

    private fun android.database.Cursor.getStringOrNull(colName: String): String? {
        val idx = getColumnIndex(colName)
        return if (idx >= 0 && !isNull(idx)) getString(idx) else null
    }

    private fun android.database.Cursor.getIntOrNull(colName: String): Int? {
        val idx = getColumnIndex(colName)
        return if (idx >= 0 && !isNull(idx)) getInt(idx) else null
    }

    @Suppress("DEPRECATION")
    private fun queryIntentContentProvidersCompat(pm: PackageManager, intent: Intent) =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentContentProviders(
                intent,
                PackageManager.ResolveInfoFlags.of(PackageManager.GET_META_DATA.toLong())
            )
        } else {
            pm.queryIntentContentProviders(intent, PackageManager.GET_META_DATA)
        }

    @Suppress("DEPRECATION")
    private fun queryIntentActivitiesCompat(pm: PackageManager, intent: Intent) =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(
                intent,
                PackageManager.ResolveInfoFlags.of(PackageManager.GET_META_DATA.toLong())
            )
        } else {
            pm.queryIntentActivities(intent, PackageManager.GET_META_DATA)
        }

    companion object {
        private const val MAX_IMPORT_BYTES = 4 * 1024 * 1024

        fun buildPickerIntent(
            plugin: IconPluginInfo,
            targetSurface: String,
            targetDpi: Int,
            contextText: String? = null
        ): Intent {
            val intent = Intent(IconPluginContract.ACTION_PICK_ICON).apply {
                setPackage(plugin.packageName)
                if (!plugin.pickerActivityClass.isNullOrBlank()) {
                    component = ComponentName(plugin.packageName, plugin.pickerActivityClass)
                }
                putExtra(IconPluginContract.EXTRA_TARGET_SURFACE, targetSurface)
                putExtra(IconPluginContract.EXTRA_TARGET_DPI, targetDpi)
                putExtra(IconPluginContract.EXTRA_PREFERRED_FORMAT, "image/svg+xml")
                val cleanedContext = contextText?.trim()?.takeIf { it.isNotEmpty() }?.take(500)
                if (cleanedContext != null) {
                    putExtra(IconPluginContract.EXTRA_CONTEXT_TEXT, cleanedContext)
                }
            }
            return intent
        }

        fun parsePickerResult(data: Intent?): Pair<Uri, IconImportMeta>? {
            val uri = data?.data ?: return null
            val meta = IconImportMeta(
                iconId = data.getStringExtra(IconPluginContract.EXTRA_ICON_ID),
                displayName = data.getStringExtra(IconPluginContract.EXTRA_DISPLAY_NAME),
                sourceLibrary = data.getStringExtra(IconPluginContract.EXTRA_SOURCE_LIBRARY) ?: "plugin",
                author = data.getStringExtra(IconPluginContract.EXTRA_AUTHOR),
                license = data.getStringExtra(IconPluginContract.EXTRA_LICENSE),
                sourceUrl = data.getStringExtra(IconPluginContract.EXTRA_SOURCE_URL),
                recommendedInvert = data.getBooleanExtra(IconPluginContract.EXTRA_RECOMMENDED_INVERT, false),
                recommendedStyle = data.getStringExtra(IconPluginContract.EXTRA_RECOMMENDED_STYLE)
            )
            return uri to meta
        }

        fun launchObtainiumOrFallback(context: Context, addon: CuratedAddonEntry) {
            val pm = context.packageManager
            val obtainiumIntent = Intent(
                Intent.ACTION_VIEW,
                Uri.parse(IconPluginContract.buildObtainiumDeepLink(addon))
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (obtainiumIntent.resolveActivity(pm) != null) {
                context.startActivity(obtainiumIntent)
                return
            }
            val fallbackIntent = Intent(
                Intent.ACTION_VIEW,
                Uri.parse(addon.releasesUrl)
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { context.startActivity(fallbackIntent) }
        }
    }
}
