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
 * Städte"). Any other point is [Place.NONE]. Distances are kilometres on the spot, so they hold far north as well.
 */
class PlaceIndex private constructor(
    private val provinces: List<Province>,
    private val citiesOf: Map<String, List<City>>,
) {
    fun placeAt(point: LonLat): Place {
        val province =
            provinces.firstOrNull { it.box.reaches(point, 0.0) && it.rings.holds(point) }
                ?: nearestCoast(point)
                ?: return Place.NONE
        return Place(province.country, province.code, nearestCity(province.code, point))
    }

    /** The province whose border is nearest to [point], up to [COAST_KM]; the first listed of equals. */
    private fun nearestCoast(point: LonLat): Province? =
        provinces
            .filter { it.box.reaches(point, COAST_KM) }
            .map { it to point.kmToBorderOf(it.rings) }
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
        val rings: List<List<LonLat>>,
    ) {
        val box = Box(rings.flatten())
    }

    private class City(
        val id: Long,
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

        /** Whether [point] lies in this box widened by [km] on every side. */
        fun reaches(
            point: LonLat,
            km: Double,
        ): Boolean {
            val northward = km / KM_PER_DEGREE
            val eastward = northward / cos(Math.toRadians(point.lat))
            return point.lat in south - northward..north + northward && point.lon in west - eastward..east + eastward
        }
    }

    companion object {
        const val COAST_KM = 3.0
        const val CITY_KM = 25.0

        /** Kilometres per degree of latitude, earth radius 6371 km. */
        private const val KM_PER_DEGREE = 111.195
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
        ): PlaceIndex =
            PlaceIndex(
                readProvinces(DataInputStream(BufferedInputStream(provinces))),
                readCities(DataInputStream(BufferedInputStream(cities))),
            )

        private fun readProvinces(input: DataInputStream): List<Province> {
            input.readVarint() // The format.
            return List(input.readVarint().toInt()) {
                val code = input.readUTF()
                val country = input.readUTF()
                input.readUTF() // The name, not shown yet.
                Province(code, country, List(input.readVarint().toInt()) { input.readRing() })
            }
        }

        private fun readCities(input: DataInputStream): Map<String, List<City>> {
            input.readVarint() // The format.
            val cities =
                List(input.readVarint().toInt()) {
                    val id = input.readVarint()
                    val province = input.readUTF()
                    input.readUTF() // The name, not shown yet.
                    province to City(id, LonLat(input.readVarint().degrees(), input.readVarint().degrees()))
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

        /** Kilometres from this point to [other], on a plane laid flat at this point's latitude. */
        private fun LonLat.kmTo(other: LonLat): Double =
            hypot((other.lon - lon) * cos(Math.toRadians(lat)), other.lat - lat) * KM_PER_DEGREE

        /** Kilometres from this point to the nearest edge of [rings], on the same plane as [kmTo]. */
        private fun LonLat.kmToBorderOf(rings: List<List<LonLat>>): Double {
            val eastward = cos(Math.toRadians(lat))
            val flat = rings.map { ring -> ring.map { LonLat((it.lon - lon) * eastward, it.lat - lat) } }
            return flat.borderDistanceTo(LonLat(0.0, 0.0)) * KM_PER_DEGREE
        }
    }
}
