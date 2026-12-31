package io.github.buwe.trashure.ui.photos

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.res.stringResource
import io.github.buwe.trashure.R
import io.github.buwe.trashure.places.PlaceKey
import java.util.Locale

/**
 * The place as the user sees it: a country by its name in the language of the app, "Auf See", "Ohne Ortsangabe",
 * "Außerhalb der Städte", any other by its name in [LocalPlaceNames].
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
        PlaceKey.AtSea -> stringResource(R.string.place_at_sea)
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
