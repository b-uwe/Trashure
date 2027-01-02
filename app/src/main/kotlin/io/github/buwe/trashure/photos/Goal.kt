package io.github.buwe.trashure.photos

import android.net.Uri
import io.github.buwe.trashure.places.Place
import io.github.buwe.trashure.places.PlaceKey

/**
 * What the user wants to get through: the photos in any of [folders], in the order chosen, or with none ("Alle")
 * every photo; of those only the ones taken in any of [years], or with none ("Egal") of every year, and only the
 * ones of at least the [size] chosen, and only the ones taken at any of [places] but in none of the places [without]
 * takes out of that one, or with none anywhere: a photo whose place is not read yet, or that has none, fits no
 * place. Places taken out of a place that is not among [places] take nothing out.
 */
data class Goal(
    val folders: Set<String> = emptySet(),
    val years: Set<Int> = emptySet(),
    val size: GoalSize = GoalSize.ANY,
    val places: Set<PlaceKey> = emptySet(),
    val without: Map<PlaceKey, Set<PlaceKey>> = emptyMap(),
) {
    fun matches(photo: Photo): Boolean =
        (folders.isEmpty() || photo.folder in folders) &&
            (years.isEmpty() || photo.year in years) &&
            (size == GoalSize.ANY || photo.size >= size.minBytes) &&
            (places.isEmpty() || photo.place?.let { at -> places.any { it.takes(at) } } == true)

    /** Whether this place takes a photo taken [at]: it lies there, and in none of the places taken out of it. */
    private fun PlaceKey.takes(at: Place): Boolean = matches(at) && without[this].orEmpty().none { it.matches(at) }

    /** The photos of the goal still to decide: none decided as Trash or Treasure, as [nextRound] counts. */
    fun open(
        photos: List<Photo>,
        decided: Map<Uri, Decided>,
    ): List<Photo> = photos.filter { matches(it) && decided.stillJudged(it) !in SETTLED }

    /**
     * "x von y": x the photos of [done] not open again, those no longer among [photos] (in the bin) included
     * while last decided as Trash or Treasure, never as Später; y those plus the goal's photos still [open].
     * Every photo in [done] has its entry in [decided]: only [Sorting.undo] takes one out, and from [done] too;
     * a file read without it counts as nothing sorted.
     */
    fun progress(
        done: Set<Uri>,
        photos: List<Photo>,
        decided: Map<Uri, Decided>,
    ): GoalProgress {
        val listed = photos.associateBy { it.uri }
        val counted =
            done.count { uri ->
                listed[uri]?.let { decided.stillJudged(it) in SETTLED }
                    ?: (decided.getValue(uri).decision in SETTLED)
            }
        return GoalProgress(done = counted, total = counted + open(photos, decided).size)
    }
}

/** "[done] von [total]" of a goal; [finished] once nothing is open, so a goal without photos is through too. */
data class GoalProgress(
    val done: Int,
    val total: Int,
) {
    val finished: Boolean
        get() = done == total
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

/**
 * "Wie groß?": the least file size of a photo of the goal, in bytes as Android shows them (1 MB = 1,000,000). A
 * photo of unknown size (0) is of no size but [ANY].
 */
enum class GoalSize(
    val minBytes: Long,
) {
    ANY(0),
    FROM_5_MB(FIVE_MB),
    FROM_10_MB(TEN_MB),
}

private const val FIVE_MB = 5_000_000L
private const val TEN_MB = 10_000_000L
