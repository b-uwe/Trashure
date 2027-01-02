package io.github.buwe.trashure.places

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Promises of PR 13, 1a, against the place lists the app ships: a photo never lands in a country whose borders
 * it is not in; a photo off the coast keeps the nearer country; districts belong to their city; overseas
 * regions and Northern Cyprus are not lost. Points are those of the GeoNames cities, unless named otherwise.
 *
 * Robolectric provides the app's assets, loaded as the app loads them.
 */
@RunWith(AndroidJUnit4::class)
class RealPlaceListTest {
    @Test
    fun photosLandInTheCountryAndCityTheyWereTakenIn() {
        val expected =
            mapOf(
                "Weiße Wüste" to Place("EG", "EGY-1550", null),
                "Aqaba" to Place("JO", "JOR-849", 250_774),
                "Eilat" to Place("IL", "ISR-3053", 295_277),
                "Golf vor Aqaba" to Place("JO", "JOR-849", 250_774),
                "Golf, Israel näher als Jordanien" to Place("IL", "ISR-3053", 295_277),
                "Köln" to Place("DE", "DEU-1572", 2_886_242),
                "Berlin-Mitte" to Place("DE", "DEU-1599", 2_950_159),
                "Hamburg-Altona" to Place("DE", "DEU-1578", 2_911_298),
                "Mombasa, 2 km vor der Küste" to Place("KE", "KEN-1193", 186_301),
                "Santander" to Place("ES", "ESP-5813", 3_109_718),
                "Bournemouth" to Place("GB", "GBR-2050", 2_655_095),
                "Saint-Denis, Réunion" to Place("FR", "FRA-4601", 935_264),
                "Pointe-à-Pitre" to Place("FR", "FRA-4603", 3_578_599),
                "Longyearbyen" to Place("NO", "NOR-901", 2_729_907),
            )

        assertEquals(expected, POINTS.mapValues { (_, point) -> index.placeAt(point) })
    }

    // Northern Cyprus has no country code of its own in the borders: its photos stay in Cyprus.
    @Test
    fun northernCyprusIsCyprus() {
        assertEquals("CY", index.placeAt(LonLat(33.31729, 35.33634)).country)
    }

    // PR 14, device test of 0.0.18: photos in A Coruña showed up "Auf See".
    @Test
    fun aCorunaIsInSpain() {
        val places = listOf(LonLat(-8.4115, 43.3623), LonLat(-8.3960, 43.3680)).map(index::placeAt)

        assertEquals(places.toString(), listOf("ES", "ES"), places.map { it.country })
    }

    // PR 15, item 1, 5: a province shows by the name of the lists, German at home; no province is nameless.
    @Test
    fun everyProvinceHasItsName() {
        val provinces = POINTS.values.map { PlaceKey.Province(index.placeAt(it).province!!) }

        assertEquals("Nordrhein-Westfalen", index.name(PlaceKey.Province("DEU-1572")))
        assertEquals(emptyList<PlaceKey>(), provinces.filter { index.name(it).isNullOrBlank() })
        // A code the lists do not know (saved before they changed) gets no wrong name; a country is named by Android.
        assertEquals(null, index.name(PlaceKey.Province("XXX-0")))
        assertEquals(null, index.name(PlaceKey.Country("DE")))
    }

    // PR 15, item 1 (page rev 1798725363-7199), 8: a chosen city names "Wo?" and the goal by its name in the lists.
    @Test
    fun everyCityHasItsName() {
        val cities = POINTS.values.mapNotNull { index.placeAt(it).city }.map(PlaceKey::City)

        assertEquals("Köln", index.name(PlaceKey.City(2_886_242)))
        assertEquals(emptyList<PlaceKey>(), cities.filter { index.name(it).isNullOrBlank() })
        // A city the lists do not know (saved before they changed) gets no wrong name.
        assertEquals(null, index.name(PlaceKey.City(0)))
    }

    // PR 16, item 1 (page rev 1798851256-0da2), 1, 4 and 6: off the coast a photo lies in its sea, named in German;
    // the Atlantic north and south of the equator is one sea.
    @Test
    fun photosAtSeaLieInTheirSeaByItsGermanName() {
        val names = SEAS.mapValues { (_, point) -> index.placeAt(point).sea?.let { index.name(PlaceKey.Sea(it)) } }

        assertEquals(SEAS.keys.associateWith { it.substringBefore(",") }, names)
        val atlantic = SEAS.filterKeys { it.startsWith("Atlantischer") }.values.map(index::placeAt)
        assertEquals(1, atlantic.distinct().size)
    }

    private companion object {
        val SEAS =
            mapOf(
                "Karibisches Meer" to LonLat(-75.0, 15.0),
                "Atlantischer Ozean, Nord" to LonLat(-30.0, 45.0),
                "Atlantischer Ozean, Süd" to LonLat(-15.0, -30.0),
            )

        val POINTS =
            mapOf(
                "Weiße Wüste" to LonLat(28.12, 27.35),
                "Aqaba" to LonLat(35.00778, 29.52667),
                "Eilat" to LonLat(34.94821, 29.55805),
                "Golf vor Aqaba" to LonLat(34.98, 29.52),
                "Golf, Israel näher als Jordanien" to LonLat(34.96, 29.53),
                "Köln" to LonLat(6.95, 50.93333),
                "Berlin-Mitte" to LonLat(13.40, 52.52),
                "Hamburg-Altona" to LonLat(9.935, 53.55),
                "Mombasa, 2 km vor der Küste" to LonLat(39.66359, -4.05466),
                "Santander" to LonLat(-3.80493, 43.46589),
                "Bournemouth" to LonLat(-1.8795, 50.72048),
                "Saint-Denis, Réunion" to LonLat(55.4504, -20.88231),
                "Pointe-à-Pitre" to LonLat(-61.53459, 16.23638),
                "Longyearbyen" to LonLat(15.64689, 78.22334),
            )

        /** Read once: the lists are large and never change. */
        val index by lazy { ApplicationProvider.getApplicationContext<Context>().assets.placeIndex() }
    }
}
