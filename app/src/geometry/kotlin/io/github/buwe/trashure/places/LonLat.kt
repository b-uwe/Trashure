// Shared with the place generator in buildSrc: see PlaceGeometry.kt.
package io.github.buwe.trashure.places

/** A point in degrees: [lon] east, [lat] north. */
data class LonLat(
    val lon: Double,
    val lat: Double,
)
