package io.github.buwe.trashure.ui.start

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import io.github.buwe.trashure.R
import io.github.buwe.trashure.ui.theme.TrashureTheme

@Composable
fun StartScreen(modifier: Modifier = Modifier) {
    Surface(modifier = modifier.fillMaxSize()) {
        // Surface passes its min constraints on; the Column keeps the title at its own size,
        // so the TalkBack focus frame hugs the text. Spacing sits on the Column for that reason.
        Column(
            modifier =
                Modifier
                    .safeDrawingPadding()
                    .padding(
                        top = dimensionResource(R.dimen.start_title_padding_top),
                        start = dimensionResource(R.dimen.start_title_padding_horizontal),
                        end = dimensionResource(R.dimen.start_title_padding_horizontal),
                    ),
        ) {
            Text(
                text = stringResource(R.string.app_name),
                style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier.semantics { heading() },
            )
        }
    }
}

@Preview
@Composable
private fun StartScreenPreview() {
    TrashureTheme {
        StartScreen()
    }
}
