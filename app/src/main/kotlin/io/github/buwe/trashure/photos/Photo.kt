package io.github.buwe.trashure.photos

import android.net.Uri
import io.github.buwe.trashure.places.Place

/**
 * One photo as MediaStore listed it. [dateModified] (seconds) and [size] (bytes) are kept so a later
 * check can tell whether the photo was changed after it was sorted. [folder] is the folder on the phone it
 * lies in, as MediaStore names it, or null if it names none. [year] is the year it was taken on this phone's
 * clock, or of its last change if it carries no capture date; null if neither is known. [place] is where it was
 * taken, null while its location has not been read yet.
 */
data class Photo(
    val uri: Uri,
    val dateModified: Long,
    val size: Long,
    val folder: String? = null,
    val year: Int? = null,
    val place: Place? = null,
)

/**
 * The photo as it was judged: the same uri, date and size mean unchanged, whatever folder, year or place it shows
 * now.
 */
internal val Photo.asJudged: Photo
    get() = copy(folder = null, year = null, place = null)
