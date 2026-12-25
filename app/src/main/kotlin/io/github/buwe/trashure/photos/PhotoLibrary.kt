package io.github.buwe.trashure.photos

import android.content.ContentResolver
import android.content.ContentUris
import android.database.Cursor
import android.net.Uri
import android.provider.MediaStore.Images.Media

private val PROJECTION = arrayOf(Media._ID, Media.DATE_TAKEN, Media.DATE_ADDED)
private const val MILLIS_PER_SECOND = 1_000L

fun interface PhotoLibrary {
    /** Newest capture first. Blocking: call off the main thread. */
    fun photos(): List<Uri>
}

/**
 * Lists the images MediaStore lets the app see. MediaStore's defaults already leave out videos,
 * trashed and pending items. Only ids and the two dates are read, never paths or image data;
 * the dates live only until the list is sorted.
 */
class MediaStorePhotoLibrary(
    private val resolver: ContentResolver,
) : PhotoLibrary {
    override fun photos(): List<Uri> {
        // Sorted here, not via sortOrder: MediaStore's strict SQL grammar may reject
        // a function such as COALESCE, and only a device would tell.
        val cursor =
            resolver.query(Media.EXTERNAL_CONTENT_URI, PROJECTION, null, null, null)
                ?: return emptyList()
        return try {
            cursor
                .readPhotos()
                .sortedByDescending { it.sortKeyMillis }
                .map { ContentUris.withAppendedId(Media.EXTERNAL_CONTENT_URI, it.id) }
        } finally {
            cursor.close()
        }
    }

    private class Photo(
        val id: Long,
        val sortKeyMillis: Long,
    )

    private fun Cursor.readPhotos(): List<Photo> {
        val id = getColumnIndexOrThrow(Media._ID)
        val taken = getColumnIndexOrThrow(Media.DATE_TAKEN)
        val added = getColumnIndexOrThrow(Media.DATE_ADDED)
        val photos = ArrayList<Photo>(count)
        while (moveToNext()) {
            // DATE_TAKEN counts milliseconds and may be missing (null or 0);
            // DATE_ADDED counts seconds, so it is scaled to the same unit.
            val takenMillis = getLong(taken)
            val sortKey = if (takenMillis > 0) takenMillis else getLong(added) * MILLIS_PER_SECOND
            photos += Photo(getLong(id), sortKey)
        }
        return photos
    }
}
