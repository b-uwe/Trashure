package io.github.buwe.trashure.photos

import android.content.ContentProvider
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.ProviderInfo
import android.content.res.AssetFileDescriptor
import android.database.Cursor
import android.database.MatrixCursor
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
 * instead of a crash, so the round shows its empty frame; a photo no longer shown stops its decoding.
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

    private fun load(
        answer: Answer,
        sizePx: Int = SIZE_PX,
    ): Bitmap? = runBlocking { loader(answer).load(photo, sizePx) }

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

    // Android 9 and older, photo-sized preview: the legacy thumbnail is too small, so the photo itself is decoded.
    // An upright landscape photo stays landscape, whether the media store has no row or no rotation for it.
    @Config(sdk = [28])
    @Test
    fun legacyLargePreviewIsDecodedFromThePhoto() {
        listOf(Answer.Landscape, Answer.LandscapeWithoutRow).forEach {
            val preview = checkNotNull(load(it, LARGE_PX)) { "$it" }

            assertTrue("$it ${preview.width}x${preview.height}", preview.width > preview.height)
        }
    }

    // A portrait photo is often stored landscape plus an EXIF rotation; it must not show up sideways.
    @Config(sdk = [28])
    @Test
    fun legacyLargePreviewOfARotatedPhotoStandsUpright() {
        val preview = checkNotNull(load(Answer.RotatedJpeg, LARGE_PX))

        assertTrue("${preview.width}x${preview.height}", preview.height > preview.width)
    }

    // A photo larger than the wanted size (here 1.6 times, like 12 MP on a phone screen) must not be decoded
    // in full: old devices run out of memory. At most the wanted size, but still sharp enough to judge it.
    @Config(sdk = [28])
    @Test
    fun legacyLargePreviewOfABigPhotoIsScaledDown() {
        val preview = checkNotNull(load(Answer.BigPhoto, LARGE_PX))

        assertTrue("${preview.width}", preview.width <= LARGE_PX)
        assertTrue("${preview.width}", preview.width >= LARGE_PX / 2)
    }

    @Config(sdk = [28])
    @Test
    fun legacyLargeUnreadablePhotoGetsNoPreview() {
        listOf(Answer.Missing, Answer.Denied, Answer.Garbage, Answer.NoFile).forEach {
            assertNull("$it", load(it, LARGE_PX))
        }
    }

    private companion object {
        const val SIZE_PX = 64
        const val LARGE_PX = 1024
        const val TIMEOUT_S = 5L
        const val POOL_THREADS = 2
        const val MS_PER_S = 1000L
    }
}

private sealed interface Answer {
    data object Png : Answer

    data object Missing : Answer

    data object Denied : Answer

    /** Far wider than a large preview, like a 12 MP photo compared to a phone screen. */
    data object BigPhoto : Answer

    /** A landscape photo the media store knows nothing about (its query yields no cursor). */
    data object Landscape : Answer

    /** A landscape photo whose media store query yields no row. */
    data object LandscapeWithoutRow : Answer

    /** Stored landscape, rotated by 90° per the media store, as cameras do for portrait shots. */
    data object RotatedJpeg : Answer

    /** Not an image at all. */
    data object Garbage : Answer

    /** The provider has no file to hand out (allowed by its contract: null instead of an exception). */
    data object NoFile : Answer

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
    ): AssetFileDescriptor? {
        if (answer is Answer.Blocking) {
            signal?.setOnCancelListener { answer.stopped.countDown() }
            answer.started.countDown()
            answer.stopped.await(BLOCK_S, TimeUnit.SECONDS)
            // Hands over the file anyway: the decoder's own last check must catch the cancel.
        }
        return openFile(uri, "r")?.let { AssetFileDescriptor(it, 0, AssetFileDescriptor.UNKNOWN_LENGTH) }
    }

    // Both ways in (thumbnail and openInputStream) hand out the same file for the same answer.
    override fun openFile(
        uri: Uri,
        mode: String,
    ): ParcelFileDescriptor? =
        when (answer) {
            Answer.Missing -> throw FileNotFoundException(uri.toString())
            Answer.Denied -> throw SecurityException(uri.toString())
            Answer.Landscape, Answer.LandscapeWithoutRow, Answer.RotatedJpeg -> open(image(WIDE_PX, JPEG))
            Answer.BigPhoto -> open(image(BIG_PHOTO_PX, JPEG))
            Answer.Garbage -> open(File(dir, "garbage.jpg").apply { writeText("no image") })
            Answer.NoFile -> null
            Answer.Png, is Answer.Blocking -> open(image(PHOTO_PX, PNG))
        }

    private fun open(file: File) = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)

    private fun image(
        widthPx: Int,
        format: Bitmap.CompressFormat,
    ): File {
        val file = File(dir, "photo.${format.name.lowercase()}")
        file.outputStream().use {
            Bitmap.createBitmap(widthPx, PHOTO_PX, Bitmap.Config.ARGB_8888).compress(format, QUALITY, it)
        }
        return file
    }

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor? =
        when (answer) {
            Answer.Denied -> throw SecurityException(uri.toString())
            Answer.RotatedJpeg -> orientation(QUARTER_TURN)
            Answer.LandscapeWithoutRow -> orientation()
            else -> null
        }

    private fun orientation(vararg degrees: Int) =
        MatrixCursor(arrayOf(Media.ORIENTATION)).apply { degrees.forEach { addRow(arrayOf(it)) } }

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
        const val WIDE_PX = 512
        const val BIG_PHOTO_PX = 1600
        const val QUALITY = 100
        val JPEG = Bitmap.CompressFormat.JPEG
        val PNG = Bitmap.CompressFormat.PNG
        const val QUARTER_TURN = 90
        const val BLOCK_S = 5L
    }
}
