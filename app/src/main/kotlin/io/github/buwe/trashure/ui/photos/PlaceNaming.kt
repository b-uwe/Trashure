package io.github.buwe.trashure.ui.photos

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import io.github.buwe.trashure.R
import io.github.buwe.trashure.places.PlaceKey
import java.util.Locale

/**
 * The place as the user sees it: a country by its name in the language of the app, "Ohne Ortsangabe", "Außerhalb der
 * Städte", any other (province, city, sea) by its name in [LocalPlaceNames].
 */
@Composable
internal fun placeName(key: PlaceKey): String =
    when (key) {
        is PlaceKey.Country ->
            Locale
                .Builder()
                .setRegion(key.iso2)
                .build()
                .getDisplayCountry(Locale.forLanguageTag(stringResource(R.string.place_names_language)))
        PlaceKey.NoLocation -> stringResource(R.string.place_no_location)
        is PlaceKey.OutsideCities -> stringResource(R.string.place_outside_cities)
        else -> {
            // Shown, so needed. While the lists load, or if they cannot be read, the code stands in for the name.
            val need = LocalNeedPlaceNames.current
            LaunchedEffect(need) { need() }
            LocalPlaceNames.current.name(key) ?: key.text
        }
    }

/**
 * The place in a goal's name, the chip in "Wo?", the way, or the row of the place [beside] it: "Außerhalb der Städte"
 * with its province unless [beside] is that province, any other as [placeName].
 */
@Composable
internal fun placeTitle(
    key: PlaceKey,
    beside: PlaceKey? = null,
): String =
    if (key is PlaceKey.OutsideCities && beside != PlaceKey.Province(key.code)) {
        stringResource(R.string.place_outside_cities_of, placeName(PlaceKey.Province(key.code)))
    } else {
        placeName(key)
    }

/**
 * The name of several [places] in a goal's name, the chip in "Wo?" and the line above "Übernehmen", or in the row of
 * the place [beside] them, in the app's words; each as [placeTitle] names it.
 */
@Composable
internal fun placesTitle(
    places: Collection<PlaceKey>,
    beside: PlaceKey? = null,
): String {
    val titles = places.associateWith { placeTitle(it, beside) }
    val resources = LocalResources.current
    return placesTitle(
        places = places,
        title = titles::getValue,
        two = { first, second -> resources.getString(R.string.place_two, first, second) },
        more = { first, count -> resources.getQuantityString(R.plurals.place_more, count, first, count) },
    )
}

/**
 * The name of several [places], in the order chosen: one by its [title], two as [two] joins them ("Hamburg, Köln"),
 * more by the first and how many follow, as [more] gives them ("Hamburg und 3 weitere Orte").
 */
internal fun placesTitle(
    places: Collection<PlaceKey>,
    title: (PlaceKey) -> String,
    two: (String, String) -> String,
    more: (String, Int) -> String,
): String =
    when (places.size) {
        1 -> title(places.first())
        2 -> two(title(places.first()), title(places.last()))
        else -> more(title(places.first()), places.size - 1)
    }
