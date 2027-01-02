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
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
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
import android.net.Uri
import io.github.buwe.trashure.R
import io.github.buwe.trashure.photos.Decided
import io.github.buwe.trashure.photos.Goal
import io.github.buwe.trashure.photos.Photo
import io.github.buwe.trashure.photos.PlaceChoice
import io.github.buwe.trashure.photos.PlaceCount
import io.github.buwe.trashure.photos.associateWithPlaceIn
import io.github.buwe.trashure.photos.placesByOpen
import io.github.buwe.trashure.places.holds
import io.github.buwe.trashure.places.Place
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
 * places; the [chosen] ones ticked, in the order chosen, and named by the rows that hold them, as [chosenAt], the
 * place of a photo at each, tells. Tapping a row hands it to [onChoose], its arrow › a country or province to
 * [onDeeper].
 */
internal class PlaceList(
    val rows: List<PlaceCount>,
    val chosen: Set<PlaceKey>,
    val path: List<PlaceKey.Area> = emptyList(),
    val chosenAt: Map<PlaceKey, Place> = emptyMap(),
    val onChoose: (PlaceKey) -> Unit = {},
    val onDeeper: (PlaceKey.Area) -> Unit = {},
) {
    /** The chosen places [row] holds on a level below it, in the order chosen; none if it is no area. */
    fun chosenIn(row: PlaceKey): List<PlaceKey> =
        if (row is PlaceKey.Area) {
            chosen.filter { key -> chosenAt[key]?.let { row.holds(key, it) } == true }
        } else {
            emptyList()
        }
}

/**
 * The row "Wo?" in "Neues Ziel": "Egal", the [chosen] place, "Ort wählen …"; once Android no longer asks
 * ([PlaceChoice.NoPermission]) the sentence that the permission is missing instead.
 */
@Composable
internal fun PlaceRow(
    places: PlaceActions,
    chosen: Set<PlaceKey>,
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
                label = { Text(placesTitle(chosen)) },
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
                            ticked = row.key in list.chosen,
                            onClick = { list.onChoose(row.key) },
                            onDeeper = area?.let { { list.onDeeper(it) } },
                            chosenBelow =
                                list.chosenIn(row.key).takeIf { it.isNotEmpty() }?.let { placesTitle(it, row.key) },
                        )
                    }
            }
        }
        PlaceApply(list.chosen, chosenPhotos, enabled = choice == PlaceChoice.Ready, onApply)
        Text(text = stringResource(R.string.place_source), style = MaterialTheme.typography.bodySmall)
    }
}

/**
 * "Gewählt: … · N Fotos", the [chosen] places and their [photos] still to decide, over "Übernehmen", which calls
 * [onApply]; with none ticked, or while not [enabled], it is grey.
 */
@Composable
private fun PlaceApply(
    chosen: Set<PlaceKey>,
    photos: Int,
    enabled: Boolean,
    onApply: () -> Unit,
) {
    if (chosen.isNotEmpty()) {
        Text(
            text = pluralStringResource(R.plurals.place_selected, photos, placesTitle(chosen), photos),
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
 * One place with its photos still to decide, its box on the left; the row is the touch target to tick it or take
 * the tick away, apart from the arrow › that [onDeeper] puts on the right. Places chosen inside it, [chosenBelow],
 * show by their names after the count.
 */
@Composable
private fun PlaceOption(
    row: PlaceCount,
    ticked: Boolean,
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
                .toggleable(value = ticked, role = Role.Checkbox, onValueChange = { onClick() })
                .testTag(placeOptionTag(row.key)),
    ) {
        // Read out by the row: its state from the tick, the places inside from the count.
        Checkbox(checked = ticked, onCheckedChange = null)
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
 * "Wo?" over "Neues Ziel" for [photos] and [decided]: the [places] ticked until a tap takes the tick away, a tap on
 * another place ticks it too; "Übernehmen" hands the places ticked, in the order chosen, to [onApply] and leaves.
 */
@Composable
internal fun PlacePicker(
    photos: List<Photo>,
    decided: Map<Uri, Decided>,
    places: PlaceActions,
    ticked: List<String>,
    onApply: (List<String>) -> Unit,
) {
    // The places and the areas on the path to the level shown as their texts: rememberSaveable keeps strings across
    // process death.
    var picked by rememberSaveable { mutableStateOf(ticked) }
    var areas by rememberSaveable { mutableStateOf(emptyList<String>()) }
    val path = areas.map(PlaceKey::of).filterIsInstance<PlaceKey.Area>()
    val within = path.lastOrNull()
    val chosen = picked.mapTo(LinkedHashSet(), PlaceKey::of)
    PlaceScreen(
        places = places,
        list =
            PlaceList(
                rows = remember(photos, decided, within) { placesByOpen(photos, decided, within) },
                chosen = chosen,
                path = path,
                chosenAt = remember(chosen, photos) { chosen.associateWithPlaceIn(photos) },
                onChoose = { picked = if (it.text in picked) picked - it.text else picked + it.text },
                onDeeper = { areas = areas + it.text },
            ),
        // One level up; from the top out of "Wo?".
        onBack = { if (areas.isEmpty()) places.leave() else areas = areas.dropLast(1) },
        onApply = {
            // "Übernehmen" is only on with a place ticked, so picked holds one here.
            onApply(picked)
            places.leave()
        },
        chosenPhotos = remember(chosen, photos, decided) { Goal(places = chosen).open(photos, decided).size },
    )
}
