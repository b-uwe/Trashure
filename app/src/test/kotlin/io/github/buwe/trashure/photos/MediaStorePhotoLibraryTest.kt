package io.github.buwe.trashure.photos

import android.content.ContentProvider
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.provider.MediaStore.AUTHORITY
import android.provider.MediaStore.Images.Media
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.shadows.ShadowContentResolver

/**
 * Promises: the library lists images only, newest capture first; a photo without a capture date
 * sorts by when it was added; an old photo imported today does not jump to the front.
 */
@RunWith(AndroidJUnit4::class)
class MediaStorePhotoLibraryTest {
    private fun photos(vararg rows: Row): List<Uri> = photosFrom(rows.toList())

    private fun photosFrom(rows: List<Row>?): List<Uri> {
        val images = FakeImages(rows)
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

    // MediaStore may answer null (e.g. while the media provider restarts): no photos, no crash.
    @Test
    fun noAnswerMeansNoPhotos() {
        assertEquals(emptyList<Uri>(), photosFrom(null))
    }
}

private class Row(
    val id: Long,
    val taken: Long?,
    val added: Long = 0L,
)

private class FakeImages(
    private val rows: List<Row>?,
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
        return rows?.let {
            MatrixCursor(arrayOf(Media._ID, Media.DATE_TAKEN, Media.DATE_ADDED)).apply {
                it.forEach { row -> addRow(arrayOf<Any?>(row.id, row.taken, row.added)) }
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
