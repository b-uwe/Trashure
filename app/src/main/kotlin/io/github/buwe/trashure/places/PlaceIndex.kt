package io.github.buwe.trashure.places

import java.io.BufferedInputStream
import java.io.DataInputStream
import java.io.InputStream
import kotlin.math.cos
import kotlin.math.hypot

/**
 * The place lists of the app (assets/places) in memory: tells the [Place] of a point. A point inside a province's
 * border gets that province and its country; one outside every border gets the province of the nearest border up
 * to [COAST_KM] away. Its city is the nearest one of that province up to [CITY_KM] away, else none ("Außerhalb der
 * Städte"). Any other point lies in the sea whose border holds it, else in the nearest sea. Distances are kilometres on
 * the spot, so they hold far north as well, and reach across the date line.
 */
class PlaceIndex private constructor(
    private val provinces: List<Province>,
    private val citiesOf: Map<String, List<City>>,
    private val seas: List<Sea>,
) : PlaceNames {
    private val provinceNames = provinces.associate { it.code to it.name }
    private val cityNames = citiesOf.values.flatten().associate { it.id to it.name }
    private val seaNames = seas.associate { it.id to it.name }

    /**
     * The name of a province or city as the lists give it: a province's English or in the language of its country,
     * a city's main name in GeoNames, a sea's German name; null for any other place and one the lists do not know.
     */
    override fun name(key: PlaceKey): String? =
        when (key) {
            is PlaceKey.Province -> provinceNames[key.code]
            is PlaceKey.City -> cityNames[key.id]
            is PlaceKey.Sea -> seaNames[key.id]
            else -> null
        }

    fun placeAt(point: LonLat): Place {
        val province =
            provinces.firstOrNull { it.box.reaches(point, 0.0) && it.rings.holds(point) }
                ?: nearestCoast(point)
                ?: return Place(sea = seaAt(point).id)
        return Place(province.country, province.code, nearestCity(province.code, point))
    }

    /** The sea whose border holds [point], else the nearest; the lists always hold seas. */
    private fun seaAt(point: LonLat): Sea =
        seas.firstOrNull { it.box.reaches(point, 0.0) && it.rings.holds(point) }
            ?: seas.minBy { it.rings.kmToBorder(point) }

    /** The province whose border is nearest to [point], up to [COAST_KM]; the first listed of equals. */
    private fun nearestCoast(point: LonLat): Province? =
        provinces
            .filter { it.box.reaches(point, COAST_KM) }
            .map { it to it.rings.kmToBorder(point) }
            .filter { (_, km) -> km <= COAST_KM }
            .minByOrNull { (_, km) -> km }
            ?.first

    private fun nearestCity(
        province: String,
        point: LonLat,
    ): Long? =
        citiesOf[province]
            .orEmpty()
            .map { it.id to point.kmTo(it.at) }
            .filter { (_, km) -> km <= CITY_KM }
            .minByOrNull { (_, km) -> km }
            ?.first

    private class Province(
        val code: String,
        val country: String,
        val name: String,
        val rings: List<List<LonLat>>,
    ) {
        val box = Box(rings.flatten())
    }

    private class Sea(
        val id: Long,
        val name: String,
        val rings: List<List<LonLat>>,
    ) {
        val box = Box(rings.flatten())
    }

    private class City(
        val id: Long,
        val name: String,
        val at: LonLat,
    )

    /** The smallest box around [points], to skip far provinces before their rings are looked at. */
    private class Box(
        points: List<LonLat>,
    ) {
        private val west = points.map { it.lon }.min()
        private val east = points.map { it.lon }.max()
        private val south = points.map { it.lat }.min()
        private val north = points.map { it.lat }.max()

        /** Whether [point] lies in this box widened by [km] on every side, also across the date line. */
        fun reaches(
            point: LonLat,
            km: Double,
        ): Boolean {
            val northward = km / KM_PER_DEGREE
            val eastward = northward / cos(Math.toRadians(point.lat))
            val lons = west - eastward..east + eastward
            return point.lat in south - northward..north + northward &&
                TURNS.any { turn -> point.lon + turn in lons }
        }
    }

    companion object {
        const val COAST_KM = 3.0
        const val CITY_KM = 25.0

        /** The same longitude one turn west, as is, and one turn east. */
        private val TURNS = listOf(-360.0, 0.0, 360.0)
        private const val STEPS_PER_DEGREE = 1_000.0
        private const val BITS_PER_BYTE = 7
        private const val LOW_BITS = 0x7F
        private const val MORE = 0x80

        /**
         * Reads the lists as the place generator in buildSrc writes them (see its README in assets/places). Both
         * ship in the same APK as this reader, so their format is always the one read here.
         */
        fun load(
            provinces: InputStream,
            cities: InputStream,
            seas: InputStream,
        ): PlaceIndex =
            PlaceIndex(
                readProvinces(DataInputStream(BufferedInputStream(provinces))),
                readCities(DataInputStream(BufferedInputStream(cities))),
                readSeas(DataInputStream(BufferedInputStream(seas))),
            )

        private fun readSeas(input: DataInputStream): List<Sea> {
            input.readVarint() // The format.
            return List(input.readVarint().toInt()) {
                val id = input.readVarint()
                val name = input.readUTF()
                Sea(id, name, List(input.readVarint().toInt()) { input.readRing() })
            }
        }

        private fun readProvinces(input: DataInputStream): List<Province> {
            input.readVarint() // The format.
            return List(input.readVarint().toInt()) {
                val code = input.readUTF()
                val country = input.readUTF()
                val name = input.readUTF()
                Province(code, country, name, List(input.readVarint().toInt()) { input.readRing() })
            }
        }

        private fun readCities(input: DataInputStream): Map<String, List<City>> {
            input.readVarint() // The format.
            val cities =
                List(input.readVarint().toInt()) {
                    val id = input.readVarint()
                    val province = input.readUTF()
                    val name = input.readUTF()
                    province to City(id, name, LonLat(input.readVarint().degrees(), input.readVarint().degrees()))
                }
            return cities.groupBy({ it.first }, { it.second })
        }

        /** A ring: each point's steps as the difference to the one before, starting from 0. */
        private fun DataInputStream.readRing(): List<LonLat> {
            var lon = 0L
            var lat = 0L
            return List(readVarint().toInt()) {
                lon += readVarint()
                lat += readVarint()
                LonLat(lon.degrees(), lat.degrees())
            }
        }

        private fun Long.degrees(): Double = this / STEPS_PER_DEGREE

        /** A zigzag varint, as the generator writes it. */
        private fun DataInputStream.readVarint(): Long {
            var raw = 0L
            var shift = 0
            do {
                val byte = readUnsignedByte()
                raw = raw or ((byte and LOW_BITS).toLong() shl shift)
                shift += BITS_PER_BYTE
            } while (byte and MORE != 0)
            return (raw ushr 1) xor -(raw and 1)
        }

        /** Kilometres from this point to [other], on the same plane as [kmToBorder]. */
        private fun LonLat.kmTo(other: LonLat): Double =
            hypot(lonDegreesTo(other.lon, lon) * cos(Math.toRadians(lat)), other.lat - lat) * KM_PER_DEGREE
    }
}
