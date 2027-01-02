package io.github.buwe.trashure.photos

import io.github.buwe.trashure.places.LocationRefused
import io.github.buwe.trashure.places.LonLat
import io.github.buwe.trashure.places.PhotoPlaceStore
import io.github.buwe.trashure.places.Place
import io.github.buwe.trashure.places.PlaceIndex
import io.github.buwe.trashure.places.PlaceReader
import io.github.buwe.trashure.places.TestCity
import io.github.buwe.trashure.places.TestProvince
import io.github.buwe.trashure.places.TestSea
import io.github.buwe.trashure.places.cityList
import io.github.buwe.trashure.places.provinceList
import io.github.buwe.trashure.places.seaList
import io.github.buwe.trashure.places.square
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import java.io.File
import java.io.IOException

/** Where photo [id] was taken: every third in Germany, the one after it at sea, the next without a position. */
internal fun placeOf(id: Int): Place =
    when (id % 3) {
        0 -> GERMAN_PLACE
        1 -> SEA_PLACE
        else -> Place.NONE
    }

/** The photos of [library], each with [placeOf] its index, as the start shows them once read. */
internal fun located(library: List<Photo>) = library.mapIndexed { id, shot -> shot.copy(place = placeOf(id)) }

internal val GERMAN_PLACE = Place("DE", "DEU-1", null)

/** The one sea of the place lists. */
internal val SEA_PLACE = Place(sea = 1L)

/** The German name of [SEA_PLACE] in the place lists. */
internal const val SEA_NAME = "Karibisches Meer"

/** A place in [GERMAN_PLACE]'s province, in its one city; [placeOf] never gives it. */
internal val GERMAN_CITY_PLACE = Place("DE", "DEU-1", 7L)

/** The name of [GERMAN_CITY_PLACE]'s city in the place lists. */
internal const val GERMAN_CITY = "Köln"

/** A place abroad; the place lists know it, but [placeOf] never gives it. */
internal val EGYPTIAN_PLACE = Place("EG", "EGY-1", null)

/** The name of [GERMAN_PLACE]'s province in the place lists. */
internal const val GERMAN_PROVINCE = "Nordrhein-Westfalen"

/** The name of [EGYPTIAN_PLACE]'s province in the place lists. */
internal const val EGYPTIAN_PROVINCE = "Rotes Meer"

/**
 * Reads [where] each photo of [library] was taken, by its index, on [dispatcher], saving to [file]. The place lists
 * know only [GERMAN_PLACE], [GERMAN_CITY_PLACE] (more than 25 km apart) and [EGYPTIAN_PLACE]; what goes wrong, and
 * when, says [trouble].
 */
internal fun placeReader(
    library: List<Photo>,
    file: File,
    dispatcher: CoroutineDispatcher,
    where: (Int) -> Place = ::placeOf,
    trouble: PlaceTrouble = PlaceTrouble(),
) = PlaceReader(
    { uri ->
        if (trouble.refused) throw LocationRefused()
        when (where(library.indexOfFirst { it.uri == uri })) {
            GERMAN_PLACE -> LonLat(0.5, 0.5)
            GERMAN_CITY_PLACE -> LonLat(0.2, 0.2)
            EGYPTIAN_PLACE -> LonLat(2.5, 0.5)
            SEA_PLACE -> LonLat(SEA, SEA)
            else -> null
        }
    },
    PhotoPlaceStore(file),
    {
        if (trouble.listsBroken) throw IOException("asset")
        val germany = TestProvince("DEU-1", "DE", square(0.0, 0.0, 1.0, 1.0), name = GERMAN_PROVINCE)
        val egypt = TestProvince("EGY-1", "EG", square(2.0, 0.0, 3.0, 1.0), name = EGYPTIAN_PROVINCE)
        val city = TestCity(GERMAN_CITY_PLACE.city!!, "DEU-1", LonLat(0.2, 0.2), GERMAN_CITY)
        val sea = TestSea(SEA_PLACE.sea!!, square(SEA - 1, SEA - 1, SEA + 1, SEA + 1), name = SEA_NAME)
        PlaceIndex.load(provinceList(germany, egypt), cityList(city), seaList(sea))
    },
    dispatcher,
)

/** While [listsBroken] the place lists cannot be read; while [refused] the app may not read any photo's position. */
internal class PlaceTrouble(
    var listsBroken: Boolean = false,
    var refused: Boolean = false,
)

/**
 * For tests that do not choose a place: nothing read yet, nothing saved, and the place lists, if ever asked for,
 * cannot be read.
 */
internal fun noPlaces() =
    placeReader(
        emptyList(),
        File(System.getProperty("java.io.tmpdir"), "no-places-${System.nanoTime()}/places"),
        Dispatchers.Unconfined,
        trouble = PlaceTrouble(listsBroken = true),
    )

private const val SEA = 50.0
