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
 * its provinces with photos, ordered the same way. Photos whose place is not read yet count nowhere.
 */
fun placesByOpen(
    photos: List<Photo>,
    decided: Map<Uri, Decided>,
    within: PlaceKey.Country? = null,
): List<PlaceCount> {
    val row: (Place) -> PlaceKey? = if (within == null) Place::row else { place -> place.provinceIn(within) }
    val keys = photos.mapNotNull { it.place?.let(row) }.distinct()
    val open = Goal().open(photos, decided).mapNotNull { it.place?.let(row) }.groupingBy { it }.eachCount()
    fun counted(rows: List<PlaceKey>) = rows.map { key -> PlaceCount(key, open[key] ?: 0) }

    val places = keys.filter { it is PlaceKey.Country || it is PlaceKey.Province }
    val elsewhere = listOf(PlaceKey.AtSea, PlaceKey.NoLocation).filter { it in keys }
    return counted(places).sortedByDescending { it.open } + counted(elsewhere)
}

/**
 * The country whose list on "Wo?" holds [key]: for a province its country, as [photos] taken there tell; null for
 * any other place, which the top list holds, and for a province no photo is known in.
 */
fun countryOf(
    key: PlaceKey?,
    photos: List<Photo>,
): PlaceKey.Country? {
    val province = key as? PlaceKey.Province ?: return null
    val country = photos.firstNotNullOfOrNull { photo -> photo.place?.takeIf(province::matches)?.country }
    return country?.let(PlaceKey::Country)
}

/** The row of a photo taken at this place on "Wo?" within [country]: its province, none outside [country]. */
private fun Place.provinceIn(country: PlaceKey.Country): PlaceKey? =
    province?.takeIf { country.matches(this) }?.let(PlaceKey::Province)

/** The row of "Wo?" a photo taken at this place counts in. */
private val Place.row: PlaceKey
    get() =
        when {
            country != null -> PlaceKey.Country(country)
            atSea -> PlaceKey.AtSea
            else -> PlaceKey.NoLocation
        }
