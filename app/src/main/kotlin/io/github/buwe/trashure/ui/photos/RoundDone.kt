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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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

/** Test tag of the bin button on "Runde geschafft". */
const val DONE_TRASH_TAG = "done_trash"

/**
 * Board 3 "Runde geschafft": the round's numbers, then every Trash photo still [visible] as a tile. A tapped tile
 * stays, dimmed and marked Später, so a second tap can make it Trash again. The app deletes nothing itself: the
 * bin button only asks Android, which moves the photos after "Zulassen" in its own dialog.
 */
@Composable
internal fun RoundDoneScreen(
    round: Round,
    visible: List<Photo>,
    loader: ThumbnailLoader,
    actions: RoundActions,
) {
    val trashable = round.trashable(visible)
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
        val tiles = round.tilesIn(visible)
        val rows = tiles.withIndex().chunked(integerResource(R.integer.done_tile_columns))
        // Lazy: Trash carried over from earlier rounds has no limit, so only the rows on screen are built and load.
        LazyColumn(modifier = Modifier.weight(1f)) {
            item { RoundDoneHeader(title, round, visible, hint = tiles.isNotEmpty(), onUndo = actions.steps::undo) }
            itemsIndexed(rows, key = { _, row ->
                row
                    .first()
                    .value.uri
                    .toString()
            }) { index, row ->
                val gap = if (index == 0) R.dimen.content_spacing else R.dimen.done_tile_spacing
                // The hint keeps the header's distance to the first row, the rows the tiles' distance to each other.
                Box(Modifier.padding(top = dimensionResource(gap))) {
                    TileRow(round, row, tiles.size, loader, actions.steps::toggleLater)
                }
            }
        }
        if (trashable.isNotEmpty()) {
            TrashButton(trashable.size, actions.trash)
        }
        OutlinedButton(
            onClick = actions.steps::leaveRound,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = dimensionResource(R.dimen.min_touch_target)),
        ) {
            Text(stringResource(R.string.round_done_button))
        }
    }
}

/**
 * The bin button with the 30-day note above it. It names exactly the photos that would go, so a tapped tile
 * leaves the count at once.
 */
@Composable
private fun TrashButton(
    count: Int,
    onTrash: () -> Unit,
) {
    Text(
        text = stringResource(R.string.done_trash_note),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Button(
        onClick = onTrash,
        colors =
            ButtonDefaults.buttonColors(
                containerColor = colorResource(R.color.trashure_trash),
                contentColor = colorResource(R.color.trashure_on_trash),
            ),
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = dimensionResource(R.dimen.min_touch_target))
                .testTag(DONE_TRASH_TAG),
    ) {
        Text(pluralStringResource(R.plurals.done_trash_button, count, count))
    }
}

/**
 * How many photos on board went where, the Trash carried over from earlier rounds included, and how much the
 * Trash photos take up. Only photos still [visible] count; Trash and MB only those that would go now, so the card
 * always matches the tiles and the button.
 */
@Composable
private fun RoundNumbers(
    round: Round,
    visible: List<Photo>,
) {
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
            val trash = round.trashable(visible).size
            val treasure = round.countIn(Decision.TREASURE, visible)
            val later = round.countIn(Decision.LATER, visible)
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
            val size = Formatter.formatShortFileSize(LocalContext.current, round.trashSizeIn(visible))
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

/** "Rückgängig" back to the last photo, title, the round's numbers and, with tiles below, how to keep one. */
@Composable
private fun RoundDoneHeader(
    title: String,
    round: Round,
    visible: List<Photo>,
    hint: Boolean,
    onUndo: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(dimensionResource(R.dimen.content_spacing))) {
        // Greyed out for a round of only carried Trash: none of its own photos was decided here.
        UndoButton(
            enabled = round.lastDecided != null,
            tag = DONE_UNDO_TAG,
            onClick = onUndo,
            modifier = Modifier.align(Alignment.End),
        )
        Text(
            text = title,
            style = MaterialTheme.typography.headlineMedium,
            modifier = Modifier.semantics { heading() },
        )
        RoundNumbers(round, visible)
        if (hint) {
            Text(
                text = stringResource(R.string.done_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** One row of the Trash photos, in the order they were sorted; each knows its place among all [total] tiles. */
@Composable
private fun TileRow(
    round: Round,
    row: List<IndexedValue<Photo>>,
    total: Int,
    loader: ThumbnailLoader,
    onToggleLater: (Uri) -> Unit,
) {
    val columns = integerResource(R.integer.done_tile_columns)
    Row(horizontalArrangement = Arrangement.spacedBy(dimensionResource(R.dimen.done_tile_spacing))) {
        row.forEach { (index, photo) ->
            Box(Modifier.weight(1f)) {
                Tile(
                    photo = photo,
                    // Named by its place among the tiles on the screen, a carried one included.
                    description = pluralStringResource(R.plurals.round_photo_description, total, index + 1, total),
                    trash = photo.uri !in round.takenBack,
                    loader = loader,
                    onToggle = { onToggleLater(photo.uri) },
                )
            }
        }
        // Keeps the tiles of a short last row as wide as the others.
        repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
    }
}

/** A Trash photo; tapped, it stays as Später, dimmed and marked, until a second tap makes it Trash again. */
@Composable
private fun Tile(
    photo: Photo,
    description: String,
    trash: Boolean,
    loader: ThumbnailLoader,
    onToggle: () -> Unit,
) {
    // Loads about tile-sized: a tile never needs more than its share of the screen width.
    val sizePx = LocalWindowInfo.current.containerSize.width / integerResource(R.integer.done_tile_columns)
    val bitmap by produceState<ImageBitmap?>(initialValue = null, photo, sizePx) {
        value = loader.load(photo.uri, sizePx)?.asImageBitmap()
    }
    val state = stringResource(if (trash) R.string.done_tile_trash else R.string.round_later)
    val laterAlpha = LocalResources.current.getFloat(R.dimen.done_tile_later_alpha)
    Box(
        modifier =
            Modifier
                .fillMaxWidth()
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
