package io.github.buwe.trashure.places

/**
 * Where a photo was taken, as far as the place lists tell: its [country] (ISO 3166-1 alpha-2), [province]
 * (Natural Earth adm1 code) and [city] (GeoNames id), each null if unknown. Coordinates are never kept.
 */
data class Place(
    val country: String? = null,
    val province: String? = null,
    val city: Long? = null,
) {
    companion object {
        /** A photo without location, or one outside every province and its coast. */
        val NONE = Place()
    }
}

/** One place a goal can be restricted to: a country takes all of its provinces, a province all of its cities. */
sealed interface PlaceKey {
    fun matches(place: Place): Boolean

    data class Country(
        val iso2: String,
    ) : PlaceKey {
        override fun matches(place: Place): Boolean = place.country == iso2
    }

    data class Province(
        val code: String,
    ) : PlaceKey {
        override fun matches(place: Place): Boolean = place.province == code
    }

    data class City(
        val id: Long,
    ) : PlaceKey {
        override fun matches(place: Place): Boolean = place.city == id
    }
}
