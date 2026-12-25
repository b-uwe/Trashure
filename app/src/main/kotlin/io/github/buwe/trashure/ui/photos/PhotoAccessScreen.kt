package io.github.buwe.trashure.ui.photos

import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import io.github.buwe.trashure.R
import io.github.buwe.trashure.photos.AppDataReset
import io.github.buwe.trashure.photos.PhotoAccessState
import io.github.buwe.trashure.photos.PhotoAccessViewModel
import io.github.buwe.trashure.photos.hasPhotoAccess
import io.github.buwe.trashure.photos.photoPermissions
import io.github.buwe.trashure.photos.showsPhotoRationale
import io.github.buwe.trashure.ui.CoverageExcludedDispatch
import io.github.buwe.trashure.ui.theme.TrashureTheme

/** Connects the screen to the system dialog; the dialog only ever opens on a button tap. */
@Composable
fun PhotoAccessRoute(
    viewModel: PhotoAccessViewModel,
    appDataReset: AppDataReset,
) {
    val activity = checkNotNull(LocalActivity.current)
    val launcher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            viewModel.onPermissionResult(activity.hasPhotoAccess(), activity.showsPhotoRationale())
        }
    val state by viewModel.state.collectAsState()
    PhotoAccessScreen(
        state = state,
        onRequest = {
            viewModel.onRequestStarted()
            launcher.launch(photoPermissions())
        },
        onReset = appDataReset::reset,
    )
}

@Composable
fun PhotoAccessScreen(
    state: PhotoAccessState,
    onRequest: () -> Unit,
    onReset: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(modifier = modifier.fillMaxSize()) {
        AccessContent(state, onRequest, onReset)
    }
}

// Own @Composable, so the state switch stays inside the Composable scope that Kover excludes.
@CoverageExcludedDispatch
@Composable
private fun AccessContent(
    state: PhotoAccessState,
    onRequest: () -> Unit,
    onReset: () -> Unit,
) {
    when (state) {
        PhotoAccessState.Checking -> {
            // Empty until the first check is done, so no screen flashes up for a moment.
        }

        PhotoAccessState.NotAsked -> {
            AccessMessage(
                text = stringResource(R.string.access_explain_text),
                buttonLabel = stringResource(R.string.access_explain_button),
                onClick = onRequest,
            )
        }

        PhotoAccessState.Refused -> {
            AccessMessage(
                text = stringResource(R.string.access_refused_text),
                buttonLabel = stringResource(R.string.access_refused_button),
                onClick = onRequest,
            )
        }

        PhotoAccessState.Denied -> {
            AccessMessage(
                title = stringResource(R.string.access_denied_title),
                text = stringResource(R.string.access_denied_text),
                hint = stringResource(R.string.access_denied_hint),
                buttonLabel = stringResource(R.string.access_denied_button),
                onClick = onReset,
            )
        }

        is PhotoAccessState.Granted -> {
            PhotoCount(state.count)
        }
    }
}

@Composable
private fun PhotoCount(count: Int) {
    // Surface passes its min constraints on; the Column keeps the texts at their own size,
    // so the TalkBack focus frame hugs them. Spacing sits on the Column for that reason.
    Column(
        modifier =
            Modifier
                .safeDrawingPadding()
                .padding(
                    top = dimensionResource(R.dimen.screen_padding_top),
                    start = dimensionResource(R.dimen.screen_padding_horizontal),
                    end = dimensionResource(R.dimen.screen_padding_horizontal),
                ),
        verticalArrangement = Arrangement.spacedBy(dimensionResource(R.dimen.content_spacing)),
    ) {
        Text(
            text = stringResource(R.string.app_name),
            style = MaterialTheme.typography.headlineMedium,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            text = pluralStringResource(R.plurals.photo_count, count, count),
            style = MaterialTheme.typography.bodyLarge,
        )
    }
}

/** Shared layout of the screens without access: message in the middle, one action at the bottom. */
@Composable
private fun AccessMessage(
    text: String,
    buttonLabel: String,
    onClick: () -> Unit,
    title: String? = null,
    hint: String? = null,
) {
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .padding(
                    horizontal = dimensionResource(R.dimen.screen_padding_horizontal),
                    vertical = dimensionResource(R.dimen.screen_padding_top),
                ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(dimensionResource(R.dimen.content_spacing)),
    ) {
        Spacer(Modifier.weight(1f))
        title?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.headlineMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier.semantics { heading() },
            )
        }
        Text(text = text, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
        hint?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
        Spacer(Modifier.weight(1f))
        Button(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
            Text(buttonLabel)
        }
    }
}

@Preview
@Composable
private fun DeniedPreview() {
    TrashureTheme {
        PhotoAccessScreen(state = PhotoAccessState.Denied, onRequest = {}, onReset = {})
    }
}
