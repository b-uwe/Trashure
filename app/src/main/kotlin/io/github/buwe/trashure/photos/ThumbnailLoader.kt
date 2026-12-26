package io.github.buwe.trashure.photos

import android.content.ContentResolver
import android.content.ContentUris
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.os.Build
import android.os.CancellationSignal
import android.os.OperationCanceledException
import android.provider.MediaStore
import android.util.Size
import androidx.annotation.RequiresApi
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.io.InputStream

interface ThumbnailLoader {
    /** A preview about [sizePx] on its longer side, or null if the photo cannot be read. Cancels with the caller. */
    suspend fun load(
        uri: Uri,
        sizePx: Int,
    ): Bitmap?
}

/**
 * Asks the system for its thumbnails, which it already caches; the app keeps none, neither in
 * memory beyond the shown photo nor on disk.
 */
class ContentResolverThumbnailLoader(
    private val resolver: ContentResolver,
    private val ioDispatcher: CoroutineDispatcher,
) : ThumbnailLoader {
    override suspend fun load(
        uri: Uri,
        sizePx: Int,
    ): Bitmap? =
        withContext(ioDispatcher) {
            if (Build.VERSION.SDK_INT >=
                Build.VERSION_CODES.Q
            ) {
                loadCancellable(uri, sizePx)
            } else {
                loadLegacy(uri, sizePx)
            }
        }

    @RequiresApi(Build.VERSION_CODES.Q)
    private suspend fun loadCancellable(
        uri: Uri,
        sizePx: Int,
    ): Bitmap? =
        coroutineScope {
            val signal = CancellationSignal()
            // Forwards a cancelled coroutine (photo no longer shown) to the provider, which then stops decoding.
            val forwarder =
                launch {
                    try {
                        awaitCancellation()
                    } finally {
                        signal.cancel()
                    }
                }
            try {
                resolver.loadThumbnail(uri, Size(sizePx, sizePx), signal)
            } catch (_: IOException) {
                // Also covers a revoked photo: ImageDecoder wraps the provider's SecurityException in an IOException.
                null
            } catch (_: OperationCanceledException) {
                null
            } finally {
                forwarder.cancel()
            }
        }

    // Below Android 10 only the old thumbnail API exists. It cannot be cancelled, so a late result is dropped,
    // and it is at most 512 px wide, so a larger preview is decoded from the photo itself.
    private fun loadLegacy(
        uri: Uri,
        sizePx: Int,
    ): Bitmap? =
        try {
            if (sizePx <= LEGACY_THUMBNAIL_PX) legacyThumbnail(uri) else decodeScaled(uri, sizePx)
        } catch (_: SecurityException) {
            // Access was revoked while the photo was shown: it shows its empty state instead of crashing.
            null
        } catch (_: IOException) {
            // The photo was deleted meanwhile, or its file cannot be read.
            null
        }

    @Suppress("DEPRECATION")
    private fun legacyThumbnail(uri: Uri): Bitmap? =
        MediaStore.Images.Thumbnails.getThumbnail(
            resolver,
            ContentUris.parseId(uri),
            MediaStore.Images.Thumbnails.MINI_KIND,
            null,
        )

    private fun decodeScaled(
        uri: Uri,
        sizePx: Int,
    ): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        read(uri) { BitmapFactory.decodeStream(it, null, bounds) }
        // The smallest power of two that brings the longer side down to at most sizePx, so memory stays
        // bounded by the screen size, also with the rotated copy below, whatever the camera resolution.
        // The decoder treats 0 (photo not larger than sizePx, or no bounds) as 1.
        val shrink = (maxOf(bounds.outWidth, bounds.outHeight) + sizePx - 1) / sizePx
        val sampleSize = Integer.highestOneBit(shrink - 1) shl 1
        val scaled = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        val bitmap = read(uri) { BitmapFactory.decodeStream(it, null, scaled) } ?: return null
        // Cameras store portrait shots landscape plus an EXIF rotation, which BitmapFactory ignores.
        // An identity matrix returns the decoded bitmap itself, so upright photos are not copied.
        val rotation = Matrix().apply { postRotate(rotationOf(uri)) }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, rotation, true)
    }

    // The media scanner keeps the EXIF rotation in this column, in degrees; no row means upright.
    private fun rotationOf(uri: Uri): Float =
        resolver
            .query(uri, arrayOf(MediaStore.Images.ImageColumns.ORIENTATION), null, null, null)
            ?.use { if (it.moveToFirst()) it.getFloat(0) else 0f } ?: 0f

    private fun <T> read(
        uri: Uri,
        block: (InputStream) -> T,
    ): T? = resolver.openInputStream(uri)?.use(block)

    private companion object {
        // Longer side of MINI_KIND thumbnails.
        const val LEGACY_THUMBNAIL_PX = 512
    }
}
