package io.github.buwe.trashure.photos

import android.net.Uri

/**
 * What the user wants to get through: the photos in any of [folders], in the order chosen, or with none ("Alle")
 * every photo; of those only the ones taken in any of [years], or with none ("Egal") of every year.
 */
data class Goal(
    val folders: Set<String> = emptySet(),
    val years: Set<Int> = emptySet(),
) {
    fun matches(photo: Photo): Boolean =
        (folders.isEmpty() || photo.folder in folders) && (years.isEmpty() || photo.year in years)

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

/** Every year with photos still to decide, whatever their folder, newest first. */
fun yearsByOpen(
    photos: List<Photo>,
    decided: Map<Uri, Decided>,
): List<Int> =
    Goal()
        .open(photos, decided)
        .mapNotNull { it.year }
        .distinct()
        .sortedDescending()

/** [years] upward as runs without gaps: 2019, 2021, 2022 and 2023 are 2019..2019 and 2021..2023. */
fun yearRuns(years: Set<Int>): List<IntRange> {
    val runs = mutableListOf<IntRange>()
    years.sorted().forEach { year ->
        val last = runs.lastOrNull()
        if (last != null && last.last + 1 == year) runs[runs.lastIndex] = last.first..year else runs += year..year
    }
    return runs
}
