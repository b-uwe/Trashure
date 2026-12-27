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
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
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
import io.github.buwe.trashure.R
import io.github.buwe.trashure.photos.Decided
import io.github.buwe.trashure.photos.Photo
import io.github.buwe.trashure.photos.Round
import io.github.buwe.trashure.photos.RoundSteps
import io.github.buwe.trashure.photos.ThumbnailLoader
import io.github.buwe.trashure.photos.nextRound

/** Test tag of "Runde fortsetzen" on the start screen of a paused round. */
const val RESUME_TAG = "resume"

/** Test tag of the photo area in a round; the photo itself may still be loading. */
const val ROUND_PHOTO_TAG = "round_photo"

/** What the round's buttons do: every step inside the round, and at its end asking Android to bin the Trash. */
class RoundActions(
    val steps: RoundSteps,
    val trash: () -> Unit,
)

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
    decided: Map<Uri, Decided>,
    rounds: Rounds,
    loader: ThumbnailLoader,
    actions: RoundActions,
) {
    val round = rounds.running
    val paused = rounds.paused
    val current = round?.current
    when {
        round == null && paused != null -> PausedScreen(paused, actions.steps::startRound)
        round == null -> StartScreen(photos, decided, actions.steps::startRound)
        current == null -> RoundDoneScreen(round, photos, loader, actions)
        else -> RoundScreen(round, current, loader, actions)
    }
}

/**
 * Board 1b: the first round is small on purpose, and the start screen says so; once anything is decided it
 * offers the next photos still open instead, and with none left it celebrates and offers the Trash left.
 */
@Composable
private fun StartScreen(
    photos: List<Photo>,
    decided: Map<Uri, Decided>,
    onStart: () -> Unit,
) {
    val next = remember(photos, decided) { nextRound(photos, decided) }
    val roundSize = next.photos.size
    val first = decided.isEmpty()
    val title = stringResource(if (first) R.string.first_start_title else R.string.next_start_title)
    if (roundSize == 0 && !first) {
        AllSortedScreen(trash = next.carried.size, onShowTrash = onStart)
    } else if (roundSize == 0) {
        // Nothing to sort: a button would only lead into an empty round.
        MessageScreen(title = title, text = stringResource(R.string.first_start_no_photos), button = null)
    } else {
        val text = if (first) R.plurals.first_start_text else R.plurals.next_start_text
        MessageScreen(
            title = title,
            text = pluralStringResource(text, roundSize, roundSize),
            button = MessageButton(pluralStringResource(R.plurals.first_start_button, roundSize, roundSize), onStart),
        )
    }
}

/** Start screen while a round is paused with ✕: where it stopped, and going on right there. */
@Composable
private fun PausedScreen(
    paused: Round,
    onResume: () -> Unit,
) {
    MessageScreen(
        title = stringResource(R.string.paused_title),
        text = pluralStringResource(R.plurals.paused_position, paused.photos.size, paused.position, paused.photos.size),
        button = MessageButton(stringResource(R.string.paused_resume), onResume, RESUME_TAG),
    )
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
        RoundHeader(position = position, total = total, onClose = actions.steps::pauseRound)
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

@Composable
private fun RoundHeader(
    position: Int,
    total: Int,
    onClose: () -> Unit,
) {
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
        Column(
            modifier = Modifier.weight(1f),
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(dimensionResource(R.dimen.round_progress_spacing)),
        ) {
            Text(
                text = pluralStringResource(R.plurals.round_progress, total, position, total),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                // Read out after each decision; the bar shows the same and stays silent.
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
            RoundProgressBar(progress = position.toFloat() / total)
        }
    }
}

/** Board 2's continuous bar: unlike the M3 indicator it has no gap and no stop dot. */
@Composable
private fun RoundProgressBar(progress: Float) {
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
