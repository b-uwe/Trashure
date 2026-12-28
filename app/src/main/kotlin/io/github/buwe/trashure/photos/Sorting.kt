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
 * Everything the app keeps on the device: the [round] in progress (or null between rounds), every decision ever
 * made in [decided], which outlives its round, and the photos [asked] for in Android's bin dialog until it answers,
 * so the answer still counts them when the app was ended meanwhile. A [paused] round waits behind the start screen
 * until the next start continues it. The [goal] chosen for the next rounds stays until the user removes it.
 */
data class Sorting(
    val round: Round?,
    val decided: Map<Uri, Decided>,
    val asked: List<Uri> = emptyList(),
    val paused: Boolean = false,
    val goal: Goal? = null,
) {
    /** The round on screen: none while [paused]. */
    val shown: Round?
        get() = round.takeUnless { paused }

    /** Records [decision] for the photo [shown] in the round and among all decisions, as [Round.decide] allows. */
    fun decide(
        shown: Uri,
        decision: Decision,
    ): Sorting {
        val photo = round?.current?.takeIf { it.uri == shown } ?: return this
        return copy(
            round = round.decide(shown, decision),
            decided = decided + (photo.uri to Decided(decision, photo.dateModified, photo.size)),
        )
    }

    /**
     * Takes back the round's last decision as [Round.undo] does, and among all decisions: the photo is open
     * again, as if never decided.
     */
    fun undo(): Sorting {
        val photo = round?.lastDecided ?: return this
        return copy(round = round.undo(), decided = decided - photo.uri)
    }

    /** A tile tapped on "Runde geschafft", as [Round.toggleLater] allows; the decision changes in both places. */
    fun toggleLater(tile: Uri): Sorting {
        val toggled = round?.toggleLater(tile)
        if (toggled == null || toggled == round) return this
        val photo = toggled.onBoard.first { it.uri == tile }
        val decision = toggled.decisions.getValue(tile)
        return copy(
            round = toggled,
            decided = decided + (tile to Decided(decision, photo.dateModified, photo.size)),
        )
    }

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
