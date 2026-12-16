package com.creuzerm.thermalbanner.render

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import kotlin.math.max

/**
 * Safely decodes content:// and file:// image URIs without failing on BitmapFactory's
 * null return during inJustDecodeBounds passes, with FileDescriptor and ImageDecoder fallbacks.
 */
internal object ImageUriDecoder {

    data class DecodedRaw(
        val bitmap: Bitmap,
        val orientation: Int
    )

    fun decodeRawAndOrientation(
        resolver: ContentResolver,
        uri: Uri,
        maxSourceDimension: Int = 4096
    ): DecodedRaw {
        decodeViaInputStream(resolver, uri, maxSourceDimension)?.let { return it }
        decodeViaFileDescriptor(resolver, uri, maxSourceDimension)?.let { return it }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            decodeViaImageDecoder(resolver, uri, maxSourceDimension)?.let { return it }
        }
        throw IllegalArgumentException("Unable to open image URI: $uri")
    }

    fun decodeOriented(
        resolver: ContentResolver,
        uri: Uri,
        maxSourceDimension: Int = 4096
    ): Bitmap {
        val decoded = decodeRawAndOrientation(resolver, uri, maxSourceDimension)
        return applyOrientation(decoded.bitmap, decoded.orientation)
    }

    fun applyOrientation(raw: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
        }
        if (matrix.isIdentity) return raw
        return Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true).also {
            if (it !== raw) raw.recycle()
        }
    }

    private fun decodeViaInputStream(
        resolver: ContentResolver,
        uri: Uri,
        maxSourceDimension: Int
    ): DecodedRaw? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        val streamOpened = runCatching {
            resolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, bounds)
                true
            } ?: false
        }.getOrDefault(false)
        if (!streamOpened || bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        val orientation = runCatching {
            resolver.openInputStream(uri)?.use { stream ->
                ExifInterface(stream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            }
        }.getOrNull() ?: ExifInterface.ORIENTATION_NORMAL

        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = computeSampleSize(bounds.outWidth, bounds.outHeight, maxSourceDimension)
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val raw = runCatching {
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, decodeOpts) }
        }.getOrNull() ?: return null
        return DecodedRaw(raw, orientation)
    }

    private fun decodeViaFileDescriptor(
        resolver: ContentResolver,
        uri: Uri,
        maxSourceDimension: Int
    ): DecodedRaw? {
        return runCatching {
            resolver.openFileDescriptor(uri, "r")?.use { pfd ->
                val fd = pfd.fileDescriptor
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFileDescriptor(fd, null, bounds)
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@use null

                val orientation = runCatching {
                    ExifInterface(fd).getAttributeInt(
                        ExifInterface.TAG_ORIENTATION,
                        ExifInterface.ORIENTATION_NORMAL
                    )
                }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

                val decodeOpts = BitmapFactory.Options().apply {
                    inSampleSize = computeSampleSize(bounds.outWidth, bounds.outHeight, maxSourceDimension)
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
                val raw = BitmapFactory.decodeFileDescriptor(fd, null, decodeOpts) ?: return@use null
                DecodedRaw(raw, orientation)
            }
        }.getOrNull()
    }

    private fun decodeViaImageDecoder(
        resolver: ContentResolver,
        uri: Uri,
        maxSourceDimension: Int
    ): DecodedRaw? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return null
        return runCatching {
            val source = ImageDecoder.createSource(resolver, uri)
            val decoded = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val w = info.size.width
                val h = info.size.height
                val maxDim = max(w, h)
                if (maxDim > maxSourceDimension && maxDim > 0) {
                    val ratio = maxSourceDimension.toFloat() / maxDim.toFloat()
                    decoder.setTargetSize(
                        (w * ratio).toInt().coerceAtLeast(1),
                        (h * ratio).toInt().coerceAtLeast(1)
                    )
                }
            }
            // ImageDecoder already applies EXIF orientation automatically.
            DecodedRaw(decoded, ExifInterface.ORIENTATION_NORMAL)
        }.getOrNull()
    }
}
