package io.github.buwe.trashure.photos

import android.net.Uri
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Every step inside a round: starting it, deciding, taking back, tapping a tile, pausing and leaving. Each step
 * is saved by [keeper] before it counts, so the round survives the app being ended at any moment.
 */
class RoundSteps internal constructor(
    private val keeper: SortingKeeper,
    private val photos: () -> List<Photo>,
) {
    private val mutableUndone = MutableStateFlow<Decision?>(null)

    /**
     * After "Rückgängig": the choice taken back, for a short hint; null once [undoneShown]. A state, not an event,
     * so a hint cut off by turning the phone is shown again.
     */
    val undone: StateFlow<Decision?> = mutableUndone.asStateFlow()

    /**
     * Continues the paused round where it stopped; else starts the next round of the active goal
     * ([Sorting.activeGoal]), or with nothing open the Trash left; without either there is nothing to show. A new
     * round ends "Ziel geschafft!", as its goal is another one or none.
     */
    fun startRound() = start(limit = Int.MAX_VALUE)

    /** "Erst mal 200": as [startRound], but a new round of the active goal takes only its first [STAGE_SIZE]. */
    fun startStage() = start(limit = STAGE_SIZE)

    private fun start(limit: Int) {
        val photos = photos()
        keeper.change {
            // The start screen only shows without a round or with a paused one; a paused round whose photos all
            // vanished meanwhile is already gone (Round.continuedWith).
            // A paused round goes on first, whichever goal was tapped meanwhile, and counts for its own goal.
            val paused = it.round
            if (paused != null) return@change it.copy(paused = false, roundGoal = paused.goal)
            val goal = it.activeGoal(photos)?.let { index -> it.goals[index].goal }
            val next =
                nextRound(photos, it.decided, goal, limit).takeIf { next -> next.onBoard.isNotEmpty() }
                    ?: return@change it.copy(paused = false)
            // The round's goal is the only one "Ziel geschafft!" may name once it is through.
            it.copy(round = next, paused = false, roundGoal = next.goal)
        }
    }

    /** Records [decision] for the photo [shown]; without a running round there is nothing to decide. */
    fun decide(
        shown: Uri,
        decision: Decision,
    ) {
        // The hint belongs to the photo opened again; once decided anew, it would name another photo.
        mutableUndone.value = null
        keeper.change { it.decide(shown, decision) }
    }

    /** "Rückgängig": takes back the round's last decision; at photo 1 there is nothing to take back. */
    fun undo() {
        var choice: Decision? = null
        keeper
            .change {
                choice = it.round?.lastChoice
                it.undo()
            }.invokeOnCompletion {
                // Not saved, not taken back: "storage full" shows instead of the hint.
                if (!keeper.storageFull.value) mutableUndone.value = choice
            }
    }

    /** The hint for [undone] has run its course. */
    fun undoneShown() {
        mutableUndone.value = null
    }

    /** A tile tapped on "Runde geschafft": Trash becomes Später, a second tap makes it Trash again. */
    fun toggleLater(tile: Uri) {
        keeper.change { it.toggleLater(tile) }
    }

    /** ✕ on Board 2: back to the start screen; the round stays as it is until the next start continues it. */
    fun pauseRound() {
        // A hint still pending would otherwise greet the next start of the round, long after its undo.
        mutableUndone.value = null
        // Paused, the round cannot finish its goal: only the gallery could, and that earns no cheer.
        keeper.change { it.copy(paused = true, roundGoal = null) }
    }

    /** "Zurück zum Start" on "Runde geschafft": the round ends, its decisions stay. */
    fun leaveRound() {
        keeper.endRound()
    }
}
