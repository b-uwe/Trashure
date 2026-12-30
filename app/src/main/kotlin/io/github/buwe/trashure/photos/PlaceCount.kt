package io.github.buwe.trashure.photos

import android.net.Uri
import io.github.buwe.trashure.places.Place
import io.github.buwe.trashure.places.PlaceKey

/** One row of "Wo?": a place and how many photos taken there are still to decide. */
data class PlaceCount(
    val key: PlaceKey,
    val open: Int,
)

/**
 * The rows of "Wo?": every country with photos, the one with the most photos still to decide first and at a tie
 * the one met first in [photos], then "Auf See" and "Ohne Ortsangabe" if any photo is there. Photos whose place is
 * not read yet count nowhere.
 */
fun placesByOpen(
    photos: List<Photo>,
    decided: Map<Uri, Decided>,
): List<PlaceCount> {
    val keys = photos.mapNotNull { it.place?.row }.distinct()
    val open = Goal().open(photos, decided).mapNotNull { it.place?.row }.groupingBy { it }.eachCount()
    fun counted(rows: List<PlaceKey>) = rows.map { key -> PlaceCount(key, open[key] ?: 0) }

    val countries = keys.filterIsInstance<PlaceKey.Country>()
    val elsewhere = listOf(PlaceKey.AtSea, PlaceKey.NoLocation).filter { it in keys }
    return counted(countries).sortedByDescending { it.open } + counted(elsewhere)
}

/** The row of "Wo?" a photo taken at this place counts in. */
private val Place.row: PlaceKey
    get() =
        when {
            country != null -> PlaceKey.Country(country)
            atSea -> PlaceKey.AtSea
            else -> PlaceKey.NoLocation
        }
