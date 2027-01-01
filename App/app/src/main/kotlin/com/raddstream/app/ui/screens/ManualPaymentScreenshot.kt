package com.raddstream.app.ui.screens

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** A picked payment screenshot, already compressed and base64-ready. */
data class PickedScreenshot(
    val displayName: String,
    val base64: String,
    val jpegBytes: Int,
)

/** Hard cap for the screenshot we upload: 2 MB of JPEG, before base64. */
const val MANUAL_SCREENSHOT_MAX_BYTES = 2 * 1024 * 1024

/**
 * Read [uri], fix its EXIF rotation, shrink it and re-encode as JPEG
 * until it fits [MANUAL_SCREENSHOT_MAX_BYTES]. Returns the pick, or
 * null plus a plain reason when it cannot be read as a picture or
 * cannot be made small enough — the caller shows that sentence and
 * files nothing, rather than sending a broken or huge image.
 */
suspend fun compressManualScreenshot(
    resolver: ContentResolver,
    uri: Uri,
): Pair<PickedScreenshot?, String?> = withContext(Dispatchers.IO) {
    val name = runCatching {
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
    }.getOrNull()?.takeIf { it.isNotBlank() } ?: "Payment screenshot"

    // Bounds first, so a huge photo is sampled down instead of
    // decoded at full size into memory.
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    val opened = runCatching {
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    }.getOrNull()
    if (opened == null && bounds.outWidth <= 0) {
        return@withContext null to "That picture could not be opened. Pick the payment screenshot again."
    }
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
        return@withContext null to "That file is not a picture. Pick the payment screenshot (a photo or image)."
    }
    var sample = 1
    while (bounds.outWidth / (sample * 2) >= 1600 || bounds.outHeight / (sample * 2) >= 1600) {
        sample *= 2
    }
    val decoded = runCatching {
        resolver.openInputStream(uri)?.use { input ->
            BitmapFactory.decodeStream(
                input, null,
                BitmapFactory.Options().apply { inSampleSize = sample },
            )
        }
    }.getOrNull()
    if (decoded == null) {
        return@withContext null to "That picture could not be opened. Pick the payment screenshot again."
    }

    val rotated = rotateByExif(resolver, uri, decoded)
    val jpeg = encodeJpegWithinCap(rotated)
    if (rotated !== decoded) decoded.recycle()
    if (jpeg == null) {
        rotated.recycle()
        return@withContext null to "That screenshot is too big even after shrinking. Crop it to the payment part and pick it again."
    }
    rotated.recycle()
    PickedScreenshot(
        displayName = name,
        base64 = Base64.encodeToString(jpeg, Base64.NO_WRAP),
        jpegBytes = jpeg.size,
    ) to null
}

private fun rotateByExif(resolver: ContentResolver, uri: Uri, bitmap: Bitmap): Bitmap {
    val degrees = runCatching {
        resolver.openInputStream(uri)?.use { input ->
            when (ExifInterface(input).getAttributeInt(
                ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL,
            )) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
        } ?: 0f
    }.getOrDefault(0f)
    if (degrees == 0f) return bitmap
    return runCatching {
        Bitmap.createBitmap(
            bitmap, 0, 0, bitmap.width, bitmap.height,
            Matrix().apply { postRotate(degrees) }, true,
        )
    }.getOrDefault(bitmap)
}

/**
 * JPEG at most [MANUAL_SCREENSHOT_MAX_BYTES]: start at 1600px on the
 * long side, drop quality first (85 → 40), then shrink the picture
 * and try again. Null only when even a small, low-quality encode is
 * over the cap, which a real screenshot never is.
 */
private fun encodeJpegWithinCap(source: Bitmap): ByteArray? {
    var current = scaleToMaxSide(source, 1600)
    var owned = current !== source
    while (true) {
        for (quality in intArrayOf(85, 75, 65, 55, 45, 40)) {
            val out = ByteArrayOutputStream()
            if (current.compress(Bitmap.CompressFormat.JPEG, quality, out)) {
                val bytes = out.toByteArray()
                if (bytes.size <= MANUAL_SCREENSHOT_MAX_BYTES) {
                    if (owned) current.recycle()
                    return bytes
                }
            }
        }
        val nextSide = (maxOf(current.width, current.height) * 4) / 5
        if (nextSide < 480) {
            if (owned) current.recycle()
            return null
        }
        val smaller = scaleToMaxSide(current, nextSide)
        if (owned) current.recycle()
        current = smaller
        owned = true
    }
}

private fun scaleToMaxSide(bitmap: Bitmap, maxSide: Int): Bitmap {
    val longest = maxOf(bitmap.width, bitmap.height)
    if (longest <= maxSide) return bitmap
    val ratio = maxSide.toFloat() / longest.toFloat()
    return Bitmap.createScaledBitmap(
        bitmap,
        (bitmap.width * ratio).toInt().coerceAtLeast(1),
        (bitmap.height * ratio).toInt().coerceAtLeast(1),
        true,
    )
}
