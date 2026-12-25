package io.github.buwe.trashure.photos

import android.content.ContentProvider
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.ProviderInfo
import android.content.res.AssetFileDescriptor
import android.database.Cursor
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.provider.MediaStore.AUTHORITY
import android.provider.MediaStore.Images.Media
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowContentResolver
import java.io.File
import java.io.FileNotFoundException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Promises: a readable photo gets a preview; a photo that cannot be read yields no preview
 * instead of a crash, so its tile shows the broken state; a tile scrolled away stops its decoding.
 *
 * Native graphics, because the legacy shadows cannot decode a real image file.
 */
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@RunWith(AndroidJUnit4::class)
class ContentResolverThumbnailLoaderTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val photo = ContentUris.withAppendedId(Media.EXTERNAL_CONTENT_URI, 1)

    private fun loader(
        answer: Answer,
        io: CoroutineDispatcher = Dispatchers.Unconfined,
    ): ContentResolverThumbnailLoader {
        val provider = FakeThumbnails(answer, context.cacheDir)
        // The file path checks the provider's own authority, so it must be attached like a real one.
        provider.attachInfo(context, ProviderInfo().apply { authority = AUTHORITY })
        ShadowContentResolver.registerProviderInternal(AUTHORITY, provider)
        return ContentResolverThumbnailLoader(context.contentResolver, io)
    }

    private fun load(answer: Answer): Bitmap? = runBlocking { loader(answer).load(photo, SIZE_PX) }

    @Test
    fun readablePhotoGetsAPreview() {
        assertNotNull(load(Answer.Png))
    }

    @Test
    fun unreadablePhotoGetsNoPreview() {
        assertNull(load(Answer.Missing))
    }

    // Partial access: a photo deselected after listing is refused by the system.
    @Test
    fun refusedPhotoGetsNoPreview() {
        assertNull(load(Answer.Denied))
    }

    // Cancelled while the provider is still busy: the provider must be told to stop, and the
    // cancellation surfaces as no preview instead of a crash.
    @Test
    fun cancelledLoadStopsTheProviderWithoutCrash() {
        val answer = Answer.Blocking()
        // A real pool like Dispatchers.IO: the blocked decode must not hold up the cancel forwarding.
        // Daemon threads, and no interrupt on teardown: a red run must end, not hang the suite.
        val pool = Executors.newFixedThreadPool(POOL_THREADS) { Thread(it).apply { isDaemon = true } }
        val io = pool.asCoroutineDispatcher()
        val loader = loader(answer, io)
        val crashes = mutableListOf<Throwable>()
        try {
            val job =
                CoroutineScope(io + CoroutineExceptionHandler { _, error -> crashes += error })
                    .launch { loader.load(photo, SIZE_PX) }
            assertTrue(answer.started.await(TIMEOUT_S, TimeUnit.SECONDS))

            job.cancel()

            assertTrue(answer.stopped.await(TIMEOUT_S, TimeUnit.SECONDS))
            runBlocking { withTimeout(TIMEOUT_S * MS_PER_S) { job.join() } }
            assertEquals(emptyList<Throwable>(), crashes)
        } finally {
            pool.shutdown()
            pool.awaitTermination(TIMEOUT_S, TimeUnit.SECONDS)
        }
    }

    // Android 9 and older only have the legacy thumbnail API; an unreadable photo still yields none.
    @Config(sdk = [28])
    @Test
    fun legacyUnreadablePhotoGetsNoPreview() {
        assertNull(load(Answer.Missing))
    }

    @Config(sdk = [28])
    @Test
    fun legacyRefusedPhotoGetsNoPreview() {
        assertNull(load(Answer.Denied))
    }

    private companion object {
        const val SIZE_PX = 64
        const val TIMEOUT_S = 5L
        const val POOL_THREADS = 2
        const val MS_PER_S = 1000L
    }
}

private sealed interface Answer {
    data object Png : Answer

    data object Missing : Answer

    data object Denied : Answer

    /** Blocks like a slow provider until its cancellation signal fires. */
    class Blocking : Answer {
        val started = CountDownLatch(1)
        val stopped = CountDownLatch(1)
    }
}

private class FakeThumbnails(
    private val answer: Answer,
    private val dir: File,
) : ContentProvider() {
    override fun onCreate() = true

    override fun openTypedAssetFile(
        uri: Uri,
        mimeTypeFilter: String,
        opts: Bundle?,
        signal: CancellationSignal?,
    ): AssetFileDescriptor =
        when (answer) {
            Answer.Png -> {
                png()
            }

            Answer.Missing -> {
                throw FileNotFoundException(uri.toString())
            }

            Answer.Denied -> {
                throw SecurityException(uri.toString())
            }

            is Answer.Blocking -> {
                signal?.setOnCancelListener { answer.stopped.countDown() }
                answer.started.countDown()
                answer.stopped.await(BLOCK_S, TimeUnit.SECONDS)
                // Hands over the file anyway: the decoder's own last check must catch the cancel.
                png()
            }
        }

    private fun png(): AssetFileDescriptor {
        val file = File(dir, "photo.png")
        file.outputStream().use {
            Bitmap
                .createBitmap(PHOTO_PX, PHOTO_PX, Bitmap.Config.ARGB_8888)
                .compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        val fd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        return AssetFileDescriptor(fd, 0, AssetFileDescriptor.UNKNOWN_LENGTH)
    }

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor? = if (answer == Answer.Denied) throw SecurityException(uri.toString()) else null

    override fun getType(uri: Uri): String? = null

    override fun insert(
        uri: Uri,
        values: ContentValues?,
    ): Uri? = null

    override fun delete(
        uri: Uri,
        selection: String?,
        selectionArgs: Array<out String>?,
    ) = 0

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?,
    ) = 0

    private companion object {
        const val PHOTO_PX = 256
        const val BLOCK_S = 5L
    }
}
