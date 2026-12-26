package io.github.buwe.trashure.ui.photos

import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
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
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import io.github.buwe.trashure.R
import io.github.buwe.trashure.photos.FIRST_ROUND_SIZE
import io.github.buwe.trashure.photos.Round
import io.github.buwe.trashure.photos.ThumbnailLoader

/** Test tag of the photo area in a round; the photo itself may still be loading. */
const val ROUND_PHOTO_TAG = "round_photo"

/** With access: the start screen (1b), or the running round once the user has started it. */
@Composable
fun FirstRound(
    photoCount: Int,
    round: Round?,
    loader: ThumbnailLoader,
    onStart: () -> Unit,
    onClose: () -> Unit,
) {
    if (round == null) FirstStartScreen(photoCount, onStart) else RoundScreen(round, loader, onClose)
}

/** Board 1b: the first round is small on purpose, and the start screen says so. */
@Composable
private fun FirstStartScreen(
    photoCount: Int,
    onStart: () -> Unit,
) {
    val roundSize = minOf(photoCount, FIRST_ROUND_SIZE)
    val title = stringResource(R.string.first_start_title)
    if (roundSize == 0) {
        // Nothing to sort: a button would only lead into an empty round.
        MessageScreen(title = title, text = stringResource(R.string.first_start_no_photos), button = null)
    } else {
        MessageScreen(
            title = title,
            text = pluralStringResource(R.plurals.first_start_text, roundSize, roundSize),
            button = MessageButton(pluralStringResource(R.plurals.first_start_button, roundSize, roundSize), onStart),
        )
    }
}

/** Board 2: the round shows one photo at a time; the space below stays free for the sort buttons. */
@Composable
private fun RoundScreen(
    round: Round,
    loader: ThumbnailLoader,
    onClose: () -> Unit,
) {
    // The gestures and buttons that move on come in the next step; until then the round shows its first photo.
    val position = 1
    val total = round.photos.size
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(dimensionResource(R.dimen.round_padding)),
        verticalArrangement = Arrangement.spacedBy(dimensionResource(R.dimen.round_spacing)),
    ) {
        RoundHeader(position = position, total = total, onClose = onClose)
        RoundPhoto(
            photo = round.photos[position - 1],
            description = pluralStringResource(R.plurals.round_photo_description, total, position, total),
            loader = loader,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.height(dimensionResource(R.dimen.round_actions_space)))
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
    photo: Uri,
    description: String,
    loader: ThumbnailLoader,
    modifier: Modifier = Modifier,
) {
    // Loads about screen-sized: sharp enough to judge the photo, small enough not to hold the original in memory.
    val containerSize = LocalWindowInfo.current.containerSize
    val sizePx = maxOf(containerSize.width, containerSize.height)
    val bitmap by produceState<ImageBitmap?>(initialValue = null, photo, sizePx) {
        value = loader.load(photo, sizePx)?.asImageBitmap()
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
