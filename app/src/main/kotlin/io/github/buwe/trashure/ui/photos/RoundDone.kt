package io.github.buwe.trashure.ui.photos

import android.net.Uri
import android.text.format.Formatter
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.integerResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import io.github.buwe.trashure.R
import io.github.buwe.trashure.photos.Decision
import io.github.buwe.trashure.photos.Photo
import io.github.buwe.trashure.photos.Round
import io.github.buwe.trashure.photos.ThumbnailLoader

/** Test tag of each tile on "Runde geschafft". */
const val DONE_TILE_TAG = "done_tile"

/**
 * Board 3 "Runde geschafft": the round's numbers, then every Trash photo as a tile. A tapped tile stays, dimmed
 * and marked Später, so a second tap can make it Trash again. Nothing is deleted here.
 */
@Composable
internal fun RoundDoneScreen(
    round: Round,
    loader: ThumbnailLoader,
    onToggleLater: (Uri) -> Unit,
    onClose: () -> Unit,
) {
    val title = stringResource(R.string.round_done_title)
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                // A new pane in place of the round: TalkBack reads its title when it appears.
                .semantics { paneTitle = title }
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(dimensionResource(R.dimen.screen_padding_horizontal)),
        verticalArrangement = Arrangement.spacedBy(dimensionResource(R.dimen.content_spacing)),
    ) {
        Column(
            modifier =
                Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(dimensionResource(R.dimen.content_spacing)),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier.semantics { heading() },
            )
            RoundNumbers(round)
            val tiles = round.tiles
            if (tiles.isNotEmpty()) {
                Text(
                    text = stringResource(R.string.done_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Tiles(round, tiles, loader, onToggleLater)
            }
        }
        OutlinedButton(
            onClick = onClose,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = dimensionResource(R.dimen.min_touch_target)),
        ) {
            Text(stringResource(R.string.round_done_button))
        }
    }
}

/** How many photos went where in this round, and how much the Trash photos take up. */
@Composable
private fun RoundNumbers(round: Round) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(dimensionResource(R.dimen.done_numbers_corner_radius)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(dimensionResource(R.dimen.done_numbers_padding)),
            horizontalArrangement = Arrangement.spacedBy(dimensionResource(R.dimen.done_numbers_spacing)),
            verticalAlignment = Alignment.Bottom,
        ) {
            val trash = round.count(Decision.TRASH)
            val treasure = round.count(Decision.TREASURE)
            val later = round.count(Decision.LATER)
            RoundNumber(
                value = trash.toString(),
                label = stringResource(R.string.round_trash),
                description = pluralStringResource(R.plurals.done_trash, trash, trash),
                color = colorResource(R.color.trashure_on_trash_container),
            )
            RoundNumber(
                value = treasure.toString(),
                label = stringResource(R.string.round_treasure),
                description = pluralStringResource(R.plurals.done_treasure, treasure, treasure),
                color = colorResource(R.color.trashure_on_treasure_container),
            )
            RoundNumber(
                value = later.toString(),
                label = stringResource(R.string.round_later),
                description = pluralStringResource(R.plurals.done_later, later, later),
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.weight(1f))
            val size = Formatter.formatShortFileSize(LocalContext.current, round.trashSize)
            RoundNumber(
                value = size,
                label = stringResource(R.string.done_trash_size_label),
                description = stringResource(R.string.done_trash_size, size),
                color = MaterialTheme.colorScheme.onSurface,
                alignment = Alignment.End,
            )
        }
    }
}

/** One number with its label below, read by TalkBack as one phrase, e.g. "3 Trash", never as a lone digit. */
@Composable
private fun RoundNumber(
    value: String,
    label: String,
    description: String,
    color: Color,
    alignment: Alignment.Horizontal = Alignment.Start,
) {
    Column(
        horizontalAlignment = alignment,
        modifier = Modifier.clearAndSetSemantics { contentDescription = description },
    ) {
        Text(text = value, style = MaterialTheme.typography.headlineSmall, color = color)
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** The Trash photos of the round in rows, in the order they were sorted. */
@Composable
private fun Tiles(
    round: Round,
    tiles: List<Photo>,
    loader: ThumbnailLoader,
    onToggleLater: (Uri) -> Unit,
) {
    val columns = integerResource(R.integer.done_tile_columns)
    val spacing = dimensionResource(R.dimen.done_tile_spacing)
    Column(verticalArrangement = Arrangement.spacedBy(spacing)) {
        tiles.chunked(columns).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(spacing)) {
                row.forEach { photo ->
                    Tile(
                        round = round,
                        photo = photo,
                        loader = loader,
                        onToggle = { onToggleLater(photo.uri) },
                        modifier = Modifier.weight(1f),
                    )
                }
                // Keeps the tiles of a short last row as wide as the others.
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** A Trash photo; tapped, it stays as Später, dimmed and marked, until a second tap makes it Trash again. */
@Composable
private fun Tile(
    round: Round,
    photo: Photo,
    loader: ThumbnailLoader,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Loads about tile-sized: a tile never needs more than its share of the screen width.
    val sizePx = LocalWindowInfo.current.containerSize.width / integerResource(R.integer.done_tile_columns)
    val bitmap by produceState<ImageBitmap?>(initialValue = null, photo, sizePx) {
        value = loader.load(photo.uri, sizePx)?.asImageBitmap()
    }
    val trash = photo.uri !in round.takenBack
    val description =
        pluralStringResource(
            R.plurals.round_photo_description,
            round.photos.size,
            round.photos.indexOf(photo) + 1,
            round.photos.size,
        )
    val state = stringResource(if (trash) R.string.done_tile_trash else R.string.round_later)
    val laterAlpha = LocalResources.current.getFloat(R.dimen.done_tile_later_alpha)
    Box(
        modifier =
            modifier
                .aspectRatio(1f)
                .clip(RoundedCornerShape(dimensionResource(R.dimen.done_tile_corner_radius)))
                .background(MaterialTheme.colorScheme.surfaceContainer)
                .testTag(DONE_TILE_TAG)
                .toggleable(value = trash, role = Role.Checkbox, onValueChange = { onToggle() })
                .semantics {
                    contentDescription = description
                    stateDescription = state
                },
    ) {
        bitmap?.let {
            // Crop: a tile only has to show which photo it is; the round showed it whole.
            Image(
                bitmap = it,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier =
                    Modifier
                        .fillMaxSize()
                        .alpha(if (trash) 1f else laterAlpha),
            )
        }
        if (!trash) {
            LaterBadge(Modifier.align(Alignment.BottomStart))
        }
    }
}

/** The "Später" mark on a tile taken back: shown, not only dimmed, so the state never hangs on contrast alone. */
@Composable
private fun LaterBadge(modifier: Modifier) {
    Surface(
        color = MaterialTheme.colorScheme.inverseSurface,
        shape = RoundedCornerShape(dimensionResource(R.dimen.done_badge_corner_radius)),
        modifier = modifier.padding(dimensionResource(R.dimen.done_badge_margin)),
    ) {
        Text(
            text = stringResource(R.string.done_later_badge),
            style = MaterialTheme.typography.labelMedium,
            modifier =
                Modifier.padding(
                    horizontal = dimensionResource(R.dimen.done_badge_padding_horizontal),
                    vertical = dimensionResource(R.dimen.done_badge_padding_vertical),
                ),
        )
    }
}
