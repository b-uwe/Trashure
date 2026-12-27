package io.github.buwe.trashure.ui.photos

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import io.github.buwe.trashure.R
import io.github.buwe.trashure.photos.Decision

/**
 * Board 2's buttons: Trash on the left, Treasure on the right, as the swipe directions will be.
 * No label ever breaks inside a word and the font is never shrunk, since a large font is the user's own choice.
 * When all three fit side by side, Board 2 holds; when they do not, "Später" moves to a row of its own above,
 * and when even Trash and Treasure do not fit next to each other, all three stand on top of each other.
 * [undo] stands centred right below "Später": in the single row between Trash and Treasure while it fits there,
 * else below the row. It never changes the stacking.
 * The buttons never overlap, so a tap always hits the one it aims at.
 */
@Composable
internal fun DecisionButtons(
    onDecide: (Decision) -> Unit,
    undo: @Composable () -> Unit,
) {
    DecisionRow(
        spec =
            DecisionRowSpec(
                sideMinWidth = dimensionResource(R.dimen.round_decision_min_width),
                laterWidth = dimensionResource(R.dimen.round_later_width),
                gap = dimensionResource(R.dimen.round_decision_gap),
            ),
        trash = {
            DecisionButton(
                label = stringResource(R.string.round_trash),
                icon = R.drawable.ic_trash,
                colors =
                    ButtonDefaults.buttonColors(
                        containerColor = colorResource(R.color.trashure_trash_container),
                        contentColor = colorResource(R.color.trashure_on_trash_container),
                    ),
                onClick = { onDecide(Decision.TRASH) },
            )
        },
        later = {
            OutlinedButton(
                onClick = { onDecide(Decision.LATER) },
                modifier = Modifier.heightIn(min = dimensionResource(R.dimen.min_touch_target)),
                contentPadding = PaddingValues(dimensionResource(R.dimen.round_decision_content_padding)),
            ) {
                Text(stringResource(R.string.round_later), textAlign = TextAlign.Center)
            }
        },
        undo = undo,
        treasure = {
            DecisionButton(
                label = stringResource(R.string.round_treasure),
                icon = R.drawable.ic_treasure,
                colors =
                    ButtonDefaults.buttonColors(
                        containerColor = colorResource(R.color.trashure_treasure_container),
                        contentColor = colorResource(R.color.trashure_on_treasure_container),
                    ),
                onClick = { onDecide(Decision.TREASURE) },
            )
        },
    )
}

/** The sizes [DecisionRow] works with, from Board 2. */
private class DecisionRowSpec(
    val sideMinWidth: Dp,
    val laterWidth: Dp,
    val gap: Dp,
)

/** How [DecisionRow] stacks its buttons, from Board 2's single row to one button per row. */
private enum class Stacking {
    /** Trash, "Später", Treasure side by side, as on Board 2. */
    ONE_ROW,

    /** "Später" centred on top, Trash and Treasure side by side below. */
    LATER_ON_TOP,

    /** "Später", Trash, Treasure each in a full-width row of its own, top to bottom. */
    COLUMN,
}

/** The widths [DecisionRow] gives its buttons, and how it stacks them. */
private class DecisionRowArrangement(
    val side: Int,
    val later: Int,
    val stacking: Stacking,
)

/**
 * The first stacking in which no label breaks inside a word: one row with the sides equally wide, at least
 * Board 2's width while there is room; else "Später" on top of the two sides; else all three on top of each other.
 */
private fun Density.arrange(
    total: Int,
    sideWord: Int,
    laterWord: Int,
    spec: DecisionRowSpec,
): DecisionRowArrangement {
    val gap = spec.gap.roundToPx()
    val betweenSides = total - 2 * gap
    val later = minOf(total, maxOf(spec.laterWidth.roundToPx(), laterWord))
    return when {
        2 * sideWord + laterWord <= betweenSides -> {
            val side = minOf(maxOf(spec.sideMinWidth.roundToPx(), sideWord), (betweenSides - laterWord) / 2)
            DecisionRowArrangement(side, minOf(betweenSides - 2 * side, later), Stacking.ONE_ROW)
        }

        2 * sideWord + gap <= total -> {
            DecisionRowArrangement((total - gap) / 2, later, Stacking.LATER_ON_TOP)
        }

        else -> {
            DecisionRowArrangement(total, total, Stacking.COLUMN)
        }
    }
}

/** Where [DecisionRow]'s undo comes among its slots, after Trash, "Später" and Treasure. */
private const val UNDO_SLOT = 3

/** Lays out [trash], [later], [treasure] and [undo] as [DecisionButtons] describes. */
@Composable
private fun DecisionRow(
    spec: DecisionRowSpec,
    trash: @Composable () -> Unit,
    later: @Composable () -> Unit,
    treasure: @Composable () -> Unit,
    undo: @Composable () -> Unit,
) {
    Layout(
        contents = listOf(trash, later, treasure, undo),
        modifier = Modifier.fillMaxWidth(),
    ) { slots, constraints ->
        val (trashSlot, laterSlot, treasureSlot) = slots
        val undoSlot = slots[UNDO_SLOT]
        val total = constraints.maxWidth
        val gap = spec.gap.roundToPx()
        val sideWord =
            maxOf(
                trashSlot.single().minIntrinsicWidth(Constraints.Infinity),
                treasureSlot.single().minIntrinsicWidth(Constraints.Infinity),
            )
        val arrangement = arrange(total, sideWord, laterSlot.single().minIntrinsicWidth(Constraints.Infinity), spec)

        fun fixed(width: Int) = Constraints(minWidth = width, maxWidth = width, maxHeight = constraints.maxHeight)
        val trashPlaced = trashSlot.single().measure(fixed(arrangement.side))
        val laterPlaced = laterSlot.single().measure(fixed(arrangement.later))
        val treasurePlaced = treasureSlot.single().measure(fixed(arrangement.side))
        val undoPlaced = undoSlot.single().measure(Constraints(maxWidth = total, maxHeight = constraints.maxHeight))
        val undoX = (total - undoPlaced.width) / 2
        val laterX = (total - arrangement.later) / 2
        when (arrangement.stacking) {
            Stacking.ONE_ROW -> {
                // Between the sides, so the photo keeps its height; only when too narrow there, a row of its own.
                val inMiddle = undoPlaced.width <= total - 2 * (arrangement.side + gap)
                val middleHeight = laterPlaced.height + if (inMiddle) undoPlaced.height else 0
                val height = maxOf(trashPlaced.height, middleHeight, treasurePlaced.height)
                val laterY = (height - middleHeight) / 2
                layout(total, height + if (inMiddle) 0 else undoPlaced.height) {
                    laterPlaced.place(laterX, laterY)
                    trashPlaced.place(0, (height - trashPlaced.height) / 2)
                    treasurePlaced.place(total - arrangement.side, (height - treasurePlaced.height) / 2)
                    undoPlaced.place(undoX, if (inMiddle) laterY + laterPlaced.height else height)
                }
            }

            Stacking.LATER_ON_TOP -> {
                val sidesTop = laterPlaced.height + undoPlaced.height + gap
                val sidesHeight = maxOf(trashPlaced.height, treasurePlaced.height)
                layout(total, sidesTop + sidesHeight) {
                    laterPlaced.place(laterX, 0)
                    undoPlaced.place(undoX, laterPlaced.height)
                    trashPlaced.place(0, sidesTop + (sidesHeight - trashPlaced.height) / 2)
                    treasurePlaced.place(total - arrangement.side, sidesTop + (sidesHeight - treasurePlaced.height) / 2)
                }
            }

            Stacking.COLUMN -> {
                val trashTop = laterPlaced.height + undoPlaced.height + gap
                val treasureTop = trashTop + trashPlaced.height + gap
                layout(total, treasureTop + treasurePlaced.height) {
                    laterPlaced.place(0, 0)
                    undoPlaced.place(undoX, laterPlaced.height)
                    trashPlaced.place(0, trashTop)
                    treasurePlaced.place(0, treasureTop)
                }
            }
        }
    }
}

@Composable
private fun DecisionButton(
    label: String,
    icon: Int,
    colors: ButtonColors,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Button(
        onClick = onClick,
        // Grows with a large font instead of cutting the label off.
        modifier = modifier.heightIn(min = dimensionResource(R.dimen.round_decision_min_height)),
        contentPadding = PaddingValues(dimensionResource(R.dimen.round_decision_content_padding)),
        shape = RoundedCornerShape(dimensionResource(R.dimen.round_decision_corner_radius)),
        colors = colors,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(dimensionResource(R.dimen.round_decision_spacing)),
        ) {
            // The label says it already; the icon only repeats it.
            Icon(painter = painterResource(icon), contentDescription = null)
            Text(label, textAlign = TextAlign.Center)
        }
    }
}
