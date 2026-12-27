package io.github.buwe.trashure.ui.photos

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import io.github.buwe.trashure.R

/** Test tag of "Rückgängig" on Board 2. */
const val UNDO_TAG = "undo"

/** Test tag of "Rückgängig" on "Runde geschafft". */
const val DONE_UNDO_TAG = "done_undo"

/** "Rückgängig": takes back the round's last decision; greyed out while there is none. */
@Composable
internal fun UndoButton(
    enabled: Boolean,
    tag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    TextButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.heightIn(min = dimensionResource(R.dimen.min_touch_target)).testTag(tag),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(dimensionResource(R.dimen.undo_icon_spacing)),
        ) {
            // The label says it already; the arrow only repeats it.
            Icon(painter = painterResource(R.drawable.ic_undo), contentDescription = null)
            Text(stringResource(R.string.undo))
        }
    }
}
