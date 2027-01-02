package io.github.buwe.trashure.ui.photos

import androidx.annotation.StringRes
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
 * How several places are named: [two] joins two ("Hamburg, Köln"), [more] names the first and how many follow
 * ("Hamburg und 3 weitere Orte"), [without] an area and what is taken out of it ("Deutschland ohne Hamburg"),
 * [count] how many places there are ("3 Orte").
 */
internal class PlaceWords(
    val two: (String, String) -> String,
    val more: (String, Int) -> String,
    val without: (String, String) -> String,
    val count: (Int) -> String,
)

/** [PlaceWords] in the app's words. */
@Composable
internal fun placeWords(): PlaceWords {
    val resources = LocalResources.current
    return PlaceWords(
        two = { first, second -> resources.getString(R.string.place_two, first, second) },
        more = { first, count -> resources.getQuantityString(R.plurals.place_more, count, first, count) },
        without = { area, out -> resources.getString(R.string.place_without, area, out) },
        count = { count -> resources.getQuantityString(R.plurals.place_count, count, count) },
    )
}

/**
 * The name of several [places], with the ones [without] takes out of each, in a goal's name, the chip in "Wo?" and
 * the line above "Übernehmen", or in the row of the place [beside] them, in the app's words; each as [placeTitle]
 * names it.
 */
@Composable
internal fun placesTitle(
    places: Collection<PlaceKey>,
    without: Map<PlaceKey, Set<PlaceKey>> = emptyMap(),
    beside: PlaceKey? = null,
): String {
    val out = places.flatMap { without[it].orEmpty() }
    val titles = (places + out).associateWith { placeTitle(it, beside) }
    return placesTitle(places, out, titles::getValue, placeWords(), without[places.first()].orEmpty())
}

/** What is taken out of the area [beside], [without], in its row: as [placeTitle] names them, or by how many. */
@Composable
internal fun withoutTitle(
    without: Collection<PlaceKey>,
    beside: PlaceKey? = null,
): String {
    val titles = without.associateWith { placeTitle(it, beside) }
    return withoutTitle(without, titles::getValue, placeWords())
}

/**
 * The name of several [places], in the order chosen, with the places [without] taken out of them, as [words] puts
 * it: the first by its [title], with the ones taken out of it, [ofFirst], if any ("Deutschland ohne Hamburg"); two
 * joined if none is taken out anywhere ("Hamburg, Köln"), else the first and how many follow ("Hamburg und 3
 * weitere Orte"), so the name never claims a whole area something is taken out of.
 */
internal fun placesTitle(
    places: Collection<PlaceKey>,
    without: Collection<PlaceKey>,
    title: (PlaceKey) -> String,
    words: PlaceWords,
    ofFirst: Collection<PlaceKey> = without,
): String {
    val first =
        if (ofFirst.isEmpty()) {
            title(places.first())
        } else {
            words.without(title(places.first()), withoutTitle(ofFirst, title, words))
        }
    return when {
        places.size == 1 -> first
        places.size == 2 && without.isEmpty() -> words.two(first, title(places.last()))
        else -> words.more(first, places.size - 1)
    }
}

/** The places [without] taken out of an area, as [words] puts it: up to two by their [title], more by how many. */
internal fun withoutTitle(
    without: Collection<PlaceKey>,
    title: (PlaceKey) -> String,
    words: PlaceWords,
): String =
    when (without.size) {
        1 -> title(without.first())
        2 -> words.two(title(without.first()), title(without.last()))
        else -> words.count(without.size)
    }

/**
 * The hint after the count of a place's row, [shown] on screen and [spoken] by TalkBack, about the [names] of the
 * places chosen inside it or taken out of it.
 */
internal class PlaceHint(
    @param:StringRes val shown: Int,
    @param:StringRes val spoken: Int,
    val names: String,
)

/**
 * The hint in the row of [row]: the places of [selection] taken out of it, else the ones chosen inside it; none if
 * there are neither.
 */
@Composable
internal fun placeHint(
    selection: PlaceSelection,
    row: PlaceKey,
): PlaceHint? {
    val without = selection.withoutIn(row)
    val chosen = selection.chosenIn(row)
    return when {
        without.isNotEmpty() ->
            PlaceHint(R.string.place_row_without, R.string.place_row_without_spoken, withoutTitle(without, row))
        chosen.isNotEmpty() ->
            PlaceHint(
                R.string.place_chosen_below,
                R.string.place_chosen_below_spoken,
                placesTitle(chosen, beside = row),
            )
        else -> null
    }
}
