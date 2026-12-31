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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import android.net.Uri
import io.github.buwe.trashure.R
import io.github.buwe.trashure.photos.Decided
import io.github.buwe.trashure.photos.Photo
import io.github.buwe.trashure.photos.PlaceChoice
import io.github.buwe.trashure.photos.PlaceCount
import io.github.buwe.trashure.photos.countryOf
import io.github.buwe.trashure.photos.placesByOpen
import io.github.buwe.trashure.places.PlaceKey
import io.github.buwe.trashure.places.PlaceNames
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

/** Test tag of the path above the list of "Wo?", e.g. "Deutschland". */
const val PLACE_CRUMB_TAG = "place_crumb"

/** Test tag of the arrow › of [key] on "Wo?", one level deeper. */
fun placeDeeperTag(key: PlaceKey): String = "place_deeper:${key.text}"

/** The names from the place lists for the UI; none until provided. */
val LocalPlaceNames = staticCompositionLocalOf { PlaceNames { null } }

/** Has the names of the place lists loaded, once a screen shows a place they name. */
val LocalNeedPlaceNames = staticCompositionLocalOf<() -> Unit> { {} }

/** Test tag of "Übernehmen" on "Wo?". */
const val APPLY_PLACE_TAG = "apply_place"

/** Test tag of the answer [key] to Wo, a row on "Wo?" or the chip in "Neues Ziel"; null is "Egal". */
fun placeOptionTag(key: PlaceKey?): String = if (key == null) "place_any" else "place:${key.text}"

/**
 * The place as the user sees it: a country by its name in the language of the app, "Auf See", "Ohne Ortsangabe",
 * any other by its name in [LocalPlaceNames].
 */
@Composable
internal fun placeName(key: PlaceKey): String =
    when (key) {
        is PlaceKey.Country ->
            Locale
                .Builder()
                .setRegion(key.iso2)
                .build()
                .getDisplayCountry(Locale.forLanguageTag(stringResource(R.string.place_names_language)))
        PlaceKey.AtSea -> stringResource(R.string.place_at_sea)
        PlaceKey.NoLocation -> stringResource(R.string.place_no_location)
        else -> {
            // Shown, so needed. While the lists load, or if they cannot be read, the code stands in for the name.
            val need = LocalNeedPlaceNames.current
            LaunchedEffect(need) { need() }
            LocalPlaceNames.current.name(key) ?: key.text
        }
    }

/**
 * One level of "Wo?": the [rows] of the places [within] a country, or of all places; [chosen] marked, or the
 * country it lies in, [chosenIn], if [chosen] is on a deeper level. Tapping a row hands it to [onChoose], its
 * arrow › a country to [onDeeper].
 */
internal class PlaceList(
    val rows: List<PlaceCount>,
    val chosen: PlaceKey?,
    val within: PlaceKey.Country? = null,
    val chosenIn: PlaceKey.Country? = null,
    val onChoose: (PlaceKey) -> Unit = {},
    val onDeeper: (PlaceKey.Country) -> Unit = {},
)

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
 * "Wo?": while [PlaceActions.choice] is [PlaceChoice.Reading] the progress, once [PlaceChoice.Ready] the [list] to
 * choose one from, under the country it is in; "Übernehmen" calls [onApply]. The source of the place names stands
 * below the list. Back, by the arrow at the top or by Android's, calls [onBack]; "Nochmal versuchen" goes to
 * [places].
 */
@Composable
internal fun PlaceScreen(
    places: PlaceActions,
    list: PlaceList,
    onBack: () -> Unit,
    onApply: () -> Unit,
) {
    BackHandler(onBack = onBack)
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
        // The back label names where the step leads: "Neues Ziel" from the top, all countries from a country.
        val back = if (list.within == null) R.string.place_back else R.string.place_back_countries
        ScreenHeader(title, stringResource(back), onBack)
        list.within?.let { country ->
            // A chosen place no circle on this level shows is named on the way, so "Übernehmen" never takes an
            // unseen one.
            PlaceCrumb(country, unseen = list.chosen?.takeIf { chosen -> list.rows.none { it.key == chosen } })
        }
        Column(
            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(dimensionResource(R.dimen.goals_spacing)),
        ) {
            when (val shown = choice) {
                is PlaceChoice.Reading -> PlaceProgress(shown)
                PlaceChoice.Failed -> PlaceFailed(places.retry)
                else ->
                    list.rows.forEach { row ->
                        val country = row.key as? PlaceKey.Country
                        PlaceOption(
                            row = row,
                            selected = row.key == list.chosen,
                            onClick = { list.onChoose(row.key) },
                            onDeeper = country?.let { { list.onDeeper(it) } },
                            chosenBelow = list.chosen?.takeIf { row.key == list.chosenIn }?.let { placeName(it) },
                        )
                    }
            }
        }
        Button(
            onClick = onApply,
            enabled = choice == PlaceChoice.Ready && list.chosen != null,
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

/**
 * One place with its photos still to decide, its circle on the left; the row is the touch target to choose it,
 * apart from the arrow › that [onDeeper] puts on the right. A place chosen inside it, [chosenBelow], shows as a
 * dash in the circle and by its name after the count.
 */
@Composable
private fun PlaceOption(
    row: PlaceCount,
    selected: Boolean,
    onClick: () -> Unit,
    onDeeper: (() -> Unit)?,
    chosenBelow: String?,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(dimensionResource(R.dimen.place_option_gap)),
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = dimensionResource(R.dimen.min_touch_target))
                .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
                .testTag(placeOptionTag(row.key)),
    ) {
        if (chosenBelow == null) {
            RadioButton(selected = selected, onClick = null)
        } else {
            // Read out by the row: "nicht ausgewählt" from its state, the place inside from the count.
            Icon(
                painter = painterResource(R.drawable.ic_radio_partial),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
        }
        val name = placeName(row.key)
        val open = pluralStringResource(R.plurals.place_open, row.open, row.open)
        Column(modifier = Modifier.weight(1f)) {
            Text(text = name, style = MaterialTheme.typography.bodyLarge)
            if (chosenBelow == null) {
                Text(
                    text = open,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                val spoken = stringResource(R.string.place_chosen_below_spoken, open, chosenBelow)
                Text(
                    text = stringResource(R.string.place_chosen_below, open, chosenBelow),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.semantics { contentDescription = spoken },
                )
            }
        }
        if (onDeeper != null) {
            IconButton(onClick = onDeeper, modifier = Modifier.testTag(placeDeeperTag(row.key))) {
                Icon(
                    painter = painterResource(R.drawable.ic_deeper),
                    contentDescription = stringResource(R.string.place_deeper, name),
                )
            }
        }
    }
}

/**
 * The way to the level within [country]: its name, and the chosen place no row on the level shows, [unseen], after
 * it ("ganz" the country itself), read out as one sentence.
 */
@Composable
private fun PlaceCrumb(
    country: PlaceKey.Country,
    unseen: PlaceKey?,
) {
    val name = placeName(country)
    val primary = MaterialTheme.colorScheme.primary
    if (unseen == null) {
        Text(text = name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.testTag(PLACE_CRUMB_TAG))
        return
    }
    val chosenName = if (unseen == country) stringResource(R.string.place_whole, name) else placeName(unseen)
    val chosen = stringResource(R.string.place_crumb_chosen, chosenName)
    val spoken = stringResource(R.string.place_chosen_below_spoken, name, chosenName)
    Text(
        text =
            buildAnnotatedString {
                append(name)
                withStyle(SpanStyle(color = primary)) { append(chosen) }
            },
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.testTag(PLACE_CRUMB_TAG).semantics { contentDescription = spoken },
    )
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
    // A place as its text and the country whose provinces are shown as its code: rememberSaveable keeps strings
    // across process death.
    var picked by rememberSaveable { mutableStateOf(place) }
    var country by rememberSaveable { mutableStateOf<String?>(null) }
    val within = country?.let(PlaceKey::Country)
    val chosen = picked?.let(PlaceKey::of)
    PlaceScreen(
        places = places,
        list =
            PlaceList(
                rows = remember(photos, decided, within) { placesByOpen(photos, decided, within) },
                chosen = chosen,
                within = within,
                chosenIn = remember(chosen, photos) { countryOf(chosen, photos) },
                onChoose = { picked = it.text },
                onDeeper = { country = it.iso2 },
            ),
        // One level up; from the top out of "Wo?".
        onBack = { if (country != null) country = null else places.leave() },
        onApply = {
            // "Übernehmen" is only on with a place marked, so picked holds one here.
            onApply(picked)
            places.leave()
        },
    )
}
