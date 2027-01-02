package io.github.buwe.trashure.places

import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.buwe.trashure.photos.Goal
import io.github.buwe.trashure.photos.GoalSize
import io.github.buwe.trashure.photos.photo
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Promises of PR 13, 1a: a goal "Wo" takes the photos taken there, at the level chosen: a country takes all of
 * its provinces and cities, "Außerhalb der Städte" included; a province all of its cities. A photo whose place is
 * not read yet, or that has none, fits no place goal; it still fits every goal without a place.
 *
 * Robolectric only provides android.net.Uri here.
 */
@RunWith(AndroidJUnit4::class)
class GoalPlaceTest {
    // Ids 0..7: Köln, Bonn (same province), outside its cities, Aqaba, no place, not read yet, two seas.
    private val library =
        listOf(
            Place(DE, NRW, KOELN),
            Place(DE, NRW, BONN),
            Place(DE, NRW, null),
            Place(JO, AQABA_PROVINCE, AQABA),
            Place.NONE,
            null,
            Place(sea = CARIBBEAN),
            Place(sea = ATLANTIC),
        ).mapIndexed { id, place -> photo(id).copy(place = place) }

    private fun ids(goal: Goal) = library.indices.filter { id -> goal.matches(library[id]) }

    @Test
    fun aPlaceTakesThePhotosTakenThereAtTheLevelChosen() {
        assertEquals(listOf(0, 1, 2), ids(Goal(places = setOf(PlaceKey.Country(DE)))))
        assertEquals(listOf(0, 1, 2), ids(Goal(places = setOf(PlaceKey.Province(NRW)))))
        assertEquals(listOf(0), ids(Goal(places = setOf(PlaceKey.City(KOELN)))))
        assertEquals(listOf(3), ids(Goal(places = setOf(PlaceKey.Country(JO)))))
        assertEquals(emptyList<Int>(), ids(Goal(places = setOf(PlaceKey.Province("JOR-1")))))
    }

    // PR 14, item 1: the sea and "Ohne Ortsangabe" are never mixed up, and no country takes either.
    // PR 16, item 1 (page rev 1798851256-0da2), 5: a sea takes neither a photo on land nor one of another sea.
    @Test
    fun eachSeaAndNoLocationAreEachTheirOwnPlace() {
        assertEquals(listOf(6), ids(Goal(places = setOf(PlaceKey.Sea(CARIBBEAN)))))
        assertEquals(listOf(7), ids(Goal(places = setOf(PlaceKey.Sea(ATLANTIC)))))
        assertEquals(listOf(4), ids(Goal(places = setOf(PlaceKey.NoLocation))))
    }

    // PR 16, item 2 (page rev 1798851256-0da2), 9 and 17: places of several countries, seas and levels take exactly
    // the photos of each of them.
    @Test
    fun severalPlacesTakeThePhotosOfEachOfThem() {
        val places = setOf(PlaceKey.City(BONN), PlaceKey.Country(JO), PlaceKey.Sea(ATLANTIC), PlaceKey.NoLocation)

        assertEquals(listOf(1, 3, 4, 7), ids(Goal(places = places)))
        assertEquals(listOf(0, 1, 2), ids(Goal(places = setOf(PlaceKey.City(KOELN), PlaceKey.Province(NRW)))))
    }

    // PR 16, item 2 (page rev 1798851256-0da2), 10, 11 and 17: a place taken out of a chosen area gives none of its
    // photos, at every level below it; the rest of the area and the other places still count.
    @Test
    fun aPlaceTakenOutGivesNoneOfItsPhotos() {
        val germany = setOf(PlaceKey.Country(DE))
        fun out(vararg places: PlaceKey) = mapOf<PlaceKey, Set<PlaceKey>>(PlaceKey.Country(DE) to places.toSet())

        assertEquals(listOf(1, 2), ids(Goal(places = germany, without = out(PlaceKey.City(KOELN)))))
        assertEquals(listOf(0, 1), ids(Goal(places = germany, without = out(PlaceKey.OutsideCities(NRW)))))
        val outOfBoth = out(PlaceKey.City(KOELN), PlaceKey.City(BONN))
        assertEquals(listOf(2, 7), ids(Goal(places = germany + PlaceKey.Sea(ATLANTIC), without = outOfBoth)))
        assertEquals(emptyList<Int>(), ids(Goal(places = germany, without = out(PlaceKey.Province(NRW)))))
        // Places taken out of an area not chosen take nothing out, and nothing in.
        val ofNrw = mapOf<PlaceKey, Set<PlaceKey>>(PlaceKey.Province(NRW) to setOf(PlaceKey.City(KOELN)))
        assertEquals(listOf(0, 1, 2), ids(Goal(places = germany, without = ofNrw)))
        assertEquals(listOf(7), ids(Goal(places = setOf(PlaceKey.Sea(ATLANTIC)), without = out(PlaceKey.City(KOELN)))))
    }

    @Test
    fun withoutAPlaceEveryPhotoFitsTheReadAndTheUnreadAlike() {
        assertEquals(library.indices.toList(), ids(Goal()))
    }

    // Wo narrows Was, Wann and the size like they narrow each other.
    @Test
    fun aPlaceNarrowsFoldersYearsAndSize() {
        val inKoeln = photo(0).copy(place = Place(DE, NRW, KOELN), folder = CAMERA, year = YEAR)
        val goal = Goal(setOf(CAMERA), setOf(YEAR), GoalSize.ANY, setOf(PlaceKey.City(KOELN)))

        assertEquals(true, goal.matches(inKoeln))
        assertEquals(false, goal.matches(inKoeln.copy(folder = "WhatsApp")))
        assertEquals(false, goal.matches(inKoeln.copy(year = YEAR - 1)))
        assertEquals(false, goal.copy(size = GoalSize.FROM_10_MB).matches(inKoeln))
        assertEquals(false, goal.matches(inKoeln.copy(place = Place(DE, NRW, BONN))))
    }

    private companion object {
        const val DE = "DE"
        const val JO = "JO"
        const val NRW = "DEU-1572"
        const val AQABA_PROVINCE = "JOR-849"
        const val KOELN = 2_886_242L
        const val BONN = 2_946_447L
        const val AQABA = 250_774L
        const val CARIBBEAN = 1L
        const val ATLANTIC = 2L
        const val CAMERA = "Camera"
        const val YEAR = 2024
    }
}
