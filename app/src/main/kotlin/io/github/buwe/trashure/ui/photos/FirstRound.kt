package io.github.buwe.trashure.ui.photos

import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import io.github.buwe.trashure.R
import io.github.buwe.trashure.photos.Decided
import io.github.buwe.trashure.photos.Goal
import io.github.buwe.trashure.photos.GoalProgress
import io.github.buwe.trashure.photos.GoalSteps
import io.github.buwe.trashure.photos.Photo
import io.github.buwe.trashure.photos.Round
import io.github.buwe.trashure.photos.RoundSteps
import io.github.buwe.trashure.photos.SavedGoal
import io.github.buwe.trashure.photos.Sorting
import io.github.buwe.trashure.photos.ThumbnailLoader
import io.github.buwe.trashure.photos.nextRound

/** Test tag of "Runde fortsetzen" on the start screen of a paused round. */
const val RESUME_TAG = "resume"

/** Test tag of the photo area in a round; the photo itself may still be loading. */
const val ROUND_PHOTO_TAG = "round_photo"

/** Test tag of the goal's name in the head of a round started for it. */
const val ROUND_GOAL_TAG = "round_goal"

/**
 * What the buttons do: every step inside the round, at its end asking Android to bin the Trash, and on the start
 * screen saving or removing the goal.
 */
class RoundActions(
    val steps: RoundSteps,
    val trash: () -> Unit,
    val goals: GoalSteps,
)

/**
 * What the start screen counts from: every decision so far, "Meine Ziele" with the photos counted for each, the
 * index of the goal tapped last and the goal of the last round, the only one "Ziel geschafft!" may cheer.
 */
data class Progress(
    val decided: Map<Uri, Decided>,
    val goals: List<SavedGoal>,
    val chosen: Int,
    val roundGoal: Goal?,
) {
    /** "Meine Ziele" among [photos]: each goal with its "x von y", the one active and the one to cheer. */
    fun shownGoals(photos: List<Photo>): ShownGoals {
        val sorting = Sorting(round = null, decided = decided, goals = goals, chosen = chosen, roundGoal = roundGoal)
        val shown = goals.zip(sorting.goalProgress(photos)) { saved, progress -> ShownGoal(saved.goal, progress) }
        return ShownGoals(shown, sorting.activeGoal(photos), sorting.cheer(photos)?.let { shown[it].goal })
    }
}

/** A goal as "Meine Ziele" shows it: with its [progress]. */
class ShownGoal(
    val goal: Goal,
    val progress: GoalProgress,
)

/**
 * "Meine Ziele" as shown: the [goals] in their order, the index of the [active] one, which the next round follows,
 * if any, and the goal to [cheer], if any.
 */
class ShownGoals(
    val goals: List<ShownGoal>,
    val active: Int?,
    val cheer: Goal?,
) {
    /** The goal the next round follows, or null: then the next photos come in order. */
    val activeGoal: Goal?
        get() = active?.let { goals[it].goal }
}

/** The round on screen, if any, and the round paused with ✕, if any; never both at once. */
class Rounds(
    val running: Round?,
    val paused: Round?,
)

/**
 * With access: the start screen (1b), or with a paused round the offer to go on with it; the running round once
 * the user has started it, then its end.
 */
@Composable
fun FirstRound(
    photos: List<Photo>,
    progress: Progress,
    rounds: Rounds,
    loader: ThumbnailLoader,
    actions: RoundActions,
) {
    val round = rounds.running
    val paused = rounds.paused
    val current = round?.current
    // Reached from the start screen and from a pause alike; it ends with a goal saved or without one.
    var newGoal by rememberSaveable { mutableStateOf(false) }
    val onNewGoal = { newGoal = true }
    when {
        round == null && newGoal -> {
            NewGoalScreen(photos, progress.decided, actions.goals, onSave = {
                actions.goals.save(it)
                newGoal = false
            }, onBack = { newGoal = false })
        }

        round == null && paused != null -> {
            PausedScreen(paused, progress.shownGoals(photos), actions, onNewGoal)
        }

        round == null -> {
            StartScreen(photos, progress, actions, onNewGoal)
        }

        current == null -> {
            RoundDoneScreen(round, photos, loader, actions)
        }

        else -> {
            RoundScreen(round, current, loader, actions)
        }
    }
}

/**
 * Board 1b: the first round is small on purpose, and the start screen says so; once anything is decided it
 * offers the next photos still open instead, and with none left it celebrates and offers the Trash left.
 */
@Composable
private fun StartScreen(
    photos: List<Photo>,
    progress: Progress,
    actions: RoundActions,
    onNewGoal: () -> Unit,
) {
    val decided = progress.decided
    val shown = remember(photos, progress) { progress.shownGoals(photos) }
    // The active goal holds photos still open and gives the round; without one they come in order (B, in 1b).
    val goal = shown.activeGoal
    val onStart = actions.steps::startRound
    val next = remember(photos, decided, goal) { nextRound(photos, decided, goal) }
    val roundSize = next.photos.size
    val first = decided.isEmpty()
    // "Ziel geschafft!" stands in for the goal's card until the next round starts.
    val cheer = shown.cheer
    if (roundSize == 0 && !first) {
        AllSortedScreen(trash = next.carried.size, onShowTrash = onStart)
        return
    }
    val title =
        when {
            cheer != null -> stringResource(R.string.goal_finished_title)
            goal != null -> goalName(goal)
            first -> stringResource(R.string.first_start_title)
            else -> stringResource(R.string.next_start_title)
        }
    val text =
        when {
            // Nothing to sort: a button would only lead into an empty round.
            roundSize == 0 -> stringResource(R.string.first_start_no_photos)

            cheer != null -> stringResource(R.string.goal_finished_text, goalName(cheer))

            goal != null -> pluralStringResource(R.plurals.goal_start_text, roundSize, roundSize)

            first -> pluralStringResource(R.plurals.first_start_text, roundSize, roundSize)

            else -> pluralStringResource(R.plurals.next_start_text, roundSize, roundSize)
        }
    val button =
        MessageButton(pluralStringResource(R.plurals.first_start_button, roundSize, roundSize), onStart)
    MessageFrame(
        paneTitle = null,
        // Without photos a goal could hold none: no way into a goal either.
        above = {
            if (roundSize > 0) {
                MyGoals(shown, onNew = onNewGoal, onChoose = actions.goals::choose, onRemove = actions.goals::remove)
            }
        },
    ) {
        MessageCard(
            title = title,
            text = text,
            // Below the cheer, what the button leads to: the round of the active goal.
            hint = goal?.takeIf { cheer != null }?.let { nextGoalHint(it, roundSize) },
            button = button.takeIf { roundSize > 0 },
            textTag = GOAL_FINISHED_TAG.takeIf { cheer != null },
        )
    }
}

/** "Weiter mit <Name>: N Fotos." for the round of [goal], [roundSize] photos. */
@Composable
private fun nextGoalHint(
    goal: Goal,
    roundSize: Int,
): MessageHint =
    MessageHint(pluralStringResource(R.plurals.goal_next_text, roundSize, goalName(goal), roundSize), GOAL_NEXT_TAG)

/**
 * Start screen while a round is paused with ✕: where it stopped, and going on right there. "Meine Ziele" stays:
 * a goal saved or tapped waits behind the round, removing the round's goal ends the round.
 */
@Composable
private fun PausedScreen(
    paused: Round,
    goals: ShownGoals,
    actions: RoundActions,
    onNewGoal: () -> Unit,
) {
    MessageFrame(
        paneTitle = null,
        above = {
            MyGoals(goals, onNew = onNewGoal, onChoose = actions.goals::choose, onRemove = actions.goals::remove)
        },
    ) {
        MessageCard(
            title = stringResource(R.string.paused_title),
            text =
                pluralStringResource(
                    R.plurals.paused_position,
                    paused.photos.size,
                    paused.position,
                    paused.photos.size,
                ),
            hint = null,
            button = MessageButton(stringResource(R.string.paused_resume), actions.steps::startRound, RESUME_TAG),
        )
    }
}

/** Board 2: the round shows one photo at a time, with the sort buttons below. */
@Composable
private fun RoundScreen(
    round: Round,
    current: Photo,
    loader: ThumbnailLoader,
    actions: RoundActions,
) {
    val position = round.position
    val total = round.photos.size
    val hint = remember { SnackbarHostState() }
    UndoneHint(actions.steps, hint)
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(dimensionResource(R.dimen.round_padding)),
        verticalArrangement = Arrangement.spacedBy(dimensionResource(R.dimen.round_spacing)),
    ) {
        RoundHeader(position = position, total = total, goal = round.goal, onClose = actions.steps::pauseRound)
        // The hint floats over the photo: the buttons must not move under a finger deciding right after the undo.
        Box(modifier = Modifier.weight(1f)) {
            RoundPhoto(
                photo = current,
                description = pluralStringResource(R.plurals.round_photo_description, total, position, total),
                loader = loader,
                modifier = Modifier.fillMaxSize(),
            )
            SnackbarHost(hostState = hint, modifier = Modifier.align(Alignment.BottomCenter).testTag(HINT_TAG))
        }
        // Each tap names the photo it was made for, so a tap that arrives after the next photo is ignored.
        DecisionButtons(
            onDecide = { decision -> actions.steps.decide(current.uri, decision) },
            undo = { UndoButton(enabled = round.lastDecided != null, tag = UNDO_TAG, onClick = actions.steps::undo) },
        )
    }
}

/**
 * ✕, the goal's name across the whole row and "x von y" at its end; the bar in a row of its own below, so the
 * name never shares its row with it.
 */
@Composable
private fun RoundHeader(
    position: Int,
    total: Int,
    goal: Goal?,
    onClose: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(dimensionResource(R.dimen.round_progress_spacing))) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(dimensionResource(R.dimen.round_header_spacing)),
        ) {
            IconButton(onClick = onClose) {
                Icon(
                    painter = painterResource(R.drawable.ic_close),
                    contentDescription = stringResource(R.string.round_close),
                )
            }
            // The goal's name gives way with "…", never the count beside it.
            Box(modifier = Modifier.weight(1f)) {
                if (goal != null) {
                    Text(
                        text = goalName(goal),
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag(ROUND_GOAL_TAG),
                    )
                }
            }
            Text(
                text = pluralStringResource(R.plurals.round_progress, total, position, total),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                // Read out after each decision; the bar shows the same and stays silent.
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        ProgressBar(progress = position.toFloat() / total)
    }
}

/** Board 2's continuous bar, also a goal's: unlike the M3 indicator it has no gap and no stop dot. */
@Composable
internal fun ProgressBar(progress: Float) {
    val shape = RoundedCornerShape(dimensionResource(R.dimen.round_progress_corner_radius))
    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .height(dimensionResource(R.dimen.round_progress_height))
                .clip(shape)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                .semantics { progressBarRangeInfo = ProgressBarRangeInfo(progress, 0f..1f) },
    ) {
        Box(
            Modifier
                .fillMaxWidth(progress)
                .fillMaxHeight()
                .clip(shape)
                .background(MaterialTheme.colorScheme.primary),
        )
    }
}

@Composable
private fun RoundPhoto(
    photo: Photo,
    description: String,
    loader: ThumbnailLoader,
    modifier: Modifier = Modifier,
) {
    // Loads about screen-sized: sharp enough to judge the photo, small enough not to hold the original in memory.
    val containerSize = LocalWindowInfo.current.containerSize
    val sizePx = maxOf(containerSize.width, containerSize.height)
    val bitmap by produceState<ImageBitmap?>(initialValue = null, photo, sizePx) {
        value = loader.load(photo.uri, sizePx)?.asImageBitmap()
    }
    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(dimensionResource(R.dimen.round_photo_corner_radius)))
                .background(MaterialTheme.colorScheme.surfaceContainer)
                .testTag(ROUND_PHOTO_TAG)
                .semantics {
                    contentDescription = description
                    role = Role.Image
                },
    ) {
        bitmap?.let {
            // Fit, not crop: a trash decision must not hide part of the photo.
            Image(
                bitmap = it,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}
