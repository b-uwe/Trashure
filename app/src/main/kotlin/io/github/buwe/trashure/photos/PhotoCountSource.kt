package io.github.buwe.trashure.photos

import android.content.ContentResolver
import android.provider.MediaStore

fun interface PhotoCountSource {
    /** Blocking: call off the main thread. */
    fun count(): Int
}

/**
 * Counts the images MediaStore lets the app see. MediaStore's defaults already leave out
 * videos, trashed and pending items; only the row ids are read, never paths or image data.
 */
class MediaStorePhotoCountSource(
    private val resolver: ContentResolver,
) : PhotoCountSource {
    override fun count(): Int {
        val cursor =
            resolver.query(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                arrayOf(MediaStore.Images.Media._ID),
                null,
                null,
                null,
            )
                ?: return 0
        // Plain try/finally instead of use(): same guarantee (cursor always closed), no unreachable branch.
        return try {
            cursor.count
        } finally {
            cursor.close()
        }
    }
}
