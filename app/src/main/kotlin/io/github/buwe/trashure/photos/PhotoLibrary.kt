package io.github.buwe.trashure.photos

import android.content.ContentResolver
import android.content.ContentUris
import android.database.Cursor
import android.database.CursorWindowAllocationException
import android.database.SQLException
import android.database.StaleDataException
import android.provider.MediaStore.Images.Media
import java.util.Calendar

private val PROJECTION =
    arrayOf(Media._ID, Media.DATE_TAKEN, Media.DATE_ADDED, Media.DATE_MODIFIED, Media.SIZE, Media.BUCKET_DISPLAY_NAME)
private const val MILLIS_PER_SECOND = 1_000L

fun interface PhotoLibrary {
    /**
     * Newest capture first. Blocking: call off the main thread. Throws [SecurityException] without
     * access and [PhotoLibraryUnavailableException] if the photos could not be read.
     */
    fun photos(): List<Photo>
}

/** Access is granted, but the photos could not be read; trying again may help. */
class PhotoLibraryUnavailableException(
    cause: Throwable? = null,
) : Exception(cause)

/**
 * Lists the images MediaStore lets the app see. MediaStore's defaults already leave out videos,
 * trashed and pending items. Only ids, dates, sizes and folder names are read, never paths or image data;
 * of the capture dates only the year is kept.
 */
class MediaStorePhotoLibrary(
    private val resolver: ContentResolver,
) : PhotoLibrary {
    override fun photos(): List<Photo> =
        try {
            query()
        } catch (e: SQLException) {
            throw PhotoLibraryUnavailableException(e)
        } catch (e: IllegalArgumentException) {
            // Thrown for a column MediaStore does not know.
            throw PhotoLibraryUnavailableException(e)
        } catch (e: IllegalStateException) {
            throw PhotoLibraryUnavailableException(e)
        } catch (e: StaleDataException) {
            // The cursor became invalid while it was read.
            throw PhotoLibraryUnavailableException(e)
        } catch (e: CursorWindowAllocationException) {
            // Too little memory for the cursor window, e.g. with a large gallery.
            throw PhotoLibraryUnavailableException(e)
        }

    private fun query(): List<Photo> {
        // Sorted here, not via sortOrder: MediaStore's strict SQL grammar may reject
        // a function such as COALESCE, and only a device would tell.
        // No cursor means the provider failed, not that there are no photos.
        val cursor =
            resolver.query(Media.EXTERNAL_CONTENT_URI, PROJECTION, null, null, null)
                ?: throw PhotoLibraryUnavailableException()
        return cursor.use {
            it
                .readRows()
                .sortedByDescending { row -> row.sortKeyMillis }
                .map { row ->
                    Photo(
                        uri = ContentUris.withAppendedId(Media.EXTERNAL_CONTENT_URI, row.id),
                        dateModified = row.dateModified,
                        size = row.size,
                        folder = row.folder,
                        year = row.year,
                    )
                }
        }
    }

    private class Row(
        val id: Long,
        val sortKeyMillis: Long,
        val dateModified: Long,
        val size: Long,
        val folder: String?,
        val year: Int?,
    )

    private fun Cursor.readRows(): List<Row> {
        val id = getColumnIndexOrThrow(Media._ID)
        val taken = getColumnIndexOrThrow(Media.DATE_TAKEN)
        val added = getColumnIndexOrThrow(Media.DATE_ADDED)
        val modified = getColumnIndexOrThrow(Media.DATE_MODIFIED)
        val size = getColumnIndexOrThrow(Media.SIZE)
        val folder = getColumnIndexOrThrow(Media.BUCKET_DISPLAY_NAME)
        val rows = ArrayList<Row>(count)
        while (moveToNext()) {
            // DATE_TAKEN counts milliseconds and may be missing (null or 0);
            // DATE_ADDED counts seconds, so it is scaled to the same unit.
            // The year falls back to the last change, not to DATE_ADDED: after moving phones every photo
            // was added in the same year.
            val takenMillis = getLong(taken)
            val modifiedSeconds = getLong(modified)
            val sortKey = if (takenMillis > 0) takenMillis else getLong(added) * MILLIS_PER_SECOND
            val yearMillis = if (takenMillis > 0) takenMillis else modifiedSeconds * MILLIS_PER_SECOND
            val year = yearMillis.takeIf { it > 0 }?.let(::yearOf)
            rows += Row(getLong(id), sortKey, modifiedSeconds, getLong(size), getString(folder), year)
        }
        return rows
    }
}

/** The year [millis] falls in on this phone's clock. */
private fun yearOf(millis: Long): Int = Calendar.getInstance().apply { timeInMillis = millis }.get(Calendar.YEAR)
