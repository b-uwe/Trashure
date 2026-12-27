package io.github.buwe.trashure.ui.photos

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import io.github.buwe.trashure.R

/**
 * The start once every photo is decided: the chest celebrates, and the only way on leads to the [trash] photos
 * still waiting for the bin. Without any there is nothing to do, so there is no button either.
 */
@Composable
internal fun AllSortedScreen(
    trash: Int,
    onShowTrash: () -> Unit,
) {
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(dimensionResource(R.dimen.screen_padding_horizontal)),
    ) {
        // The weight fixes the scroll viewport, which then is the message's minimum height: Center puts it in
        // the middle of the space above the button, while large fonts can still scroll everything into view.
        Column(
            modifier =
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.Center,
        ) {
            AllSortedMessage(trash)
        }
        if (trash > 0) {
            Button(
                onClick = onShowTrash,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = dimensionResource(R.dimen.min_touch_target)),
            ) {
                Text(pluralStringResource(R.plurals.all_sorted_trash_button, trash, trash))
            }
        }
    }
}

@Composable
private fun AllSortedMessage(trash: Int) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(dimensionResource(R.dimen.all_sorted_spacing)),
    ) {
        // Decorative: the title right below says the same. The width sizes it; without the aspect ratio the
        // height would stay at the drawable's own and shrink the chest back to it.
        val chest = painterResource(R.drawable.all_sorted_chest)
        Image(
            painter = chest,
            contentDescription = null,
            modifier =
                Modifier
                    .fillMaxWidth(LocalResources.current.getFloat(R.dimen.all_sorted_art_width_fraction))
                    .aspectRatio(chest.intrinsicSize.width / chest.intrinsicSize.height),
        )
        Text(
            text = stringResource(R.string.all_sorted_title),
            style = MaterialTheme.typography.displayMedium,
            fontWeight = FontWeight.Bold,
            color = colorResource(R.color.trashure_on_treasure_container),
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            text = stringResource(R.string.all_sorted_subtitle),
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
        )
        BodyText(stringResource(R.string.all_sorted_text))
        BodyText(
            text =
                if (trash > 0) {
                    pluralStringResource(R.plurals.all_sorted_trash_text, trash, trash)
                } else {
                    stringResource(R.string.all_sorted_new_text)
                },
            modifier = Modifier.padding(top = dimensionResource(R.dimen.all_sorted_paragraph_gap)),
        )
    }
}

@Composable
private fun BodyText(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = modifier,
    )
}
