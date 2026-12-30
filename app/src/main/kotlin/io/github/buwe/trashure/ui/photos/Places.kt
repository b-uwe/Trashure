package io.github.buwe.trashure.ui.photos

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import android.net.Uri
import io.github.buwe.trashure.R
import io.github.buwe.trashure.photos.Decided
import io.github.buwe.trashure.photos.Photo
import io.github.buwe.trashure.photos.PlaceChoice
import io.github.buwe.trashure.photos.PlaceCount
import io.github.buwe.trashure.photos.placesByOpen
import io.github.buwe.trashure.places.PlaceKey
import java.util.Locale

/** Test tag of "Ort wählen …" in the row "Wo?". */
const val CHOOSE_PLACE_TAG = "choose_place"

/** Test tag of the sentence in the row "Wo?" that the permission is missing (J). */
const val PLACE_NO_PERMISSION_TAG = "place_no_permission"

/** Test tag of "N von M Fotos gelesen" on "Wo?". */
const val PLACE_PROGRESS_TAG = "place_progress"

/** Test tag of the message that the places could not be read. */
const val PLACE_FAILED_TAG = "place_failed"

/** Test tag of "Nochmal versuchen" after the places could not be read. */
const val PLACE_RETRY_TAG = "place_retry"

/** Test tag of "Übernehmen" on "Wo?". */
const val APPLY_PLACE_TAG = "apply_place"

/** Test tag of the answer [key] to Wo, a row on "Wo?" or the chip in "Neues Ziel"; null is "Egal". */
fun placeOptionTag(key: PlaceKey?): String = if (key == null) "place_any" else "place:${key.text}"

/**
 * The place as the user sees it: a country by its name in the language of the app, "Auf See", "Ohne Ortsangabe".
 * Provinces and cities come with their names in PR 14, item 2; until then no goal holds one.
 */
@Composable
internal fun placeName(key: PlaceKey): String =
    if (key is PlaceKey.Country) {
        Locale
            .Builder()
            .setRegion(key.iso2)
            .build()
            .getDisplayCountry(Locale.forLanguageTag(stringResource(R.string.place_names_language)))
    } else {
        // No province or city until item 2: "Wo?" offers only countries, "Auf See" and "Ohne Ortsangabe".
        stringResource(if (key == PlaceKey.AtSea) R.string.place_at_sea else R.string.place_no_location)
    }

/**
 * The row "Wo?" in "Neues Ziel": "Egal", the [chosen] place, "Ort wählen …"; once Android no longer asks
 * ([PlaceChoice.NoPermission]) the sentence that the permission is missing instead.
 */
@Composable
internal fun PlaceRow(
    places: PlaceActions,
    chosen: PlaceKey?,
    onChoose: (PlaceKey?) -> Unit,
) {
    Text(text = stringResource(R.string.new_goal_where), style = MaterialTheme.typography.titleSmall)
    val choice by places.choice.collectAsState()
    if (choice == PlaceChoice.NoPermission) {
        Text(
            text = stringResource(R.string.new_goal_no_place_permission),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.testTag(PLACE_NO_PERMISSION_TAG),
        )
        return
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(dimensionResource(R.dimen.goals_spacing))) {
        FilterChip(
            selected = chosen == null,
            onClick = { onChoose(null) },
            label = { Text(stringResource(R.string.new_goal_any_place)) },
            modifier = Modifier.testTag(placeOptionTag(null)),
        )
        if (chosen != null) {
            FilterChip(
                selected = true,
                onClick = {},
                label = { Text(placeName(chosen)) },
                modifier = Modifier.testTag(placeOptionTag(chosen)),
            )
        }
        SuggestionChip(
            onClick = places.ask,
            label = { Text(stringResource(R.string.new_goal_choose_place)) },
            modifier = Modifier.testTag(CHOOSE_PLACE_TAG),
        )
    }
}

/**
 * "Wo?": while [PlaceActions.choice] is [PlaceChoice.Reading] the progress, once [PlaceChoice.Ready] the [rows] to
 * choose one from, [chosen] marked; "Übernehmen" calls [onApply]. The source of the place names stands below the
 * list. Back and "Nochmal versuchen" go to [places].
 */
@Composable
internal fun PlaceScreen(
    places: PlaceActions,
    rows: List<PlaceCount>,
    chosen: PlaceKey?,
    onChoose: (PlaceKey) -> Unit,
    onApply: () -> Unit,
) {
    BackHandler(onBack = places.leave)
    val choice by places.choice.collectAsState()
    val title = stringResource(R.string.place_title)
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .semantics { paneTitle = title }
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(dimensionResource(R.dimen.screen_padding_horizontal)),
        verticalArrangement = Arrangement.spacedBy(dimensionResource(R.dimen.content_spacing)),
    ) {
        ScreenHeader(title, stringResource(R.string.place_back), places.leave)
        Column(
            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(dimensionResource(R.dimen.goals_spacing)),
        ) {
            when (val shown = choice) {
                is PlaceChoice.Reading -> PlaceProgress(shown)
                PlaceChoice.Failed -> PlaceFailed(places.retry)
                else -> rows.forEach { row -> PlaceOption(row, row.key == chosen) { onChoose(row.key) } }
            }
        }
        Button(
            onClick = onApply,
            enabled = choice == PlaceChoice.Ready && chosen != null,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = dimensionResource(R.dimen.min_touch_target))
                    .testTag(APPLY_PLACE_TAG),
        ) {
            Text(stringResource(R.string.place_apply))
        }
        Text(text = stringResource(R.string.place_source), style = MaterialTheme.typography.bodySmall)
    }
}

/** "N von M Fotos gelesen" and its bar. */
@Composable
private fun PlaceProgress(reading: PlaceChoice.Reading) {
    Text(text = stringResource(R.string.place_reading), style = MaterialTheme.typography.bodyMedium)
    Text(
        text = pluralStringResource(R.plurals.place_progress, reading.total, reading.done, reading.total),
        style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.testTag(PLACE_PROGRESS_TAG),
    )
    LinearProgressIndicator(
        progress = { reading.done.toFloat() / reading.total },
        modifier = Modifier.fillMaxWidth(),
    )
}

/** The places could not be read; [onRetry] reads again. */
@Composable
private fun PlaceFailed(onRetry: () -> Unit) {
    Text(
        text = stringResource(R.string.place_failed),
        style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.testTag(PLACE_FAILED_TAG),
    )
    OutlinedButton(
        onClick = onRetry,
        modifier = Modifier.heightIn(min = dimensionResource(R.dimen.min_touch_target)).testTag(PLACE_RETRY_TAG),
    ) {
        Text(stringResource(R.string.place_retry))
    }
}

/** One place with its photos still to decide; the whole row is the touch target. */
@Composable
private fun PlaceOption(
    row: PlaceCount,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = dimensionResource(R.dimen.min_touch_target))
                .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
                .testTag(placeOptionTag(row.key)),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = placeName(row.key), style = MaterialTheme.typography.bodyLarge)
            Text(
                text = pluralStringResource(R.plurals.place_open, row.open, row.open),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        RadioButton(selected = selected, onClick = null)
    }
}

/** The title of a screen with the back arrow before it, read out as [backLabel]. */
@Composable
internal fun ScreenHeader(
    title: String,
    backLabel: String,
    onBack: () -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) {
            Icon(painter = painterResource(R.drawable.ic_back), contentDescription = backLabel)
        }
        Text(text = title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
    }
}

/**
 * "Wo?" over "Neues Ziel" for [photos] and [decided]: [place] marked until another is tapped; "Übernehmen" hands
 * the place tapped to [onApply] and leaves.
 */
@Composable
internal fun PlacePicker(
    photos: List<Photo>,
    decided: Map<Uri, Decided>,
    places: PlaceActions,
    place: String?,
    onApply: (String?) -> Unit,
) {
    // A place as its text: rememberSaveable keeps strings across process death.
    var picked by rememberSaveable { mutableStateOf(place) }
    PlaceScreen(
        places = places,
        rows = remember(photos, decided) { placesByOpen(photos, decided) },
        chosen = picked?.let(PlaceKey::of),
        onChoose = { picked = it.text },
        onApply = {
            // "Übernehmen" is only on with a place marked, so picked holds one here.
            onApply(picked)
            places.leave()
        },
    )
}
