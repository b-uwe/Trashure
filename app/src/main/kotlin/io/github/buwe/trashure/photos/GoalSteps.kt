package io.github.buwe.trashure.photos

import kotlinx.coroutines.Job

/**
 * Saving and removing the goal. Each step is saved by [keeper] before it counts; neither touches the round, a
 * paused one included, nor any decision.
 */
class GoalSteps internal constructor(
    private val keeper: SortingKeeper,
    private val photos: () -> List<Photo>,
) {
    /** How many photos [goal] still holds to decide: the number "Neues Ziel" shows while it is chosen. */
    fun count(goal: Goal): Int = goal.open(photos(), keeper.decided.value).size

    /** "Ziel speichern": the next round follows [goal]. */
    fun save(goal: Goal): Job = keeper.change { it.copy(goal = goal) }

    /** "Ziel entfernen": the next round takes the next photos in order again. */
    fun remove(): Job = keeper.change { it.copy(goal = null) }
}
