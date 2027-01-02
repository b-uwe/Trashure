/*
 * The place lists' writer: run by the generator in buildSrc, which compiles this folder, and by the app's unit tests,
 * which write their lists with it. Never part of the app itself.
 */
package io.github.buwe.trashure.places

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream

/** A city as the generator reads it from the GeoNames dump; [id] is the GeoNames id. */
data class SourceCity(
    val id: Long,
    val name: String,
    val countryIso2: String,
    val admin1Code: String,
    val position: LonLat,
)

/**
 * A province from Natural Earth; [code] is its adm1 code, [countryIso2] its country, [gnA1Code] its GeoNames
 * admin-1 code ("EG.15"). [rings] follow the even-odd rule: a ring inside another is a hole.
 */
data class SourceProvince(
    val code: String,
    val gnA1Code: String,
    val name: String,
    val countryIso2: String,
    val rings: List<List<LonLat>>,
)

/**
 * A sea from Natural Earth's marine areas; [id] is its ne_id, [name] its German name, empty if it has none.
 * [rings] follow the even-odd rule like a province's.
 */
data class SourceSea(
    val id: Long,
    val name: String,
    val rings: List<List<LonLat>>,
)

/**
 * Turns the GeoNames and Natural Earth dumps into the compact place lists of the app.
 *
 * Both lists are written sorted by their source ids, so the same sources always give the same bytes.
 * Coordinates are stored as whole thousandths of a degree (about 110 m), ring points as differences to the
 * point before, all as zigzag varints.
 */
object PlaceAssets {
    /** Format of both lists, written first; the app's reader ships in the same APK and does not check it. */
    const val FORMAT = 1

    /** Thousandths of a degree per degree. */
    const val STEPS_PER_DEGREE = 1_000.0

    /** Douglas-Peucker simplification of [ring] with [toleranceDegrees]. */
    fun simplify(
        ring: List<LonLat>,
        toleranceDegrees: Double,
    ): List<LonLat> {
        if (ring.size <= 2) return ring
        val keep = BooleanArray(ring.size)
        keep[0] = true
        keep[ring.lastIndex] = true
        val spans = ArrayDeque(listOf(0 to ring.lastIndex))
        while (spans.isNotEmpty()) {
            val (first, last) = spans.removeLast()
            val farthest = (first + 1 until last).maxByOrNull { ring[it].distanceTo(ring[first], ring[last]) }
            if (farthest != null && ring[farthest].distanceTo(ring[first], ring[last]) > toleranceDegrees) {
                keep[farthest] = true
                spans.addLast(first to farthest)
                spans.addLast(farthest to last)
            }
        }
        return ring.filterIndexed { index, _ -> keep[index] }
    }

    /**
     * Province code each city belongs to, keyed by GeoNames id, always within the city's own country: the
     * province whose (simplified) border holds the city, else the one whose [SourceProvince.gnA1Code] matches its
     * admin-1 code, else the one whose border is nearest in kilometres. A city whose country has no province is
     * missing.
     */
    fun assignCities(
        cities: List<SourceCity>,
        provinces: List<SourceProvince>,
    ): Map<Long, String> {
        val byCountry = provinces.sortedBy { it.code }.groupBy { it.countryIso2 }
        return cities
            .mapNotNull { city ->
                val candidates = byCountry[city.countryIso2].orEmpty()
                val province =
                    candidates.firstOrNull { it.rings.holds(city.position) }
                        ?: candidates.firstOrNull { it.gnA1Code == "${city.countryIso2}.${city.admin1Code}" }
                        ?: candidates.minByOrNull { it.rings.kmToBorder(city.position) }
                province?.let { city.id to it.code }
            }.toMap()
    }

    /**
     * The seas as the app lists them: one per German name, the parts of the same name (North and South Atlantic)
     * joined under the smallest id; parts without a name are left out, their photos go to the nearest sea.
     */
    fun joinSeas(seas: List<SourceSea>): List<SourceSea> =
        seas
            .filter { it.name.isNotEmpty() }
            .groupBy { it.name }
            .map { (name, parts) -> SourceSea(parts.minOf { it.id }, name, parts.flatMap { it.rings }) }

    /** The sea list as bytes, sorted by id, deterministic. */
    fun encodeSeas(seas: List<SourceSea>): ByteArray =
        encode { out ->
            val sorted = seas.sortedBy { it.id }
            out.writeVarint(sorted.size.toLong())
            sorted.forEach { sea ->
                out.writeVarint(sea.id)
                out.writeUTF(sea.name)
                out.writeVarint(sea.rings.size.toLong())
                sea.rings.forEach { ring -> out.writeRing(ring) }
            }
        }

    /** The province list as bytes, sorted by code, deterministic. */
    fun encodeProvinces(provinces: List<SourceProvince>): ByteArray =
        encode { out ->
            val sorted = provinces.sortedBy { it.code }
            out.writeVarint(sorted.size.toLong())
            sorted.forEach { province ->
                out.writeUTF(province.code)
                out.writeUTF(province.countryIso2)
                out.writeUTF(province.name)
                out.writeVarint(province.rings.size.toLong())
                province.rings.forEach { ring -> out.writeRing(ring) }
            }
        }

    /** The city list as bytes, sorted by GeoNames id, deterministic. Cities without a province are left out. */
    fun encodeCities(
        cities: List<SourceCity>,
        provinceOf: Map<Long, String>,
    ): ByteArray =
        encode { out ->
            val placed = cities.filter { it.id in provinceOf }.sortedBy { it.id }
            out.writeVarint(placed.size.toLong())
            placed.forEach { city ->
                out.writeVarint(city.id)
                out.writeUTF(provinceOf.getValue(city.id))
                out.writeUTF(city.name)
                out.writeVarint(city.position.lon.steps())
                out.writeVarint(city.position.lat.steps())
            }
        }

    private fun encode(body: (DataOutputStream) -> Unit): ByteArray {
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use { out ->
            out.writeVarint(FORMAT.toLong())
            body(out)
        }
        return bytes.toByteArray()
    }

    private fun DataOutputStream.writeRing(ring: List<LonLat>) {
        writeVarint(ring.size.toLong())
        var lon = 0L
        var lat = 0L
        ring.forEach { point ->
            writeVarint(point.lon.steps() - lon)
            writeVarint(point.lat.steps() - lat)
            lon = point.lon.steps()
            lat = point.lat.steps()
        }
    }

    private fun Double.steps(): Long = Math.round(this * STEPS_PER_DEGREE)
}
