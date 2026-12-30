package io.github.buwe.trashure.photos

import android.net.Uri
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
    val places = photos.mapNotNull { it.place }
    val open = Goal().open(photos, decided).mapNotNull { it.place }
    fun counted(keys: List<PlaceKey>) = keys.map { key -> PlaceCount(key, open.count(key::matches)) }

    val countries = places.mapNotNull { it.country }.distinct().map(PlaceKey::Country)
    val elsewhere = listOf(PlaceKey.AtSea, PlaceKey.NoLocation).filter { key -> places.any(key::matches) }
    return counted(countries).sortedByDescending { it.open } + counted(elsewhere)
}
