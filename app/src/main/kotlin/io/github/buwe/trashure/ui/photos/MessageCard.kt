package io.github.buwe.trashure.ui.photos

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import io.github.buwe.trashure.R

// The card every message screen shows: its title, text, hint and buttons.

/** The one action of a message screen. */
class MessageButton(
    val label: String,
    val onClick: () -> Unit,
    val tag: String? = null,
)

/** A quieter line below a message's text; [tag] marks it for tests. */
class MessageHint(
    val text: String,
    val tag: String? = null,
)

/** The test tags of a [MessageCard]'s [title] and [text], each optional. */
internal data class CardTags(
    val title: String? = null,
    val text: String? = null,
)

/**
 * A message card: [title], [text], an optional [hint], and [buttons], the first the main one, the others quieter;
 * [tags] for tests.
 */
@Composable
internal fun MessageCard(
    title: String,
    text: String,
    hint: MessageHint?,
    buttons: List<MessageButton>,
    tags: CardTags,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(dimensionResource(R.dimen.card_corner_radius)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier =
                Modifier.padding(
                    horizontal = dimensionResource(R.dimen.card_padding_horizontal),
                    vertical = dimensionResource(R.dimen.card_padding_vertical),
                ),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(dimensionResource(R.dimen.content_spacing)),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall,
                textAlign = TextAlign.Center,
                modifier =
                    Modifier
                        .semantics { heading() }
                        .then(if (tags.title == null) Modifier else Modifier.testTag(tags.title)),
            )
            Text(
                text = text,
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center,
                modifier = if (tags.text == null) Modifier else Modifier.testTag(tags.text),
            )
            hint?.let {
                Text(
                    text = it.text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = if (it.tag == null) Modifier else Modifier.testTag(it.tag),
                )
            }
            if (buttons.isNotEmpty()) Spacer(Modifier.height(dimensionResource(R.dimen.card_button_gap)))
            buttons.forEachIndexed { index, button -> CardButton(button, main = index == 0) }
        }
    }
}

/** One of a message card's buttons, full width: filled if [main], else outlined below it. */
@Composable
private fun CardButton(
    button: MessageButton,
    main: Boolean,
) {
    val modifier =
        Modifier
            .fillMaxWidth()
            .heightIn(min = dimensionResource(R.dimen.min_touch_target))
            .then(if (button.tag == null) Modifier else Modifier.testTag(button.tag))
    if (main) {
        Button(onClick = button.onClick, modifier = modifier) { Text(button.label) }
    } else {
        OutlinedButton(onClick = button.onClick, modifier = modifier) { Text(button.label) }
    }
}
