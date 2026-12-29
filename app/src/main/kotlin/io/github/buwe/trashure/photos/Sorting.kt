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
 * A goal on "Meine Ziele": [done] holds its photos decided as Trash or Treasure in its own rounds since it was
 * saved, kept even once they are in the bin.
 */
data class SavedGoal(
    val goal: Goal,
    val done: Set<Uri> = emptySet(),
)

/**
 * Everything the app keeps on the device: the [round] in progress (or null between rounds), every decision ever
 * made in [decided], which outlives its round, and the photos [asked] for in Android's bin dialog until it answers,
 * so the answer still counts them when the app was ended meanwhile. A [paused] round waits behind the start screen
 * until the next start continues it. The [goals] stay in the order saved until the user removes them; [chosen] is
 * the index of the goal tapped last, [roundGoal] the goal of the round started or continued last, if any: the one
 * "Ziel geschafft!" may cheer.
 */
data class Sorting(
    val round: Round?,
    val decided: Map<Uri, Decided>,
    val asked: List<Uri> = emptyList(),
    val paused: Boolean = false,
    val goals: List<SavedGoal> = emptyList(),
    val chosen: Int = 0,
    val roundGoal: Goal? = null,
) {
    /** The round on screen: none while [paused]. */
    val shown: Round?
        get() = round.takeUnless { paused }

    /** The round waiting behind the start screen: none unless [paused]. */
    val pausedRound: Round?
        get() = round.takeIf { paused }

    /** Records [decision] for the photo [shown] in the round and among all decisions, as [Round.decide] allows. */
    fun decide(
        shown: Uri,
        decision: Decision,
    ): Sorting {
        val photo = round?.current?.takeIf { it.uri == shown } ?: return this
        return copy(
            round = round.decide(shown, decision),
            decided = decided + (photo.uri to Decided(decision, photo.dateModified, photo.size)),
            // Only the goal the round counts for counts it, though the photo may lie in other goals too.
            goals = if (decision in SETTLED) countedForRound(round, photo) { it + photo.uri } else goals,
        )
    }

    /**
     * Takes back the round's last decision as [Round.undo] does, and among all decisions: the photo is open
     * again, as if never decided, so no goal counts it any more, whichever goal its decision counted for.
     */
    fun undo(): Sorting {
        val photo = round?.lastDecided ?: return this
        return copy(
            round = round.undo(),
            decided = decided - photo.uri,
            goals = goals.map { it.copy(done = it.done - photo.uri) },
        )
    }

    /**
     * A tile tapped on "Runde geschafft", as [Round.toggleLater] allows; the decision changes in both places.
     * [SavedGoal.done] stays: a photo turned into Später is open again, and [goalProgress] counts no open photo.
     */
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

    /**
     * "x von y" of each of the [goals], in their order: x the photos of its [SavedGoal.done] not open again, those
     * in the bin included, y those plus the goal's photos still open among [photos].
     */
    fun goalProgress(photos: List<Photo>): List<GoalProgress> = goals.map { it.goal.progress(it.done, photos, decided) }

    /**
     * The index of the goal the next round follows: the one [chosen] while it holds photos still open, else the
     * topmost that does; null once every goal is through, then the next photos come in order.
     */
    fun activeGoal(photos: List<Photo>): Int? {
        val open = goalProgress(photos).map { !it.finished }
        // [chosen] is never negative (the store reads no file with one), and lies beyond the goals only while there is
        // none.
        return if (chosen < open.size && open[chosen]) chosen else open.indexOf(true).takeIf { it >= 0 }
    }

    /**
     * The index of the goal "Ziel geschafft!" names: the [roundGoal] once through by its own round, until the next
     * round starts; null for no such card. Any other goal through gets its tick without one, and so does the
     * [roundGoal] while a photo of its round is not Trash or Treasure: then only the gallery took photos away.
     */
    fun cheer(photos: List<Photo>): Int? {
        if (!roundSettled) return null
        val progress = goalProgress(photos)
        return goals.indices.firstOrNull { goals[it].goal == roundGoal && progress[it].finished }
    }

    /**
     * The round over, every decision kept: its goal stays the one to cheer only if the round settled all its photos
     * of the goal; one left Später means the goal was not through by the round, whatever the gallery does later.
     */
    fun ended(): Sorting = copy(round = null, roundGoal = roundGoal.takeIf { roundSettled })

    /**
     * The round going on with only the [photos] still there, as [Round.continuedWith]. A round the gallery alone
     * ended was not settled by its own decisions: its goal, through or not, is not one to cheer.
     */
    fun continuedWith(photos: List<Photo>): Sorting {
        val going = round?.continuedWith(photos)
        return copy(round = going, roundGoal = roundGoal.takeIf { going != null || round == null })
    }

    /**
     * True without a round, or if every tile of the round in the [roundGoal] is Trash or Treasure: a carried Trash
     * photo of the goal turned into Später on "Runde geschafft" opens the goal again as one of its own photos does.
     */
    private val roundSettled: Boolean
        get() =
            round == null ||
                round.onBoard.none { roundGoal?.matches(it) == true && round.decisions[it.uri] !in SETTLED }

    /**
     * The [goals] with [change] applied to the photos counted for the goal [round] counts for, if [photo] lies in
     * it: the round's own goal, or for a round without one the goal tapped last.
     */
    private fun countedForRound(
        round: Round,
        photo: Photo,
        change: (Set<Uri>) -> Set<Uri>,
    ): List<SavedGoal> {
        val goal = round.goal ?: goals.getOrNull(chosen)?.goal
        return goals.map { if (it.goal == goal && it.goal.matches(photo)) it.copy(done = change(it.done)) else it }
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
