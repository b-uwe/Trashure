package io.github.buwe.trashure.places

/**
 * Where a photo was taken, as far as the place lists tell: its [country] (ISO 3166-1 alpha-2), [province]
 * (Natural Earth adm1 code) and [city] (GeoNames id), each null if unknown; or [sea] (Natural Earth ne_id), then none
 * of them.
 * Coordinates are never kept.
 */
data class Place(
    val country: String? = null,
    val province: String? = null,
    val city: Long? = null,
    val sea: Long? = null,
) {
    companion object {
        /** A photo without location ("Ohne Ortsangabe"). */
        val NONE = Place()
    }
}

/** One place a goal can be restricted to: a country takes all of its provinces, a province all of its cities. */
sealed interface PlaceKey {
    fun matches(place: Place): Boolean

    /** The key as text, read back by [of]; the codes of the place lists hold no tab, line break, comma, ">" or ";". */
    val text: String

    /** A place that holds places one level below it: a country its provinces, a province its cities. */
    sealed interface Area : PlaceKey {
        /** The place one level below this one that [place] lies in; null for a place outside this one. */
        fun below(place: Place): PlaceKey?
    }

    data class Country(
        val iso2: String,
    ) : Area {
        override fun matches(place: Place): Boolean = place.country == iso2

        override fun below(place: Place): PlaceKey? = place.province?.takeIf { matches(place) }?.let(::Province)

        override val text get() = COUNTRY + iso2
    }

    data class Province(
        val code: String,
    ) : Area {
        override fun matches(place: Place): Boolean = place.province == code

        /** The city of [place], or "Außerhalb der Städte" here for a place far from every city. */
        override fun below(place: Place): PlaceKey? =
            if (matches(place)) place.city?.let(::City) ?: OutsideCities(code) else null

        override val text get() = PROVINCE + code
    }

    data class City(
        val id: Long,
    ) : PlaceKey {
        override fun matches(place: Place): Boolean = place.city == id

        override val text get() = CITY + id
    }

    /** "Außerhalb von Städten" in the province [code]: its photos taken far from every city. */
    data class OutsideCities(
        val code: String,
    ) : PlaceKey {
        override fun matches(place: Place): Boolean = place.province == code && place.city == null

        override val text get() = OUTSIDE_CITIES + code
    }

    /** A sea or ocean ("Karibisches Meer"): the photos taken there, more than 3 km off every coast. */
    data class Sea(
        val id: Long,
    ) : PlaceKey {
        override fun matches(place: Place): Boolean = place.sea == id

        override val text get() = SEA + id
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
        private const val OUTSIDE_CITIES = "O:"
        private const val SEA = "M:"
        private const val NO_LOCATION = "NONE"

        /** The key of [text]; throws [IllegalArgumentException] for a text no key gives. */
        fun of(text: String): PlaceKey =
            when {
                text == NO_LOCATION -> NoLocation
                text.startsWith(COUNTRY) -> Country(text.removePrefix(COUNTRY))
                text.startsWith(PROVINCE) -> Province(text.removePrefix(PROVINCE))
                text.startsWith(OUTSIDE_CITIES) -> OutsideCities(text.removePrefix(OUTSIDE_CITIES))
                text.startsWith(SEA) -> Sea(text.removePrefix(SEA).toLong())
                // No other kind: the id of "S:id", or a NumberFormatException for anything else.
                else -> City(text.substringAfter(CITY, missingDelimiterValue = "").toLong())
            }
    }
}

/** Whether [key], the place of a photo taken at [place], lies inside this area, on any level below it. */
fun PlaceKey.Area.holds(
    key: PlaceKey,
    place: Place,
): Boolean = generateSequence(below(place)) { (it as? PlaceKey.Area)?.below(place) }.any { it == key }
