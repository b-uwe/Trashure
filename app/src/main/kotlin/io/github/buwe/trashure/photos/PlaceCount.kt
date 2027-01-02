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
 * the one met first in [photos], then each sea with photos ordered the same way, then "Ohne Ortsangabe" if any photo
 * is there; [within] a country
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
    fun byOpen(rows: List<PlaceKey>) = counted(rows).sortedByDescending { it.open }

    val seas = keys.filterIsInstance<PlaceKey.Sea>()
    val last = (listOf(PlaceKey.NoLocation) + keys.filterIsInstance<PlaceKey.OutsideCities>()).filter { it in keys }
    return byOpen(keys - seas.toSet() - last.toSet()) + byOpen(seas) + counted(last)
}

/** The place of a photo in [photos] that [key] takes, to mark the rows above it on "Wo?"; null if none. */
fun placeOf(
    key: PlaceKey,
    photos: List<Photo>,
): Place? = photos.firstNotNullOfOrNull { photo -> photo.place?.takeIf(key::matches) }

/** Each of these places with [placeOf] it in [photos]; one no photo is taken at is left out. */
fun Set<PlaceKey>.associateWithPlaceIn(photos: List<Photo>): Map<PlaceKey, Place> =
    mapNotNull { key -> placeOf(key, photos)?.let { key to it } }.toMap()

/** The row of "Wo?" a photo taken at this place counts in. */
private val Place.row: PlaceKey
    get() =
        when {
            country != null -> PlaceKey.Country(country)
            sea != null -> PlaceKey.Sea(sea)
            else -> PlaceKey.NoLocation
        }
