package io.github.buwe.trashure.ui.photos

import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import io.github.buwe.trashure.R
import io.github.buwe.trashure.photos.AppDataReset
import io.github.buwe.trashure.photos.Photo
import io.github.buwe.trashure.photos.PhotoAccessState
import io.github.buwe.trashure.photos.PhotoAccessViewModel
import io.github.buwe.trashure.photos.ThumbnailLoader
import io.github.buwe.trashure.photos.hasPhotoAccess
import io.github.buwe.trashure.photos.photoPermissions
import io.github.buwe.trashure.photos.showsPhotoRationale
import io.github.buwe.trashure.ui.CoverageExcludedDispatch

/** Connects the screen to the system dialog; the dialog only ever opens on a button tap. */
@Composable
fun PhotoAccessRoute(
    viewModel: PhotoAccessViewModel,
    appDataReset: AppDataReset,
    thumbnailLoader: ThumbnailLoader,
) {
    val activity = checkNotNull(LocalActivity.current)
    val launcher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            viewModel.onPermissionResult(activity.hasPhotoAccess(), activity.showsPhotoRationale())
        }
    BinDialog(viewModel.trash)
    val binnedHint = rememberBinnedHint(viewModel.trash)
    val state by viewModel.state.collectAsState()
    val round by viewModel.round.collectAsState()
    val paused by viewModel.paused.collectAsState()
    val decided by viewModel.decided.collectAsState()
    val goals by viewModel.savedGoals.collectAsState()
    val chosen by viewModel.chosen.collectAsState()
    val roundGoal by viewModel.roundGoal.collectAsState()
    val storageFull by viewModel.storageFull.collectAsState()
    val roundActions =
        remember(viewModel) {
            RoundActions(steps = viewModel.steps, trash = viewModel.trash::request, goals = viewModel.goals)
        }
    val actions =
        remember(viewModel, appDataReset, launcher) {
            AccessActions(
                request = {
                    viewModel.onRequestStarted()
                    launcher.launch(photoPermissions())
                },
                reset = appDataReset::reset,
                retry = viewModel::retry,
            )
        }
    // Before every other screen: an unsaved step must not look as if it had happened.
    if (storageFull) {
        StorageFullScreen(onRetry = viewModel::retrySave)
        return
    }
    BinnedHintBelow(binnedHint) {
        PhotoAccessScreen(
            state = state,
            actions = actions,
            granted = { photos ->
                FirstRound(
                    photos = photos,
                    progress = Progress(decided, goals, chosen, roundGoal),
                    rounds = Rounds(running = round, paused = paused),
                    loader = thumbnailLoader,
                    actions = roundActions,
                )
            },
        )
    }
}

/** The phone is full: the last step was not saved and only counts once "Nochmal versuchen" saves it. */
@Composable
fun StorageFullScreen(
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(modifier = modifier.fillMaxSize()) {
        MessageScreen(
            title = stringResource(R.string.storage_full_title),
            text = stringResource(R.string.storage_full_text),
            button = MessageButton(stringResource(R.string.storage_full_retry), onRetry),
            announceTitle = true,
        )
    }
}

/** What the buttons of the access screens do: ask for access, reset the app data, read the photos again. */
class AccessActions(
    val request: () -> Unit,
    val reset: () -> Unit,
    val retry: () -> Unit,
)

@Composable
fun PhotoAccessScreen(
    state: PhotoAccessState,
    actions: AccessActions,
    modifier: Modifier = Modifier,
    granted: @Composable (photos: List<Photo>) -> Unit,
) {
    Surface(modifier = modifier.fillMaxSize()) {
        AccessContent(state, actions, granted)
    }
}

// Own @Composable, so the state switch stays inside the Composable scope that Kover excludes.
@CoverageExcludedDispatch
@Composable
private fun AccessContent(
    state: PhotoAccessState,
    actions: AccessActions,
    granted: @Composable (photos: List<Photo>) -> Unit,
) {
    when (state) {
        PhotoAccessState.Checking -> {
            // Empty until the first check is done, so no screen flashes up for a moment.
        }

        PhotoAccessState.NotAsked -> {
            MessageScreen(
                title = stringResource(R.string.access_explain_title),
                text = stringResource(R.string.access_explain_text),
                button = MessageButton(stringResource(R.string.access_explain_button), actions.request),
            )
        }

        PhotoAccessState.Refused -> {
            MessageScreen(
                title = stringResource(R.string.access_refused_title),
                text = stringResource(R.string.access_refused_text),
                hint = stringResource(R.string.access_refused_hint),
                button = MessageButton(stringResource(R.string.access_refused_button), actions.request),
            )
        }

        PhotoAccessState.Denied -> {
            MessageScreen(
                title = stringResource(R.string.access_denied_title),
                text = stringResource(R.string.access_denied_text),
                hint = stringResource(R.string.access_denied_hint),
                button = MessageButton(stringResource(R.string.access_denied_button), actions.reset),
            )
        }

        PhotoAccessState.Loading -> {
            LoadingScreen()
        }

        PhotoAccessState.LoadFailed -> {
            MessageScreen(
                title = stringResource(R.string.load_failed_title),
                text = stringResource(R.string.load_failed_text),
                button = MessageButton(stringResource(R.string.load_failed_button), actions.retry),
            )
        }

        is PhotoAccessState.Granted -> {
            granted(state.photos)
        }
    }
}

@Composable
private fun LoadingScreen() {
    val description = stringResource(R.string.loading_description)
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(modifier = Modifier.semantics { contentDescription = description })
    }
}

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

/** Shared layout of the message screens: app header on top, the message card in the thumb zone. */
@Composable
internal fun MessageScreen(
    title: String,
    text: String,
    button: MessageButton?,
    hint: String? = null,
    announceTitle: Boolean = false,
) {
    // A screen that replaces another in place, like the end of a round, is a new pane: TalkBack
    // reads its title when it appears. A live region would stay silent, as the node is new.
    MessageFrame(paneTitle = title.takeIf { announceTitle }) {
        MessageCard(title = title, text = text, hint = hint?.let { MessageHint(it) }, button = button)
    }
}

/** The layout of [MessageScreen]: app header on top, [above] below it, the [card] in the thumb zone. */
@Composable
internal fun MessageFrame(
    paneTitle: String?,
    above: @Composable () -> Unit = {},
    card: @Composable () -> Unit,
) {
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .semantics { if (paneTitle != null) this.paneTitle = paneTitle }
                .windowInsetsPadding(
                    WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
                ),
    ) {
        AppHeader()
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        BelowHeader(above, card)
    }
}

@Composable
private fun AppHeader() {
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(
                    top = dimensionResource(R.dimen.header_padding_top),
                    bottom = dimensionResource(R.dimen.header_padding_bottom),
                ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(dimensionResource(R.dimen.header_spacing)),
    ) {
        AppLogo()
        Text(text = stringResource(R.string.app_name), style = MaterialTheme.typography.titleLarge)
    }
}

/** The launcher icon as the home screen shows it: the visible centre of the adaptive foreground. */
@Composable
private fun AppLogo() {
    Box(
        modifier =
            Modifier
                .size(dimensionResource(R.dimen.app_logo_size))
                .clip(RoundedCornerShape(dimensionResource(R.dimen.app_logo_corner_radius)))
                .background(colorResource(R.color.ic_launcher_background)),
        contentAlignment = Alignment.Center,
    ) {
        // Decorative: the app name is written right below.
        Image(
            painter = painterResource(R.drawable.ic_launcher_foreground),
            contentDescription = null,
            modifier = Modifier.requiredSize(dimensionResource(R.dimen.app_logo_canvas_size)),
        )
    }
}

@Composable
internal fun MessageCard(
    title: String,
    text: String,
    hint: MessageHint?,
    button: MessageButton?,
    textTag: String? = null,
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
                modifier = Modifier.semantics { heading() },
            )
            Text(
                text = text,
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center,
                modifier = if (textTag == null) Modifier else Modifier.testTag(textTag),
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
            button?.let {
                Spacer(Modifier.height(dimensionResource(R.dimen.card_button_gap)))
                Button(
                    onClick = it.onClick,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = dimensionResource(R.dimen.min_touch_target))
                            .then(if (it.tag == null) Modifier else Modifier.testTag(it.tag)),
                ) {
                    Text(it.label)
                }
            }
        }
    }
}
