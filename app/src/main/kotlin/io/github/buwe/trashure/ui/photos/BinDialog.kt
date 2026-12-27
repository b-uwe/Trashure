package io.github.buwe.trashure.ui.photos

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import io.github.buwe.trashure.R
import io.github.buwe.trashure.photos.TrashRequests

/** Android's own bin dialog: only "Zulassen" moves photos, and only then does the round end. */
@Composable
internal fun BinDialog(trash: TrashRequests) {
    val dialog =
        rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
            trash.result(allowed = it.resultCode == Activity.RESULT_OK)
        }
    LaunchedEffect(trash, dialog) {
        trash.dialogs.collect { dialog.launch(IntentSenderRequest.Builder(it).build()) }
    }
}

/**
 * After "Zulassen": a short hint on the start how many photos really went to the bin. Only a hint that has run its
 * course counts as shown; one cut off by turning the phone comes back.
 */
@Composable
internal fun rememberBinnedHint(trash: TrashRequests): SnackbarHostState {
    val hint = remember { SnackbarHostState() }
    val resources = LocalResources.current
    val binned by trash.binned.collectAsState()
    LaunchedEffect(binned, resources) {
        val count = binned ?: return@LaunchedEffect
        hint.showSnackbar(resources.getQuantityString(R.plurals.start_binned_hint, count, count))
        trash.binnedShown()
    }
    return hint
}

/** [content] with the [hint] below it, never over its buttons; while shown, the hint keeps the bottom inset itself. */
@Composable
internal fun BinnedHintBelow(
    hint: SnackbarHostState,
    content: @Composable () -> Unit,
) {
    val hinting = hint.currentSnackbarData != null
    val bottomInset = WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom)
    Column(modifier = Modifier.fillMaxSize()) {
        Box(modifier = Modifier.weight(1f).then(if (hinting) Modifier.consumeWindowInsets(bottomInset) else Modifier)) {
            content()
        }
        // Only while shown: an empty host must not keep the inset, or every bottom button would sit higher.
        if (hinting) {
            SnackbarHost(
                hostState = hint,
                modifier =
                    Modifier.windowInsetsPadding(
                        WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal),
                    ),
            )
        }
    }
}
