package io.github.buwe.trashure.places

import android.content.res.AssetManager

/** The provinces, cities and seas the app ships with, out of its assets. */
fun AssetManager.placeIndex(): PlaceIndex =
    open("places/provinces.bin").use { provinces ->
        open("places/cities.bin").use { cities ->
            open("places/seas.bin").use { seas -> PlaceIndex.load(provinces, cities, seas) }
        }
    }
