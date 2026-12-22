package com.creuzerm.thermalbanner.data

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

/**
 * Bounded local cache for staged system PrintService PDFs and transient Share/OpenDocument media.
 * Keeping staged media in a dedicated cache subdirectory lets users print a second time,
 * tweak preview/crop settings, retry on transport errors, or reprint from history without
 * hitting ENOENT on deleted temp files or expired URI permissions.
 */
object PrintMediaCache {

    const val SUBDIR_NAME = "staged_media"
    const val DEFAULT_MAX_FILES = 12
    const val DEFAULT_MAX_TOTAL_BYTES = 64L * 1024L * 1024L

    fun mediaCacheDir(baseCacheDir: File): File {
        val dir = File(baseCacheDir, SUBDIR_NAME)
        if (!dir.exists()) {
            dir.mkdirs()
        }
        return dir
    }

    fun createStagedFile(
        baseCacheDir: File,
        prefix: String = "thermal_print_",
        suffix: String = ".pdf"
    ): File {
        val dir = mediaCacheDir(baseCacheDir)
        return File.createTempFile(prefix, suffix, dir)
    }

    fun pruneCache(
        baseCacheDir: File,
        maxFiles: Int = DEFAULT_MAX_FILES,
        maxTotalBytes: Long = DEFAULT_MAX_TOTAL_BYTES,
        protectedPaths: Set<String> = emptySet()
    ): Int {
        val dir = File(baseCacheDir, SUBDIR_NAME)
        if (!dir.exists() || !dir.isDirectory) return 0

        val files = dir.listFiles()
            ?.filter { it.isFile }
            ?.sortedWith(compareByDescending<File> { it.lastModified() }.thenByDescending { it.name })
            ?: return 0

        val canonicalProtected = protectedPaths.mapTo(HashSet()) { path ->
            runCatching { File(path).canonicalPath }.getOrDefault(File(path).absolutePath)
        }

        val safeMaxFiles = maxFiles.coerceAtLeast(1)
        val safeMaxBytes = maxTotalBytes.coerceAtLeast(1L)
        var keptCount = 0
        var keptBytes = 0L
        var deleted = 0

        for (file in files) {
            val canonical = runCatching { file.canonicalPath }.getOrDefault(file.absolutePath)
            val size = file.length().coerceAtLeast(0L)
            if (canonical in canonicalProtected) {
                keptCount++
                keptBytes += size
                continue
            }
            val withinCount = keptCount < safeMaxFiles
            val withinBytes = keptCount == 0 || keptBytes + size <= safeMaxBytes
            if (withinCount && withinBytes) {
                keptCount++
                keptBytes += size
            } else {
                if (file.delete()) deleted++
            }
        }
        return deleted
    }

    fun resolveExtension(
        isPdf: Boolean,
        displayName: String? = null,
        mimeType: String? = null
    ): String {
        if (isPdf) return ".pdf"
        val mime = mimeType?.lowercase(Locale.US).orEmpty()
        val name = displayName?.lowercase(Locale.US).orEmpty()
        return when {
            "png" in mime || name.endsWith(".png") -> ".png"
            "jpeg" in mime || "jpg" in mime || name.endsWith(".jpg") || name.endsWith(".jpeg") -> ".jpg"
            "webp" in mime || name.endsWith(".webp") -> ".webp"
            "gif" in mime || name.endsWith(".gif") -> ".gif"
            "bmp" in mime || name.endsWith(".bmp") -> ".bmp"
            else -> ".img"
        }
    }

    fun copyUriToCache(
        context: Context,
        uri: Uri,
        isPdf: Boolean,
        displayName: String? = null,
        mimeType: String? = null,
        protectedPaths: Set<String> = emptySet()
    ): File? {
        val resolver = context.contentResolver
        val suffix = resolveExtension(isPdf = isPdf, displayName = displayName, mimeType = mimeType)
        val outFile = runCatching {
            createStagedFile(context.cacheDir, prefix = "shared_media_", suffix = suffix)
        }.getOrNull() ?: return null

        val copied = runCatching {
            val input = resolver.openInputStream(uri)
                ?: resolver.openFileDescriptor(uri, "r")?.let { ParcelFileDescriptor.AutoCloseInputStream(it) }
                ?: return@runCatching false
            input.use { src ->
                FileOutputStream(outFile).use { dst ->
                    src.copyTo(dst)
                }
            }
            outFile.length() > 0L
        }.getOrDefault(false)

        if (!copied) {
            runCatching { outFile.delete() }
            return null
        }

        pruneCache(
            baseCacheDir = context.cacheDir,
            protectedPaths = protectedPaths + outFile.absolutePath
        )
        return outFile
    }
}
