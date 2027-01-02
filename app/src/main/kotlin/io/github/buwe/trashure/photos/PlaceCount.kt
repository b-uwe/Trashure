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
 * the one met first in [photos], then "Auf See" and "Ohne Ortsangabe" if any photo is there; [within] a country
 * or province the places one level below it with photos, ordered the same way, a province's "Außerhalb der Städte"
 * last. Photos whose place is not read yet count nowhere.
 */
fun placesByOpen(
    photos: List<Photo>,
    decided: Map<Uri, Decided>,
    within: PlaceKey.Area? = null,
): List<PlaceCount> {
    val row: (Place) -> PlaceKey? = within?.let { it::below } ?: Place::row
    val keys = photos.mapNotNull { it.place?.let(row) }.distinct()
    val open = Goal().open(photos, decided).mapNotNull { it.place?.let(row) }.groupingBy { it }.eachCount()
    fun counted(rows: List<PlaceKey>) = rows.map { key -> PlaceCount(key, open[key] ?: 0) }

    val elsewhere = (listOf(PlaceKey.AtSea, PlaceKey.NoLocation) + keys.filterIsInstance<PlaceKey.OutsideCities>())
    val last = elsewhere.filter { it in keys }
    return counted(keys - last.toSet()).sortedByDescending { it.open } + counted(last)
}

/** The place of a photo in [photos] that [key] takes, to mark the rows above it on "Wo?"; null if none. */
fun placeOf(
    key: PlaceKey?,
    photos: List<Photo>,
): Place? = key?.let { photos.firstNotNullOfOrNull { photo -> photo.place?.takeIf(key::matches) } }

/** The row of "Wo?" a photo taken at this place counts in. */
private val Place.row: PlaceKey
    get() =
        when {
            country != null -> PlaceKey.Country(country)
            atSea -> PlaceKey.AtSea
            else -> PlaceKey.NoLocation
        }
