package io.github.buwe.trashure.photos

import android.net.Uri

/**
 * Every step inside a round: starting it, deciding, taking back, tapping a tile and leaving. Each step is saved
 * by [keeper] before it counts, so the round survives the app being ended at any moment.
 */
class RoundSteps internal constructor(
    private val keeper: SortingKeeper,
    private val photos: () -> List<Photo>,
) {
    /** Starts the next round, or with nothing open the Trash left; without either there is nothing to show. */
    fun startRound() {
        val photos = photos()
        keeper.change { it.copy(round = nextRound(photos, it.decided).takeIf { next -> next.onBoard.isNotEmpty() }) }
    }

    /** Records [decision] for the photo [shown]; without a running round there is nothing to decide. */
    fun decide(
        shown: Uri,
        decision: Decision,
    ) {
        keeper.change { it.decide(shown, decision) }
    }

    /** "Rückgängig": takes back the round's last decision; at photo 1 there is nothing to take back. */
    fun undo() {
        keeper.change { it.undo() }
    }

    /** A tile tapped on "Runde geschafft": Trash becomes Später, a second tap makes it Trash again. */
    fun toggleLater(tile: Uri) {
        keeper.change { it.toggleLater(tile) }
    }

    /** Back to the start screen; the decisions of the round stay. */
    fun leaveRound() {
        keeper.endRound()
    }
}
