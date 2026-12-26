package io.github.buwe.trashure.photos

import android.net.Uri

/** The photos of one sorting round, in the order they are shown. */
data class Round(
    val photos: List<Uri>,
)

/** How many photos the first round holds: few enough to learn the gestures without fatigue. */
const val FIRST_ROUND_SIZE = 10

/** The first round starts with the newest photos, as the library already delivers them newest first. */
fun firstRound(photos: List<Uri>): Round = Round(photos.take(FIRST_ROUND_SIZE))
