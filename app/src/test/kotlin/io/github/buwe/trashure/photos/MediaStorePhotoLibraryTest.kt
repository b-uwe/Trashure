package io.github.buwe.trashure.photos

import android.content.ContentProvider
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.CursorWindowAllocationException
import android.database.MatrixCursor
import android.database.StaleDataException
import android.database.sqlite.SQLiteException
import android.net.Uri
import android.provider.MediaStore.AUTHORITY
import android.provider.MediaStore.Images.Media
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.shadows.ShadowContentResolver

/**
 * Promises: the library lists images only, newest capture first; a photo without a capture date
 * sorts by when it was added; an old photo imported today does not jump to the front.
 * A library MediaStore cannot read is a failure (1c), never an empty gallery and never a crash;
 * a revoked access stays recognizable as such.
 */
@RunWith(AndroidJUnit4::class)
class MediaStorePhotoLibraryTest {
    private fun photos(vararg rows: Row): List<Uri> = photosFrom(rows.toList()).map { it.uri }

    private fun photosFrom(
        rows: List<Row>?,
        failure: RuntimeException? = null,
        columns: Array<String> = COLUMNS,
        readFailure: RuntimeException? = null,
    ): List<Photo> {
        val images = FakeImages(rows, failure, columns, readFailure)
        ShadowContentResolver.registerProviderInternal(AUTHORITY, images)
        val resolver = ApplicationProvider.getApplicationContext<Context>().contentResolver
        return MediaStorePhotoLibrary(resolver).photos().also {
            assertEquals(Media.EXTERNAL_CONTENT_URI, images.asked)
        }
    }

    private fun uris(vararg ids: Long) = ids.map { ContentUris.withAppendedId(Media.EXTERNAL_CONTENT_URI, it) }

    @Test
    fun newestCaptureComesFirst() {
        val result = photos(Row(1, taken = 1_000_000L), Row(2, taken = 3_000_000L), Row(3, taken = 2_000_000L))

        assertEquals(uris(2, 3, 1), result)
    }

    // Added today, taken years ago: sorted by capture date, so it stays behind newer shots.
    @Test
    fun oldPhotoImportedLaterStaysBehind() {
        val result = photos(Row(1, taken = 1_000_000L, added = 9_000L), Row(2, taken = 2_000_000L, added = 1_000L))

        assertEquals(uris(2, 1), result)
    }

    // Missing (null) or unset (0) capture date: the added date (seconds) decides, on the same scale.
    @Test
    fun photoWithoutCaptureDateSortsByAddedDate() {
        val result =
            photos(
                Row(1, taken = 1_000_000L),
                Row(2, taken = null, added = 2_000L),
                Row(3, taken = 3_000_000L),
                Row(4, taken = 0L, added = 1_500L),
            )

        assertEquals(uris(3, 2, 4, 1), result)
    }

    // Modification date and size are what later proves a photo unchanged before it is trashed (promise H).
    @Test
    fun eachPhotoCarriesItsModificationDateAndSize() {
        val result = photosFrom(listOf(Row(7, taken = 1L, modified = 1_700_000_123L, size = 4_567_890L))).single()

        assertEquals(uris(7).single(), result.uri)
        assertEquals(1_700_000_123L, result.dateModified)
        assertEquals(4_567_890L, result.size)
    }

    // PR 9, promise 2: a goal by Was needs each photo's folder; a photo in no folder has none.
    @Test
    fun eachPhotoCarriesItsFolder() {
        val result = photosFrom(listOf(Row(1, taken = 2L, folder = "Camera"), Row(2, taken = 1L)))

        assertEquals(listOf("Camera", null), result.map { it.folder })
    }

    // MediaStore may answer null (e.g. while the media provider restarts): that is no empty gallery.
    @Test
    fun noAnswerIsAFailureNotAnEmptyLibrary() {
        assertThrows(PhotoLibraryUnavailableException::class.java) { photosFrom(null) }
    }

    // A broken media database or provider must lead to the failure screen, not crash the app.
    @Test
    fun failingQueryIsAFailure() {
        listOf(SQLiteException("broken"), IllegalArgumentException("bad uri"), IllegalStateException("closed"))
            .forEach { failure ->
                assertThrows(PhotoLibraryUnavailableException::class.java) { photosFrom(emptyList(), failure) }
            }
    }

    // An answer without a needed column (e.g. a vendor provider) throws from getColumnIndexOrThrow.
    @Test
    fun incompleteAnswerIsAFailure() {
        assertThrows(PhotoLibraryUnavailableException::class.java) {
            photosFrom(listOf(Row(1, taken = 1L)), columns = arrayOf(Media._ID, Media.DATE_ADDED))
        }
    }

    // The cursor may break while it is read (e.g. the provider died, a too large window): no crash.
    @Test
    fun failureWhileReadingIsAFailure() {
        listOf(StaleDataException("stale"), CursorWindowAllocationException("window")).forEach { failure ->
            val thrown =
                assertThrows(PhotoLibraryUnavailableException::class.java) {
                    photosFrom(listOf(Row(1, taken = 1L)), readFailure = failure)
                }
            // Proves the failure came from reading the row, not from an earlier step.
            assertSame(failure, thrown.cause)
        }
    }

    // A revoke must keep leading to the access screens, not to "loading failed".
    @Test
    fun revokedAccessStaysASecurityException() {
        assertThrows(SecurityException::class.java) { photosFrom(emptyList(), SecurityException("revoked")) }
    }

    private companion object {
        val COLUMNS =
            arrayOf(
                Media._ID,
                Media.DATE_TAKEN,
                Media.DATE_ADDED,
                Media.DATE_MODIFIED,
                Media.SIZE,
                Media.BUCKET_DISPLAY_NAME,
            )
    }
}

private class Row(
    val id: Long,
    val taken: Long?,
    val added: Long = 0L,
    val modified: Long = 0L,
    val size: Long = 0L,
    val folder: String? = null,
)

private class FakeImages(
    private val rows: List<Row>?,
    private val failure: RuntimeException?,
    private val columns: Array<String>,
    private val readFailure: RuntimeException?,
) : ContentProvider() {
    var asked: Uri? = null

    override fun onCreate() = true

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor? {
        asked = uri
        failure?.let { throw it }
        return rows?.let {
            BreakingCursor(columns, readFailure).apply {
                it.forEach { row ->
                    val values =
                        mapOf(
                            Media._ID to row.id,
                            Media.DATE_TAKEN to row.taken,
                            Media.DATE_ADDED to row.added,
                            Media.DATE_MODIFIED to row.modified,
                            Media.SIZE to row.size,
                            Media.BUCKET_DISPLAY_NAME to row.folder,
                        )
                    addRow(columns.map { column -> values[column] })
                }
            }
        }
    }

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
}

/** Fails on reading a row, the way a cursor fails when its provider dies meanwhile. */
private class BreakingCursor(
    columns: Array<String>,
    private val readFailure: RuntimeException?,
) : MatrixCursor(columns) {
    override fun onMove(
        oldPosition: Int,
        newPosition: Int,
    ): Boolean {
        readFailure?.let { throw it }
        return super.onMove(oldPosition, newPosition)
    }
}
