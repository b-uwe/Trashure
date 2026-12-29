package io.github.buwe.trashure.ui.photos

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import io.github.buwe.trashure.R
import io.github.buwe.trashure.photos.Goal
import io.github.buwe.trashure.photos.STAGE_SIZE

// The pieces of the start card that change with the goals: its title, the hint below the cheer, its buttons.

/** The start card's title: the [cheer] first, then the active [goal], then whether this is the [first] round. */
@Composable
internal fun startTitle(
    cheer: Goal?,
    goal: Goal?,
    first: Boolean,
): String =
    when {
        cheer != null -> stringResource(R.string.goal_finished_title)
        goal != null -> goalName(goal)
        first -> stringResource(R.string.first_start_title)
        else -> stringResource(R.string.next_start_title)
    }

/**
 * Below the cheer, what the button leads to: the round of the active [goal], else with nothing left what
 * "Alles sortiert" says; null for neither.
 */
@Composable
internal fun cheerHint(
    goal: Goal?,
    roundSize: Int,
): MessageHint? =
    when {
        goal != null -> nextGoalHint(goal, roundSize)
        roundSize == 0 -> MessageHint(stringResource(R.string.all_sorted_text))
        else -> null
    }

/**
 * The next round's [roundSize] photos, "Alle N" when it is [large]; with none, the [trash] left for the bin as on
 * "Alles sortiert".
 */
@Composable
internal fun startButton(
    roundSize: Int,
    trash: Int,
    large: Boolean,
    onStart: () -> Unit,
): MessageButton? =
    when {
        large -> {
            MessageButton(pluralStringResource(R.plurals.all_of_goal_button, roundSize, roundSize), onStart)
        }

        roundSize > 0 -> {
            MessageButton(
                pluralStringResource(R.plurals.first_start_button, roundSize, roundSize),
                onStart,
            )
        }

        trash > 0 -> {
            MessageButton(pluralStringResource(R.plurals.all_sorted_trash_button, trash, trash), onStart)
        }

        else -> {
            null
        }
    }

/** "Erst mal 200" beside the start of a [large] goal round; null for any other round. */
@Composable
internal fun stageButton(
    large: Boolean,
    onStage: () -> Unit,
): MessageButton? =
    if (large) {
        MessageButton(
            stringResource(R.string.first_stage_button, STAGE_SIZE),
            onStage,
            FIRST_STAGE_TAG,
        )
    } else {
        null
    }

/** "Weiter mit <Name>: N Fotos." for the round of [goal], [roundSize] photos. */
@Composable
internal fun nextGoalHint(
    goal: Goal,
    roundSize: Int,
): MessageHint =
    MessageHint(pluralStringResource(R.plurals.goal_next_text, roundSize, goalName(goal), roundSize), GOAL_NEXT_TAG)
