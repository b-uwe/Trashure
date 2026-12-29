package io.github.buwe.trashure.photos

import kotlinx.coroutines.Job

/**
 * Saving and removing the goal. Each step is saved by [keeper] before it counts; neither changes a decision. Only
 * removing the goal in a pause touches the round: it ends there.
 */
class GoalSteps internal constructor(
    private val keeper: SortingKeeper,
    private val photos: () -> List<Photo>,
) {
    /** How many photos [goal] still holds to decide: the number "Neues Ziel" shows while it is chosen. */
    fun count(goal: Goal): Int = goal.open(photos(), keeper.decided.value).size

    /** "Ziel speichern": the next round follows [goal], counted from "0 von …" on. */
    fun save(goal: Goal): Job = keeper.change { it.copy(goal = goal, goalDone = emptySet(), goalCheered = false) }

    /**
     * "Ziel entfernen", offered only while no round is on screen: the next round takes the next photos in order
     * again. A paused round started for the goal ends as any round does, on "Runde geschafft" with what was
     * decided so far ([endedEarly]); one started before the goal stays paused. The goal's count is forgotten.
     */
    fun remove(): Job =
        keeper.change {
            val round = it.round
            val withoutGoal = it.copy(goal = null, goalDone = emptySet(), goalCheered = false)
            if (round?.goal == null) {
                withoutGoal
            } else {
                withoutGoal.copy(round = round.endedEarly(), paused = false)
            }
        }
}

/**
 * The round through at once, as "Ziel entfernen" in a pause ends it: only the photos decided so far stay, the
 * others get no decision and stay open for a later round. Null if nothing would be left on "Runde geschafft".
 */
private fun Round.endedEarly(): Round? =
    copy(photos = photos.filter { it.uri in decisions }).takeIf { it.onBoard.isNotEmpty() }
