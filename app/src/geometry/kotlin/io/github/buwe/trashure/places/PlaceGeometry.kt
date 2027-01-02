/*
 * Pure geometry shared by the app and the place generator in buildSrc, which compiles this folder as well:
 * plain Kotlin only, no Android, nothing else in this folder.
 */
package io.github.buwe.trashure.places

import kotlin.math.cos
import kotlin.math.hypot

/** Kilometres per degree of latitude, earth radius 6371 km. */
const val KM_PER_DEGREE = 111.195

/** Distance in degrees from this point to the segment [start]–[end]; to [start] if the segment is a point. */
fun LonLat.distanceTo(
    start: LonLat,
    end: LonLat,
): Double {
    val dLon = end.lon - start.lon
    val dLat = end.lat - start.lat
    val lengthSquared = dLon * dLon + dLat * dLat
    val along =
        if (lengthSquared == 0.0) {
            0.0
        } else {
            (((lon - start.lon) * dLon + (lat - start.lat) * dLat) / lengthSquared).coerceIn(0.0, 1.0)
        }
    return hypot(lon - (start.lon + along * dLon), lat - (start.lat + along * dLat))
}

/** Even-odd rule over all rings together: a ring inside another is a hole, one beside it an island. */
fun List<List<LonLat>>.holds(point: LonLat): Boolean = sumOf { ring -> ring.crossingsLeftOf(point) } % 2 == 1

/** Shortest distance in degrees from [point] to any edge of these rings; every list holds rings of 4 points or more. */
private fun List<List<LonLat>>.borderDistanceTo(point: LonLat): Double =
    flatMap { ring -> ring.zipWithNext() }.map { (a, b) -> point.distanceTo(a, b) }.min()

/**
 * Kilometres from [point] to the nearest edge of these rings, on a plane laid flat at [point]'s latitude: a degree of
 * longitude shrinks with cos(latitude), so near the poles it is far less than a degree of latitude; across the date
 * line a point at 179.99° lies next to one at -179.99°.
 */
fun List<List<LonLat>>.kmToBorder(point: LonLat): Double {
    val eastward = cos(Math.toRadians(point.lat))
    val flat = map { ring -> ring.map { LonLat(lonDegreesTo(it.lon, point.lon) * eastward, it.lat - point.lat) } }
    return flat.borderDistanceTo(LonLat(0.0, 0.0)) * KM_PER_DEGREE
}

/** Degrees east from [from] to [lon] the short way round, -180 to 180: across the date line, not around the earth. */
fun lonDegreesTo(
    lon: Double,
    from: Double,
): Double = Math.IEEEremainder(lon - from, FULL_TURN)

private const val FULL_TURN = 360.0

private fun List<LonLat>.crossingsLeftOf(point: LonLat): Int =
    zipWithNext().count { (a, b) ->
        (a.lat > point.lat) != (b.lat > point.lat) &&
            point.lon < a.lon + (point.lat - a.lat) * (b.lon - a.lon) / (b.lat - a.lat)
    }
