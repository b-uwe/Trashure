package io.github.buwe.trashure.photos

import android.content.ContentResolver
import android.graphics.Bitmap
import android.net.Uri
import android.os.CancellationSignal
import android.os.OperationCanceledException
import android.util.Size
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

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
    ): Bitmap? = withContext(ioDispatcher) { loadCancellable(uri, sizePx) }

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
}
