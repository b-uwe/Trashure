package io.github.buwe.trashure.photos

import android.net.Uri

/**
 * One photo as MediaStore listed it. [dateModified] (seconds) and [size] (bytes) are kept so a later
 * check can tell whether the photo was changed after it was sorted. [folder] is the folder on the phone it
 * lies in, as MediaStore names it, or null if it names none.
 */
data class Photo(
    val uri: Uri,
    val dateModified: Long,
    val size: Long,
    val folder: String? = null,
)

/** The photo as it was judged: the same uri, date and size mean unchanged, whatever folder it lies in now. */
internal val Photo.asJudged: Photo
    get() = copy(folder = null)
