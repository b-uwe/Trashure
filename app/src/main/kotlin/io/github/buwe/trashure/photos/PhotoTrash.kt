package io.github.buwe.trashure.photos

import android.content.ContentResolver
import android.content.IntentSender
import android.net.Uri
import android.provider.MediaStore

/**
 * Asks Android to move photos to its bin. The app never deletes on its own: Android shows its own dialog
 * and moves the photos only after "Zulassen"; they stay restorable there for 30 days.
 */
fun interface PhotoTrash {
    /** Android's dialog for moving exactly [uris] to the bin; nothing happens until it is launched and allowed. */
    fun request(uris: List<Uri>): IntentSender
}

/** Builds the dialog via MediaStore's bin request; it neither deletes nor changes a photo itself. */
class MediaStorePhotoTrash(
    private val resolver: ContentResolver,
) : PhotoTrash {
    override fun request(uris: List<Uri>): IntentSender =
        MediaStore.createTrashRequest(resolver, uris, true).intentSender
}
