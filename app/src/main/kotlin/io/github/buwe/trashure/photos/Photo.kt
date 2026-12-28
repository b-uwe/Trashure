package io.github.buwe.trashure.photos

import android.net.Uri

/**
 * One photo as MediaStore listed it. [dateModified] (seconds) and [size] (bytes) are kept so a later
 * check can tell whether the photo was changed after it was sorted. [folder] is the folder on the phone it
 * lies in, as MediaStore names it, or null if it names none. [year] is the year it was taken on this phone's
 * clock, or of its last change if it carries no capture date; null if neither is known.
 */
data class Photo(
    val uri: Uri,
    val dateModified: Long,
    val size: Long,
    val folder: String? = null,
    val year: Int? = null,
)

/** The photo as it was judged: the same uri, date and size mean unchanged, whatever folder or year it shows now. */
internal val Photo.asJudged: Photo
    get() = copy(folder = null, year = null)
