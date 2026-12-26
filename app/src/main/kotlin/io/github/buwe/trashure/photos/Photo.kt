package io.github.buwe.trashure.photos

import android.net.Uri

/**
 * One photo as MediaStore listed it. [dateModified] (seconds) and [size] (bytes) are kept so a later
 * check can tell whether the photo was changed after it was sorted.
 */
data class Photo(
    val uri: Uri,
    val dateModified: Long,
    val size: Long,
)
