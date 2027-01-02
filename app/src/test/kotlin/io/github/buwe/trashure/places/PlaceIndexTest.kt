package io.github.buwe.trashure.places

import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.math.cos

/**
 * Promises of PR 13, 1a: a photo's country and province come from the province borders, never from the nearest
 * city; outside every border it takes the nearer border up to 3 km off the coast; its city is the nearest one of
 * that province up to 25 km, else it is "Außerhalb der Städte" of that province.
 *
 * PR 16, item 1 (page rev 1798851256-0da2), 6 and 7: further off the coast a photo lies in the sea whose border holds
 * it, else in the nearest sea; across the date line as well.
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
                // Up to the date line, in the Pacific.
                TestProvince("FJ-1", "FJ", square(179.0, 20.0, 180.0, 21.0)),
            ),
            cityList(
                TestCity(CITY, "AA-1", LonLat(0.2, 0.2)),
                TestCity(BY_THE_STRAIT, "AA-1", LonLat(0.85, 0.5)),
                TestCity(ACROSS_THE_STRAIT, "BB-1", LonLat(1.04, 0.5)),
                TestCity(BY_THE_LINE, "FJ-1", LonLat(179.99, 20.5)),
            ),
            seaList(
                TestSea(OPEN_SEA, square(-10.0, -10.0, 30.0, -0.01)),
                TestSea(NORTH_SEA, square(11.02, NORTH - 1.0, 15.0, NORTH + 2.0)),
                // A gap between the bays, left by the simplified borders: 0.1° to the west, 0.05° to the east.
                TestSea(WEST_BAY, square(5.0, 5.0, 5.9, 7.0)),
                TestSea(EAST_BAY, square(6.05, 5.0, 8.0, 7.0)),
                // East of the date line the seas begin anew at -180°.
                TestSea(EAST_OF_THE_LINE, square(-180.0, 15.0, -170.0, 25.0)),
                TestSea(FAR_EAST, square(-179.0, 25.0, -170.0, 35.0)),
                TestSea(WEST_OF_THE_LINE, square(170.0, 25.0, 180.0, 35.0)),
            ),
        )

    private fun aa1(city: Long? = null) = Place("AA", "AA-1", city)

    private fun sea(id: Long) = Place(sea = id)

    @Test
    fun theBordersTellTheProvinceHolesAndIslandsIncluded() {
        assertEquals(aa1(CITY), index.placeAt(LonLat(0.2, 0.21)))
        assertEquals(Place("AA", "AA-2", null), index.placeAt(LonLat(0.5, 0.5)))
        assertEquals(aa1(), index.placeAt(LonLat(3.5, 0.5)))
    }

    @Test
    fun offTheCoastAPhotoKeepsTheProvinceUpToThreeKilometres() {
        assertEquals(aa1(), index.placeAt(LonLat(0.5, -2.9 * KM)))
        assertEquals(sea(OPEN_SEA), index.placeAt(LonLat(0.5, -3.1 * KM)))
    }

    // Kilometres, not degrees: at 60.5° north a degree of longitude is half as long as at the equator.
    @Test
    fun theThreeKilometresHoldFarNorthAsWell() {
        val eastKm = KM / cos(Math.toRadians(NORTH + 0.5))

        assertEquals(Place("CC", "CC-1", null), index.placeAt(LonLat(11.0 + 2.9 * eastKm, NORTH + 0.5)))
        assertEquals(sea(NORTH_SEA), index.placeAt(LonLat(11.0 + 3.1 * eastKm, NORTH + 0.5)))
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

    // Satz 5 and 6: the sea whose border holds the photo; in a gap between the borders the nearest, not the first.
    @Test
    fun offTheCoastAPhotoLiesInItsSeaElseInTheNearest() {
        assertEquals(sea(WEST_BAY), index.placeAt(LonLat(5.5, 6.0)))
        assertEquals(sea(EAST_BAY), index.placeAt(LonLat(6.0, 6.0)))
    }

    // Satz 7: -179.99° is 1 km from the coast at 180°, -179.96° 4 km; the nearest city and sea lie across the line.
    @Test
    fun theDateLineSeparatesNeitherCoastNorSea() {
        val eastOfTheLine = cos(Math.toRadians(20.5))

        assertEquals(Place("FJ", "FJ-1", BY_THE_LINE), index.placeAt(LonLat(-180.0 + KM / eastOfTheLine, 20.5)))
        assertEquals(sea(EAST_OF_THE_LINE), index.placeAt(LonLat(-180.0 + 4 * KM / eastOfTheLine, 20.5)))
        assertEquals(sea(WEST_OF_THE_LINE), index.placeAt(LonLat(-179.95, 30.0)))
    }

    private companion object {
        /** One kilometre in degrees of latitude (earth radius 6371 km). */
        const val KM = 1 / 111.195
        const val STRAIT_EAST = 1.035
        const val NORTH = 60.0
        const val CITY = 101L
        const val BY_THE_STRAIT = 102L
        const val ACROSS_THE_STRAIT = 201L
        const val BY_THE_LINE = 301L
        const val OPEN_SEA = 1L
        const val NORTH_SEA = 2L
        const val WEST_BAY = 3L
        const val EAST_BAY = 4L
        const val EAST_OF_THE_LINE = 5L
        const val FAR_EAST = 6L
        const val WEST_OF_THE_LINE = 7L
        val HOLE = square(0.4, 0.4, 0.6, 0.6)
    }
}
