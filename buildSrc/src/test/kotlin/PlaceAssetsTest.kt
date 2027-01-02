import io.github.buwe.trashure.places.LonLat
import io.github.buwe.trashure.places.PlaceAssets
import io.github.buwe.trashure.places.SourceCity
import io.github.buwe.trashure.places.SourceProvince
import io.github.buwe.trashure.places.SourceSea
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class PlaceAssetsTest {
    @Test
    fun aBumpWithinTheToleranceIsSmoothedAwayAndTheCornersStay() {
        assertEquals(square(), PlaceAssets.simplify(squareWithBump(SMALL_BUMP), TOLERANCE))
    }

    @Test
    fun aBumpBeyondTheToleranceStaysInTheBorder() {
        val ring = squareWithBump(BIG_BUMP)

        assertEquals(ring, PlaceAssets.simplify(ring, TOLERANCE))
    }

    @Test
    fun aCityBelongsToTheProvinceWhoseBordersHoldItNeverToTheCodeItCarries() {
        val cities =
            listOf(
                city(id = 1, at = LonLat(0.2, 0.2), admin1Code = "2"),
                city(id = 2, at = LonLat(1.0, 1.0), admin1Code = "1"),
                city(id = 3, at = LonLat(12.5, 12.5), admin1Code = "1"),
            )

        assertEquals(
            mapOf(1L to "OUTER", 2L to "INNER", 3L to "ISLAND"),
            PlaceAssets.assignCities(cities, PROVINCES),
        )
    }

    @Test
    fun aCityOutsideEveryBorderOfItsCountryTakesItsCodeElseTheNearestProvinceOfItsCountry() {
        val cities =
            listOf(
                city(id = 4, at = LonLat(11.01, 10.5), admin1Code = "3"),
                city(id = 5, at = LonLat(5.0, 5.0), admin1Code = "9"),
                city(id = 6, at = LonLat(9.0, 9.0), admin1Code = "9", country = "ZZ"),
            )

        assertEquals(mapOf(4L to "ISLAND", 5L to "OUTER"), PlaceAssets.assignCities(cities, PROVINCES))
    }

    // Far north a degree of longitude is half as long: 1.5° east are 83 km, 1° north are 111 km (Kerch).
    @Test
    fun theNearestProvinceIsMeasuredInKilometresNotDegrees() {
        val east = SourceProvince("EAST", "NN.1", "East", "NN", listOf(box(1.5, 59.5, 2.5, 60.5)))
        val north = SourceProvince("NORTH", "NN.2", "North", "NN", listOf(box(-0.5, 61.0, 0.5, 62.0)))
        val farNorth = city(id = 10, at = LonLat(0.0, 60.0), admin1Code = "9", country = "NN")

        assertEquals(mapOf(10L to "EAST"), PlaceAssets.assignCities(listOf(farNorth), listOf(north, east)))
    }

    @Test
    fun aCityNeverLandsInAProvinceOfAnotherCountryNotEvenInsideItsBorder() {
        val cities =
            listOf(
                city(id = 7, at = LonLat(20.5, 20.5), admin1Code = "1"),
                city(id = 8, at = LonLat(20.5, 20.6), admin1Code = "9"),
                city(id = 9, at = LonLat(11.01, 10.6), admin1Code = "3", country = "YY"),
            )

        assertEquals(
            mapOf(7L to "OUTER", 8L to "ISLAND", 9L to "NEIGHBOUR"),
            PlaceAssets.assignCities(cities, PROVINCES),
        )
    }

    @Test
    fun theListsComeOutTheSameWhateverOrderTheSourcesCameIn() {
        val cities = listOf(city(id = 7, at = LonLat(0.2, 0.2)), city(id = 3, at = LonLat(1.0, 1.0)))
        val provinceOf = mapOf(7L to "OUTER", 3L to "INNER")

        assertArrayEquals(
            PlaceAssets.encodeProvinces(PROVINCES),
            PlaceAssets.encodeProvinces(PROVINCES.reversed()),
        )
        assertArrayEquals(
            PlaceAssets.encodeCities(cities, provinceOf),
            PlaceAssets.encodeCities(cities.reversed(), provinceOf),
        )
    }

    // PR 16, item 1 (page rev 1798851256-0da2), 1 and 4: one row per German name, North and South Atlantic as one; an
    // area without a name is no row.
    @Test
    fun seasOfTheSameNameAreOneAndSeasWithoutANameNone() {
        val seas =
            listOf(
                SourceSea(20, ATLANTIC, listOf(ring(0.0, 1.0))),
                SourceSea(5, "", listOf(ring(2.0, 3.0))),
                SourceSea(10, ATLANTIC, listOf(ring(4.0, 5.0))),
                SourceSea(30, "Karibisches Meer", listOf(ring(6.0, 7.0))),
            )

        assertEquals(
            mapOf(
                10L to (ATLANTIC to setOf(ring(0.0, 1.0), ring(4.0, 5.0))),
                30L to ("Karibisches Meer" to setOf(ring(6.0, 7.0))),
            ),
            PlaceAssets.joinSeas(seas).associate { it.id to (it.name to it.rings.toSet()) },
        )
    }

    private fun city(
        id: Long,
        at: LonLat,
        admin1Code: String = "",
        country: String = "XX",
    ) = SourceCity(id = id, name = "City $id", countryIso2 = country, admin1Code = admin1Code, position = at)

    private companion object {
        const val ATLANTIC = "Atlantischer Ozean"
        const val TOLERANCE = 0.01
        const val SMALL_BUMP = 0.001
        const val BIG_BUMP = 0.1

        fun ring(
            from: Double,
            to: Double,
        ) = listOf(LonLat(from, from), LonLat(to, from), LonLat(to, to), LonLat(from, to), LonLat(from, from))

        fun box(
            west: Double,
            south: Double,
            east: Double,
            north: Double,
        ) = listOf(
            LonLat(west, south),
            LonLat(east, south),
            LonLat(east, north),
            LonLat(west, north),
            LonLat(west, south),
        )

        fun square() = ring(0.0, 1.0)

        fun squareWithBump(bump: Double) = square().toMutableList().apply { add(2, LonLat(1.0 + bump, 0.5)) }

        /** OUTER has a hole that INNER fills (Brandenburg around Berlin); ISLAND has two outer rings; ZZ has none. */
        val PROVINCES =
            listOf(
                SourceProvince("OUTER", "XX.1", "Outer", "XX", listOf(ring(0.0, 2.0), ring(0.5, 1.5))),
                SourceProvince("INNER", "XX.2", "Inner", "XX", listOf(ring(0.5, 1.5))),
                SourceProvince("ISLAND", "XX.3", "Island", "XX", listOf(ring(10.0, 11.0), ring(12.0, 13.0))),
                SourceProvince("NEIGHBOUR", "YY.1", "Neighbour", "YY", listOf(ring(20.0, 21.0))),
            )
    }
}
