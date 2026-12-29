package io.github.buwe.trashure.photos

import kotlinx.coroutines.Job

/**
 * Saving, choosing and removing goals. Each step is saved by [keeper] before it counts; none changes a decision.
 * Only removing the goal of a paused round touches the round: it ends there.
 */
class GoalSteps internal constructor(
    private val keeper: SortingKeeper,
    private val photos: () -> List<Photo>,
) {
    /** How many photos [goal] still holds to decide: the number "Neues Ziel" shows while it is chosen. */
    fun count(goal: Goal): Int = goal.open(photos(), keeper.decided.value).size

    /**
     * "Ziel speichern": [goal] joins "Meine Ziele" at the bottom, counted from "0 von …" on. A goal saved before
     * gets no second row; while it holds photos still open it is chosen instead, but unlike a tap ([choose]) a
     * paused round stays paused.
     */
    fun save(goal: Goal): Job {
        val photos = photos()
        return keeper.change {
            val index = it.indexOf(goal)
            when {
                index < 0 -> it.copy(goals = it.goals + SavedGoal(goal))
                it.goalProgress(photos)[index].finished -> it
                else -> it.copy(chosen = index)
            }
        }
    }

    /**
     * A goal tapped on "Meine Ziele": the next round follows it while it holds photos still open. Found by the goal
     * itself, not by its row, as the rows on screen may lag behind; a goal no longer saved changes nothing.
     * A paused round of another goal, or of none, ends as on "Ziel entfernen" ([pausedRoundEnded]); tapping the
     * paused round's own goal keeps it paused.
     */
    fun choose(goal: Goal): Job =
        keeper.change {
            val index = it.indexOf(goal)
            if (index < 0) return@change it
            val chosen = it.copy(chosen = index)
            val paused = it.pausedRound
            if (paused != null && paused.goal != goal) chosen.pausedRoundEnded(paused) else chosen
        }

    /**
     * "Ziel entfernen" of [goal], found as in [choose]; offered only while no round is on screen; its count is
     * forgotten. A paused round started for it ends ([pausedRoundEnded]); any other paused round stays paused.
     * The goal tapped stays chosen; if it was this one, the topmost goal is chosen.
     */
    fun remove(goal: Goal): Job =
        keeper.change {
            val index = it.indexOf(goal)
            if (index < 0) return@change it
            val chosen =
                when {
                    index < it.chosen -> it.chosen - 1
                    index == it.chosen -> 0
                    else -> it.chosen
                }
            val without =
                it.copy(
                    goals = it.goals.filterIndexed { i, _ -> i != index },
                    chosen = chosen,
                    roundGoal = it.roundGoal.takeUnless { roundGoal -> roundGoal == goal },
                )
            val round = it.round
            if (round?.goal == goal) without.pausedRoundEnded(round) else without
        }
}

/** Where [goal] stands on "Meine Ziele", or -1 if it is not saved. */
private fun Sorting.indexOf(goal: Goal): Int = goals.indexOfFirst { it.goal == goal }

/**
 * The paused [round] through at once, on "Runde geschafft" with what was decided so far ([endedEarly]), as
 * "Ziel entfernen" and a tap on another goal end it. A paused round has no round goal (RoundSteps.pauseRound), so
 * its goal is never cheered for this end.
 */
private fun Sorting.pausedRoundEnded(round: Round): Sorting = copy(round = round.endedEarly(), paused = false)

/**
 * The round through at once, as "Ziel entfernen" in a pause ends it: only the photos decided so far stay, the
 * others get no decision and stay open for a later round. Null if nothing would be left on "Runde geschafft".
 */
private fun Round.endedEarly(): Round? =
    copy(photos = photos.filter { it.uri in decisions }).takeIf { it.onBoard.isNotEmpty() }
