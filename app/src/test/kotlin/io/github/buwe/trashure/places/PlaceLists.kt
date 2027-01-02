package io.github.buwe.trashure.places

import java.io.InputStream

/** A province as the test writes it: [rings] in the even-odd rule, as the generator writes them. */
internal class TestProvince(
    val code: String,
    val country: String,
    vararg val rings: List<LonLat>,
    val name: String = "",
)

/** A city as the test writes it, in [province]. */
internal class TestCity(
    val id: Long,
    val province: String,
    val at: LonLat,
    val name: String = "City $id",
)

/** A sea as the test writes it: [rings] in the even-odd rule, named as the app shows it. */
internal class TestSea(
    val id: Long,
    vararg val rings: List<LonLat>,
    val name: String = "Sea $id",
)

/** The province list, written by the place generator itself. */
internal fun provinceList(vararg provinces: TestProvince): InputStream =
    PlaceAssets
        .encodeProvinces(
            provinces.map { province ->
                SourceProvince(province.code, "", province.name, province.country, province.rings.toList())
            },
        ).inputStream()

/** The city list, written by the place generator itself. */
internal fun cityList(vararg cities: TestCity): InputStream =
    PlaceAssets
        .encodeCities(
            cities.map { city -> SourceCity(city.id, city.name, "", "", city.at) },
            cities.associate { city -> city.id to city.province },
        ).inputStream()

/** The sea list, written by the place generator itself. */
internal fun seaList(vararg seas: TestSea): InputStream =
    PlaceAssets.encodeSeas(seas.map { sea -> SourceSea(sea.id, sea.name, sea.rings.toList()) }).inputStream()

/** The square ring from ([west], [south]) to ([east], [north]), closed. */
internal fun square(
    west: Double,
    south: Double,
    east: Double,
    north: Double,
) = listOf(LonLat(west, south), LonLat(east, south), LonLat(east, north), LonLat(west, north), LonLat(west, south))
