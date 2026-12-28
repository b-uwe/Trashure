package io.github.buwe.trashure.photos

import android.net.Uri

/**
 * What the user wants to get through: the photos in any of [folders], in the order chosen, or with none ("Alle")
 * every photo.
 */
data class Goal(
    val folders: Set<String> = emptySet(),
) {
    fun matches(photo: Photo): Boolean = folders.isEmpty() || photo.folder in folders

    /** The photos of the goal still to decide: none decided as Trash or Treasure, as [nextRound] counts. */
    fun open(
        photos: List<Photo>,
        decided: Map<Uri, Decided>,
    ): List<Photo> = photos.filter { matches(it) && decided.stillJudged(it) !in SETTLED }
}

/** Every folder of [photos], the one with the most photos still to decide first; equal ones in library order. */
fun foldersByOpen(
    photos: List<Photo>,
    decided: Map<Uri, Decided>,
): List<String> {
    val open = Goal().open(photos, decided).groupingBy { it.folder }.eachCount()
    return photos.mapNotNull { it.folder }.distinct().sortedByDescending { open[it] ?: 0 }
}
