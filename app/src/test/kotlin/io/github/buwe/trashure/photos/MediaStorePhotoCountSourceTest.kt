package io.github.buwe.trashure.photos

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.provider.MediaStore
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.shadows.ShadowContentResolver

/**
 * Promise: the shown count is the number of images MediaStore returns. Which images count
 * (no videos, no trashed or pending ones) is MediaStore's default; only a real device proves it.
 */
@RunWith(AndroidJUnit4::class)
class MediaStorePhotoCountSourceTest {
    @Test
    fun countsEveryReturnedImage() {
        ShadowContentResolver.registerProviderInternal(MediaStore.AUTHORITY, FakeImages(rows = 5))
        val resolver = ApplicationProvider.getApplicationContext<android.content.Context>().contentResolver

        assertEquals(5, MediaStorePhotoCountSource(resolver).count())
    }

    // MediaStore may answer null (e.g. while the media provider restarts): 0 instead of a crash.
    @Test
    fun noAnswerCountsZero() {
        ShadowContentResolver.registerProviderInternal(MediaStore.AUTHORITY, FakeImages(rows = null))
        val resolver = ApplicationProvider.getApplicationContext<android.content.Context>().contentResolver

        assertEquals(0, MediaStorePhotoCountSource(resolver).count())
    }
}

private class FakeImages(
    private val rows: Int?,
) : ContentProvider() {
    override fun onCreate() = true

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor? =
        rows?.let { count ->
            MatrixCursor(arrayOf(MediaStore.Images.Media._ID)).apply {
                repeat(count) { addRow(arrayOf<Any>(it.toLong())) }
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
