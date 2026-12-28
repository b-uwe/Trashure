package io.github.buwe.trashure.photos

import android.net.Uri

/** What the user wants to get through: the photos in [folder], or with null ("Egal") every photo. */
data class Goal(
    val folder: String? = null,
) {
    fun matches(photo: Photo): Boolean = folder == null || photo.folder == folder

    /** The photos of the goal still to decide: none decided as Trash or Treasure, as [nextRound] counts. */
    fun open(
        photos: List<Photo>,
        decided: Map<Uri, Decided>,
    ): List<Photo> = photos.filter { matches(it) && decided.stillJudged(it) !in SETTLED }
}
