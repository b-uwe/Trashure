package io.github.buwe.trashure.ui.photos

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import io.github.buwe.trashure.R
import io.github.buwe.trashure.photos.Goal
import io.github.buwe.trashure.photos.GoalProgress

/**
 * "Meine Ziele" on the start screen: each saved goal with its progress and menu, the active one framed and
 * selected, a tap choosing another; below them always the offer to make one more.
 */
@Composable
internal fun MyGoals(
    goals: ShownGoals,
    onNew: () -> Unit,
    onChoose: (Goal) -> Unit,
    onRemove: (Goal) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(dimensionResource(R.dimen.goals_spacing))) {
        Text(
            text = stringResource(R.string.goals_title),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.semantics { heading() },
        )
        if (goals.goals.isEmpty()) {
            Text(text = stringResource(R.string.goals_none), style = MaterialTheme.typography.bodyMedium)
        }
        goals.goals.forEachIndexed { index, goal ->
            GoalRow(
                goal = goal,
                active = index == goals.active,
                onChoose = { onChoose(goal.goal) },
                onRemove = { onRemove(goal.goal) },
            )
        }
        OutlinedButton(
            onClick = onNew,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = dimensionResource(R.dimen.min_touch_target))
                    .testTag(NEW_GOAL_TAG),
        ) {
            Text(stringResource(R.string.goals_new))
        }
    }
}

/** One goal of "Meine Ziele": framed while [active], the goal the next round follows; a tap chooses it. */
@Composable
private fun GoalRow(
    goal: ShownGoal,
    active: Boolean,
    onChoose: () -> Unit,
    onRemove: () -> Unit,
) {
    Surface(
        selected = active,
        onClick = onChoose,
        shape = RoundedCornerShape(dimensionResource(R.dimen.goal_row_corner_radius)),
        border =
            if (active) {
                BorderStroke(dimensionResource(R.dimen.goal_row_border), MaterialTheme.colorScheme.primary)
            } else {
                null
            },
        modifier = Modifier.fillMaxWidth().testTag(GOAL_ROW_TAG),
    ) {
        Column(modifier = Modifier.padding(bottom = dimensionResource(R.dimen.goal_row_padding_bottom))) {
            Row(
                modifier = Modifier.padding(start = dimensionResource(R.dimen.goal_row_padding_start)),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = goalName(goal.goal),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.weight(1f),
                )
                GoalMenu(onRemove)
            }
            GoalProgressRow(goal.progress)
        }
    }
}

/** "x von y" under the goal's name, the bar beside it showing the same, and once through a tick. */
@Composable
private fun GoalProgressRow(progress: GoalProgress) {
    val padding = dimensionResource(R.dimen.goal_row_padding_start)
    Row(
        modifier = Modifier.padding(horizontal = padding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(dimensionResource(R.dimen.goal_progress_spacing)),
    ) {
        // Nothing to count yet ("0 von 0") is an empty bar, never a division by zero.
        val share = if (progress.total == 0) 0f else progress.done.toFloat() / progress.total
        // TalkBack reads "x von y" beside it; the bar shows the same and stays silent, as in the round's header.
        Box(modifier = Modifier.weight(1f).clearAndSetSemantics {}) { ProgressBar(share) }
        Text(
            text = pluralStringResource(R.plurals.goal_progress, progress.total, progress.done, progress.total),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.testTag(GOAL_PROGRESS_TAG),
        )
        if (progress.finished) {
            Icon(
                painter = painterResource(R.drawable.ic_check),
                contentDescription = stringResource(R.string.goal_done),
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.testTag(GOAL_DONE_TAG),
            )
        }
    }
}

/** ⋮ beside the goal's name, with "Ziel entfernen". */
@Composable
private fun GoalMenu(onRemove: () -> Unit) {
    var menuOpen by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { menuOpen = true }, modifier = Modifier.testTag(GOAL_MENU_TAG)) {
            Icon(
                painter = painterResource(R.drawable.ic_more_vert),
                contentDescription = stringResource(R.string.goal_menu),
            )
        }
        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.goal_remove)) },
                onClick = {
                    menuOpen = false
                    onRemove()
                },
                modifier = Modifier.testTag(REMOVE_GOAL_TAG),
            )
        }
    }
}
