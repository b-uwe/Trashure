package io.github.buwe.trashure.places

/**
 * Where a photo was taken, as far as the place lists tell: its [country] (ISO 3166-1 alpha-2), [province]
 * (Natural Earth adm1 code) and [city] (GeoNames id), each null if unknown; or [atSea], then none of them.
 * Coordinates are never kept.
 */
data class Place(
    val country: String? = null,
    val province: String? = null,
    val city: Long? = null,
    val atSea: Boolean = false,
) {
    companion object {
        /** A photo without location ("Ohne Ortsangabe"). */
        val NONE = Place()

        /** A photo taken outside every province and its coast ("Auf See"). */
        val AT_SEA = Place(atSea = true)
    }
}

/** One place a goal can be restricted to: a country takes all of its provinces, a province all of its cities. */
sealed interface PlaceKey {
    fun matches(place: Place): Boolean

    /** The key as text, read back by [of]; the codes of the place lists hold no tab or line break. */
    val text: String

    data class Country(
        val iso2: String,
    ) : PlaceKey {
        override fun matches(place: Place): Boolean = place.country == iso2

        override val text get() = COUNTRY + iso2
    }

    data class Province(
        val code: String,
    ) : PlaceKey {
        override fun matches(place: Place): Boolean = place.province == code

        override val text get() = PROVINCE + code
    }

    data class City(
        val id: Long,
    ) : PlaceKey {
        override fun matches(place: Place): Boolean = place.city == id

        override val text get() = CITY + id
    }

    /** "Auf See": the photos taken outside every province and its coast. */
    data object AtSea : PlaceKey {
        override fun matches(place: Place): Boolean = place.atSea

        override val text get() = AT_SEA
    }

    /** "Ohne Ortsangabe": the photos without any location. */
    data object NoLocation : PlaceKey {
        override fun matches(place: Place): Boolean = place == Place.NONE

        override val text get() = NO_LOCATION
    }

    companion object {
        private const val COUNTRY = "C:"
        private const val PROVINCE = "P:"
        private const val CITY = "S:"
        private const val AT_SEA = "SEA"
        private const val NO_LOCATION = "NONE"

        /** The key of [text]; throws [IllegalArgumentException] for a text no key gives. */
        fun of(text: String): PlaceKey =
            when {
                text == AT_SEA -> AtSea
                text == NO_LOCATION -> NoLocation
                text.startsWith(COUNTRY) -> Country(text.removePrefix(COUNTRY))
                text.startsWith(PROVINCE) -> Province(text.removePrefix(PROVINCE))
                // No other kind: the id of "S:id", or a NumberFormatException for anything else.
                else -> City(text.substringAfter(CITY, missingDelimiterValue = "").toLong())
            }
    }
}
