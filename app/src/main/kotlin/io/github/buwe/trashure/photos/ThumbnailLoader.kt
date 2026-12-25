package io.github.buwe.trashure.photos

import android.content.ContentResolver
import android.content.ContentUris
import android.graphics.Bitmap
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

interface ThumbnailLoader {
    /** A small preview of the photo, or null if it cannot be read. Cancels with the caller. */
    suspend fun load(
        uri: Uri,
        sizePx: Int,
    ): Bitmap?
}

/**
 * Asks the system for its thumbnails, which it already caches; the app keeps none, neither in
 * memory beyond the visible tiles nor on disk.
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
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) loadCancellable(uri, sizePx) else loadLegacy(uri)
        }

    @RequiresApi(Build.VERSION_CODES.Q)
    private suspend fun loadCancellable(
        uri: Uri,
        sizePx: Int,
    ): Bitmap? =
        coroutineScope {
            val signal = CancellationSignal()
            // Forwards a cancelled coroutine (tile scrolled away) to the provider, which then stops decoding.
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

    // Below Android 10 only the old thumbnail API exists; it cannot be cancelled, so a late result is dropped.
    @Suppress("DEPRECATION")
    private fun loadLegacy(uri: Uri): Bitmap? =
        try {
            MediaStore.Images.Thumbnails.getThumbnail(
                resolver,
                ContentUris.parseId(uri),
                MediaStore.Images.Thumbnails.MINI_KIND,
                null,
            )
        } catch (_: SecurityException) {
            // Access was revoked while the grid was shown: the tile shows its broken state instead of crashing.
            null
        }
}
