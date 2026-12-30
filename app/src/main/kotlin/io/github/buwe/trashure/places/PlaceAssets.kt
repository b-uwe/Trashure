package io.github.buwe.trashure.places

import android.content.res.AssetManager

/** The provinces and cities the app ships with, out of its assets. */
fun AssetManager.placeIndex(): PlaceIndex =
    open("places/provinces.bin").use { provinces ->
        open("places/cities.bin").use { cities -> PlaceIndex.load(provinces, cities) }
    }
