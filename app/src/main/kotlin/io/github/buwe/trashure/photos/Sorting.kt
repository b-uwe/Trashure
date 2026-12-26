package io.github.buwe.trashure.photos

import android.net.Uri

/**
 * What the user decided for one photo, with the photo's [dateModified] and [size] at that moment, so a later
 * step can tell whether the photo was changed after it was sorted.
 */
data class Decided(
    val decision: Decision,
    val dateModified: Long,
    val size: Long,
)

/**
 * Everything the app keeps on the device: the [round] in progress (or null between rounds), and every
 * decision ever made in [decided], which outlives its round.
 */
data class Sorting(
    val round: Round?,
    val decided: Map<Uri, Decided>,
) {
    /** Records [decision] for the photo [shown] in the round and among all decisions, as [Round.decide] allows. */
    fun decide(
        shown: Uri,
        decision: Decision,
    ): Sorting {
        val photo = round?.current?.takeIf { it.uri == shown } ?: return this
        return Sorting(
            round = round.decide(shown, decision),
            decided = decided + (photo.uri to Decided(decision, photo.dateModified, photo.size)),
        )
    }

    /** As it goes on after a restart: a round restored as finished means the start screen. */
    fun restored(): Sorting = copy(round = round?.takeIf { it.current != null })

    companion object {
        /** Nothing sorted yet. */
        val EMPTY = Sorting(round = null, decided = emptyMap())
    }
}

/** Keeps the [Sorting] on the device, so it survives the app being ended and the phone being restarted. */
interface SortingStore {
    /** What was saved last, or [Sorting.EMPTY] if nothing readable was saved. */
    fun load(): Sorting

    /** Replaces what was saved; throws [java.io.IOException] if it cannot, e.g. on a full phone. */
    fun save(sorting: Sorting)
}
