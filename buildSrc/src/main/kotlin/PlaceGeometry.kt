import java.io.DataOutputStream
import kotlin.math.hypot

/** Distance in degrees from this point to the segment [start]–[end]; to [start] if the segment is a point. */
internal fun LonLat.distanceTo(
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
internal fun List<List<LonLat>>.holds(point: LonLat): Boolean = sumOf { ring -> ring.crossingsLeftOf(point) } % 2 == 1

/** Shortest distance in degrees from [point] to any edge of these rings. */
internal fun List<List<LonLat>>.borderDistanceTo(point: LonLat): Double =
    minOfOrNull { ring -> ring.zipWithNext().minOfOrNull { (a, b) -> point.distanceTo(a, b) } ?: Double.MAX_VALUE }
        ?: Double.MAX_VALUE

private fun List<LonLat>.crossingsLeftOf(point: LonLat): Int =
    zipWithNext().count { (a, b) ->
        (a.lat > point.lat) != (b.lat > point.lat) &&
            point.lon < a.lon + (point.lat - a.lat) * (b.lon - a.lon) / (b.lat - a.lat)
    }

/** Writes [value] zigzag-encoded as a varint: small numbers of either sign take one byte. */
internal fun DataOutputStream.writeVarint(value: Long) {
    var rest = (value shl 1) xor (value shr Long.SIZE_BITS - 1)
    while (rest and LOW_BITS.inv() != 0L) {
        writeByte(((rest and LOW_BITS) or MORE).toInt())
        rest = rest ushr BITS_PER_BYTE
    }
    writeByte(rest.toInt())
}

private const val BITS_PER_BYTE = 7
private const val LOW_BITS = 0x7FL
private const val MORE = 0x80L
