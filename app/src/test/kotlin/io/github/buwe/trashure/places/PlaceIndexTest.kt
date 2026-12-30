package io.github.buwe.trashure.places

import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.math.cos

/**
 * Promises of PR 13, 1a: a photo's country and province come from the province borders, never from the nearest
 * city; outside every border it takes the nearer border up to 3 km off the coast; its city is the nearest one of
 * that province up to 25 km, else it is "Außerhalb der Städte" of that province.
 *
 * Near the equator 1 km is [KM]° either way; further north a degree of longitude is shorter.
 */
class PlaceIndexTest {
    private val index =
        PlaceIndex.load(
            provinceList(
                // AA-1 has a hole that AA-2 fills (Brandenburg around Berlin) and an island further east.
                TestProvince("AA-1", "AA", square(0.0, 0.0, 1.0, 1.0), HOLE, square(3.0, 0.0, 4.0, 1.0)),
                TestProvince("AA-2", "AA", HOLE),
                // Across a strait of 3.9 km east of AA-1.
                TestProvince("BB-1", "BB", square(STRAIT_EAST, 0.0, 2.0, 1.0)),
                TestProvince("CC-1", "CC", square(10.0, NORTH, 11.0, NORTH + 1.0)),
                // A corner twice in a row, as rounding leaves it in the shipped borders.
                TestProvince("DD-1", "DD", square(20.0, 0.0, 21.0, 1.0).let { ring -> ring.take(3) + ring.drop(2) }),
            ),
            cityList(
                TestCity(CITY, "AA-1", LonLat(0.2, 0.2)),
                TestCity(BY_THE_STRAIT, "AA-1", LonLat(0.85, 0.5)),
                TestCity(ACROSS_THE_STRAIT, "BB-1", LonLat(1.04, 0.5)),
            ),
        )

    private fun aa1(city: Long? = null) = Place("AA", "AA-1", city)

    @Test
    fun theBordersTellTheProvinceHolesAndIslandsIncluded() {
        assertEquals(aa1(CITY), index.placeAt(LonLat(0.2, 0.21)))
        assertEquals(Place("AA", "AA-2", null), index.placeAt(LonLat(0.5, 0.5)))
        assertEquals(aa1(), index.placeAt(LonLat(3.5, 0.5)))
        assertEquals(Place.AT_SEA, index.placeAt(LonLat(6.0, 6.0)))
    }

    @Test
    fun offTheCoastAPhotoKeepsTheProvinceUpToThreeKilometres() {
        assertEquals(aa1(), index.placeAt(LonLat(0.5, -2.9 * KM)))
        assertEquals(Place.AT_SEA, index.placeAt(LonLat(0.5, -3.1 * KM)))
    }

    // Kilometres, not degrees: at 60.5° north a degree of longitude is half as long as at the equator.
    @Test
    fun theThreeKilometresHoldFarNorthAsWell() {
        val eastKm = KM / cos(Math.toRadians(NORTH + 0.5))

        assertEquals(Place("CC", "CC-1", null), index.placeAt(LonLat(11.0 + 2.9 * eastKm, NORTH + 0.5)))
        assertEquals(Place.AT_SEA, index.placeAt(LonLat(11.0 + 3.1 * eastKm, NORTH + 0.5)))
    }

    @Test
    fun aBorderWithAPointTwiceKeepsItsCoast() {
        assertEquals(Place("DD", "DD-1", null), index.placeAt(LonLat(20.5, -2.9 * KM)))
    }

    // Uwe's question: Aqaba or Eilat? Two countries in reach: the nearer border wins, whichever is listed first.
    @Test
    fun inAStraitTheNearerBorderWins() {
        assertEquals(aa1(BY_THE_STRAIT), index.placeAt(LonLat(1.0 + KM, 0.5)))
        assertEquals(Place("BB", "BB-1", ACROSS_THE_STRAIT), index.placeAt(LonLat(STRAIT_EAST - KM, 0.5)))
    }

    // The city across the strait is nearer, but in another province: the photo keeps its own province's city.
    @Test
    fun theCityIsTheNearestOfItsOwnProvinceUpToTwentyFiveKilometres() {
        assertEquals(aa1(BY_THE_STRAIT), index.placeAt(LonLat(0.99, 0.5)))
        assertEquals(aa1(CITY), index.placeAt(LonLat(0.2 + 24.9 * KM, 0.2)))
        assertEquals(aa1(), index.placeAt(LonLat(0.2 + 25.1 * KM, 0.2)))
    }

    private companion object {
        /** One kilometre in degrees of latitude (earth radius 6371 km). */
        const val KM = 1 / 111.195
        const val STRAIT_EAST = 1.035
        const val NORTH = 60.0
        const val CITY = 101L
        const val BY_THE_STRAIT = 102L
        const val ACROSS_THE_STRAIT = 201L
        val HOLE = square(0.4, 0.4, 0.6, 0.6)
    }
}
