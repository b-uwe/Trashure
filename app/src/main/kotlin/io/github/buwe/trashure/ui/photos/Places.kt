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
import androidx.compose.foundation.selection.triStateToggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.TriStateCheckbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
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
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.state.ToggleableState
import android.net.Uri
import io.github.buwe.trashure.R
import io.github.buwe.trashure.photos.Decided
import io.github.buwe.trashure.photos.Goal
import io.github.buwe.trashure.photos.Photo
import io.github.buwe.trashure.photos.PlaceChoice
import io.github.buwe.trashure.photos.PlaceCount
import io.github.buwe.trashure.photos.associateWithPlaceIn
import io.github.buwe.trashure.photos.placesByOpen
import io.github.buwe.trashure.places.PlaceKey
import io.github.buwe.trashure.places.PlaceNames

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

/** Test tag of the path above the list of "Wo?", e.g. "Deutschland › Nordrhein-Westfalen". */
const val PLACE_CRUMB_TAG = "place_crumb"

/** Test tag of the arrow › of [key] on "Wo?", one level deeper. */
fun placeDeeperTag(key: PlaceKey): String = "place_deeper:${key.text}"

/** The names from the place lists for the UI; none until provided. */
val LocalPlaceNames = staticCompositionLocalOf { PlaceNames { null } }

/** Has the names of the place lists loaded, once a screen shows a place they name. */
val LocalNeedPlaceNames = staticCompositionLocalOf<() -> Unit> { {} }

/** Test tag of the chip of the chosen places in the row "Wo?" of "Neues Ziel". */
const val CHOSEN_PLACES_TAG = "chosen_places"

/** Test tag of the line "Gewählt: … · N Fotos" above "Übernehmen" on "Wo?". */
const val SELECTED_PLACES_TAG = "selected_places"

/** Test tag of "Übernehmen" on "Wo?". */
const val APPLY_PLACE_TAG = "apply_place"

/** Test tag of the answer [key] to Wo, a row on "Wo?" or the chip in "Neues Ziel"; null is "Egal". */
fun placeOptionTag(key: PlaceKey?): String = if (key == null) "place_any" else "place:${key.text}"

/**
 * One level of "Wo?": the [rows] of the places within the last area of [path], a country or a province, or of all
 * places; ticked as [selection] tells, and named by the rows that hold them. Tapping a row hands it to [onChoose],
 * its arrow › a country or province to [onDeeper].
 */
internal class PlaceList(
    val rows: List<PlaceCount>,
    val selection: PlaceSelection,
    val path: List<PlaceKey.Area> = emptyList(),
    val onChoose: (PlaceKey) -> Unit = {},
    val onDeeper: (PlaceKey.Area) -> Unit = {},
)

/**
 * The row "Wo?" in "Neues Ziel": "Egal", the [chosen] place, "Ort wählen …"; once Android no longer asks
 * ([PlaceChoice.NoPermission]) the sentence that the permission is missing instead.
 */
@Composable
internal fun PlaceRow(
    places: PlaceActions,
    chosen: Set<PlaceKey>,
    without: Map<PlaceKey, Set<PlaceKey>>,
    onAny: () -> Unit,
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
            selected = chosen.isEmpty(),
            onClick = onAny,
            label = { Text(stringResource(R.string.new_goal_any_place)) },
            modifier = Modifier.testTag(placeOptionTag(null)),
        )
        if (chosen.isNotEmpty()) {
            FilterChip(
                selected = true,
                onClick = {},
                label = { Text(placesTitle(chosen, without)) },
                modifier = Modifier.testTag(CHOSEN_PLACES_TAG),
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
 * tick places in, under the way to its level; above "Übernehmen", which calls [onApply], the places ticked and their
 * [chosenPhotos] still to decide. The source of the place names stands below the list. Back, by the arrow at the top
 * or by Android's, calls [onBack]; "Nochmal versuchen" goes to [places].
 */
@Composable
internal fun PlaceScreen(
    places: PlaceActions,
    list: PlaceList,
    onBack: () -> Unit,
    onApply: () -> Unit,
    chosenPhotos: Int = 0,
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
        // The back label names where the step leads: "Neues Ziel" from the top, all countries from a country, the
        // country from a province.
        val back =
            when (list.path.size) {
                0 -> stringResource(R.string.place_back)
                1 -> stringResource(R.string.place_back_countries)
                else -> stringResource(R.string.place_back_to, placeName(list.path[list.path.size - 2]))
            }
        ScreenHeader(title, back, onBack)
        if (list.path.isNotEmpty()) PlaceCrumb(list.path)
        Column(
            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(dimensionResource(R.dimen.goals_spacing)),
        ) {
            when (val shown = choice) {
                is PlaceChoice.Reading -> PlaceProgress(shown)
                PlaceChoice.Failed -> PlaceFailed(places.retry)
                else ->
                    list.rows.forEach { row ->
                        val area = row.key as? PlaceKey.Area
                        PlaceOption(
                            row = row,
                            state = list.selection.state(row.key, list.path),
                            onClick = { list.onChoose(row.key) },
                            onDeeper = area?.let { { list.onDeeper(it) } },
                            hint = placeHint(list.selection, row.key),
                        )
                    }
            }
        }
        PlaceApply(list.selection, chosenPhotos, enabled = choice == PlaceChoice.Ready, onApply)
        Text(text = stringResource(R.string.place_source), style = MaterialTheme.typography.bodySmall)
    }
}

/**
 * "Gewählt: … · N Fotos", the places of [selection] and their [photos] still to decide, over "Übernehmen", which
 * calls [onApply]; with none ticked, or while not [enabled], it is grey.
 */
@Composable
private fun PlaceApply(
    selection: PlaceSelection,
    photos: Int,
    enabled: Boolean,
    onApply: () -> Unit,
) {
    val chosen = selection.chosen
    if (chosen.isNotEmpty()) {
        Text(
            text =
                pluralStringResource(
                    R.plurals.place_selected,
                    photos,
                    placesTitle(chosen, selection.without),
                    photos,
                ),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.testTag(SELECTED_PLACES_TAG),
        )
    }
    Button(
        onClick = onApply,
        enabled = enabled && chosen.isNotEmpty(),
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = dimensionResource(R.dimen.min_touch_target))
                .testTag(APPLY_PLACE_TAG),
    ) {
        Text(stringResource(R.string.place_apply))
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
 * One place with its photos still to decide, its box on the left, ticked, empty or, for an area with places chosen
 * inside or taken out, a dash, as [state] tells; the row is the touch target to tap it, apart from the arrow › that
 * [onDeeper] puts on the right. The [hint] stands after the count.
 */
@Composable
private fun PlaceOption(
    row: PlaceCount,
    state: ToggleableState,
    onClick: () -> Unit,
    onDeeper: (() -> Unit)?,
    hint: PlaceHint?,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(dimensionResource(R.dimen.place_option_gap)),
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = dimensionResource(R.dimen.min_touch_target))
                .triStateToggleable(state = state, role = Role.Checkbox, onClick = onClick)
                .testTag(placeOptionTag(row.key)),
    ) {
        // Read out by the row: its state from the box (on, off or a dash), the places inside from the count.
        TriStateCheckbox(state = state, onClick = null)
        val name = placeName(row.key)
        val open = pluralStringResource(R.plurals.place_open, row.open, row.open)
        Column(modifier = Modifier.weight(1f)) {
            Text(text = name, style = MaterialTheme.typography.bodyLarge)
            if (hint == null) {
                Text(
                    text = open,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                val spoken = stringResource(hint.spoken, open, hint.names)
                Text(
                    text = stringResource(hint.shown, open, hint.names),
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
                    // A country leads to its provinces, a province to its cities.
                    contentDescription =
                        stringResource(
                            if (row.key is PlaceKey.Province) R.string.place_deeper_cities else R.string.place_deeper,
                            name,
                        ),
                )
            }
        }
    }
}

/** The way to the level, the names of [path] ("Deutschland › Nordrhein-Westfalen"), read out as one sentence. */
@Composable
private fun PlaceCrumb(path: List<PlaceKey.Area>) {
    val names = path.map { placeName(it) }
    val name = names.drop(1).fold(names.first()) { way, next -> stringResource(R.string.place_path, way, next) }
    // Read out as a sentence with commas: TalkBack would speak the arrows ›.
    val spoken =
        names.drop(1).fold(names.first()) { way, next -> stringResource(R.string.place_path_spoken, way, next) }
    Text(
        text = name,
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.testTag(PLACE_CRUMB_TAG).semantics { contentDescription = spoken },
    )
}

/**
 * The places of a goal as their texts: the [chosen] ones, in the order chosen, and the ones taken out of them,
 * [without], each as the text of the area it is taken out of, [OWNER_SEPARATOR] and its own; as strings they last
 * across process death.
 */
internal data class PlacesPicked(
    val chosen: List<String> = emptyList(),
    val without: List<String> = emptyList(),
) {
    companion object {
        /** Keeps the places across process death as two lists of strings. */
        const val OWNER_SEPARATOR = ">"

        /** The places of [selection] as texts. */
        fun of(selection: PlaceSelection) =
            PlacesPicked(
                selection.chosen.map(PlaceKey::text),
                selection.without.flatMap { (area, out) -> out.map { area.text + OWNER_SEPARATOR + it.text } },
            )

        val Saver: Saver<PlacesPicked, Any> =
            listSaver({ listOf(it.chosen, it.without) }, { PlacesPicked(it[0], it[1]) })
    }

    /** The goal with these places and nothing else chosen. */
    val goal: Goal
        get() =
            Goal(
                places = chosen.mapTo(LinkedHashSet(), PlaceKey::of),
                without =
                    without.groupBy(
                        { PlaceKey.of(it.substringBefore(OWNER_SEPARATOR)) },
                        { PlaceKey.of(it.substringAfter(OWNER_SEPARATOR)) },
                    ).mapValues { it.value.toSet() },
            )
}

/**
 * "Wo?" over "Neues Ziel" for [photos] and [decided]: the places [ticked] as a tap on a row changes them, see
 * [PlaceSelection.tap]; "Übernehmen" hands the places ticked to [onApply] and leaves.
 */
@Composable
internal fun PlacePicker(
    photos: List<Photo>,
    decided: Map<Uri, Decided>,
    places: PlaceActions,
    ticked: PlacesPicked,
    onApply: (PlacesPicked) -> Unit,
) {
    // The places and the areas on the path to the level shown as their texts: rememberSaveable keeps strings across
    // process death.
    var picked by rememberSaveable(stateSaver = PlacesPicked.Saver) { mutableStateOf(ticked) }
    var areas by rememberSaveable { mutableStateOf(emptyList<String>()) }
    val path = areas.map(PlaceKey::of).filterIsInstance<PlaceKey.Area>()
    val within = path.lastOrNull()
    val goal = picked.goal
    val selection =
        remember(goal, photos) {
            val places = goal.places + goal.without.values.flatten()
            PlaceSelection(goal.places, goal.without, places.associateWithPlaceIn(photos))
        }
    PlaceScreen(
        places = places,
        list =
            PlaceList(
                rows = remember(photos, decided, within) { placesByOpen(photos, decided, within) },
                selection = selection,
                path = path,
                onChoose = {
                    picked = PlacesPicked.of(selection.tap(it, path))
                },
                onDeeper = { areas = areas + it.text },
            ),
        // One level up; from the top out of "Wo?".
        onBack = { if (areas.isEmpty()) places.leave() else areas = areas.dropLast(1) },
        onApply = {
            // "Übernehmen" is only on with a place ticked, so picked holds one here.
            onApply(picked)
            places.leave()
        },
        chosenPhotos = remember(goal, photos, decided) { goal.open(photos, decided).size },
    )
}
