package io.github.buwe.trashure.places

/** The names of the places from the place lists, as they ship with the app. */
fun interface PlaceNames {
    /** The name of [key] from the place lists; null for a place they do not name (a country, "Auf See"). */
    fun name(key: PlaceKey): String?
}
