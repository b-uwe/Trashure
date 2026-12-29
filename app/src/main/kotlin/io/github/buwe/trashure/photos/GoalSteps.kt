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
     * gets no second row; while it holds photos still open it is chosen instead, as if tapped.
     */
    fun save(goal: Goal): Job {
        val photos = photos()
        return keeper.change {
            val index = it.goals.indexOfFirst { saved -> saved.goal == goal }
            when {
                index < 0 -> it.copy(goals = it.goals + SavedGoal(goal))
                it.goalProgress(photos)[index].finished -> it
                else -> it.copy(chosen = index)
            }
        }
    }

    /** A goal tapped on "Meine Ziele": the next round follows it while it holds photos still open. */
    fun choose(index: Int): Job = keeper.change { it.copy(chosen = index) }

    /**
     * "Ziel entfernen" of the goal at [index], offered only while no round is on screen; its count is forgotten.
     * A paused round started for it ends as any round does, on "Runde geschafft" with what was decided so far
     * ([endedEarly]); any other paused round stays paused. The goal tapped stays chosen; if it was this one, the
     * topmost goal is chosen.
     */
    fun remove(index: Int): Job =
        keeper.change {
            val goal = it.goals[index].goal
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
            if (round?.goal == goal) without.copy(round = round.endedEarly(), paused = false) else without
        }
}

/**
 * The round through at once, as "Ziel entfernen" in a pause ends it: only the photos decided so far stay, the
 * others get no decision and stay open for a later round. Null if nothing would be left on "Runde geschafft".
 */
private fun Round.endedEarly(): Round? =
    copy(photos = photos.filter { it.uri in decisions }).takeIf { it.onBoard.isNotEmpty() }
