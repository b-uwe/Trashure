package io.github.buwe.trashure.ui.photos

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import io.github.buwe.trashure.R
import io.github.buwe.trashure.photos.Decided
import io.github.buwe.trashure.photos.Goal
import io.github.buwe.trashure.photos.GoalSteps
import io.github.buwe.trashure.photos.Photo
import io.github.buwe.trashure.photos.foldersByOpen
import io.github.buwe.trashure.photos.yearRuns
import io.github.buwe.trashure.photos.yearsByOpen

/** Test tag of "+ Neues Ziel" on the start screen. */
const val NEW_GOAL_TAG = "new_goal"

/** Test tag of the number of photos the goal being made still holds. */
const val GOAL_COUNT_TAG = "goal_count"

/** Test tag of "Ziel speichern". */
const val SAVE_GOAL_TAG = "save_goal"

/** Test tag of the ⋮ menu of the saved goal. */
const val GOAL_MENU_TAG = "goal_menu"

/** Test tag of "Ziel entfernen" in that menu. */
const val REMOVE_GOAL_TAG = "remove_goal"

/** Test tag of "… N weitere", which shows every folder in place of the first few. */
const val MORE_FOLDERS_TAG = "more_folders"

/** Test tag of "älter …", which shows every year in place of the newest few. */
const val OLDER_YEARS_TAG = "older_years"

/** Test tag of the sentence that stands in for the number when the choice holds no photos still to decide. */
const val GOAL_EMPTY_TAG = "goal_empty"

/** How many folders Was offers before "… N weitere": the ones with the most photos still to decide. */
private const val FIRST_FOLDERS = 5

/** How many years Wann offers before "älter …": the newest ones with photos still to decide. */
private const val FIRST_YEARS = 3

/** Test tag of the answer [folder] to Was; null is "Alle". Apart prefixes, so no folder name meets "Alle". */
fun folderOptionTag(folder: String?): String = if (folder == null) "folder_any" else "folder:$folder"

/** Test tag of the answer [year] to Wann; null is "Egal". */
fun yearOptionTag(year: Int?): String = if (year == null) "year_any" else "year:$year"

/**
 * The goal as the user sees it: its folders, then its years as runs upward ("Screenshots 2022–2023"); without
 * either the folders or the years the other alone, without both "Alle Fotos".
 */
@Composable
internal fun goalName(goal: Goal): String {
    val folders = goal.folders.toList()
    val more = folders.size - 1
    val ofFolders =
        when (folders.size) {
            0 -> null
            1 -> folders.first()
            2 -> stringResource(R.string.goal_two_folders, folders.first(), folders.last())
            else -> pluralStringResource(R.plurals.goal_more_folders, more, folders.first(), more)
        }
    val ofYears = yearsName(goal.years).takeIf { goal.years.isNotEmpty() }
    return when {
        ofFolders != null && ofYears != null -> stringResource(R.string.goal_folders_years, ofFolders, ofYears)
        else -> ofFolders ?: ofYears ?: stringResource(R.string.goal_any)
    }
}

/** [years] upward, a run without gaps as "2022–2023", gaps with a comma: "2019, 2021–2023". */
@Composable
internal fun yearsName(years: Set<Int>): String {
    val separator = stringResource(R.string.goal_years_separator)
    val runs =
        yearRuns(years).map { run ->
            if (run.first == run.last) {
                stringResource(R.string.goal_year, run.first)
            } else {
                stringResource(R.string.goal_year_run, run.first, run.last)
            }
        }
    return runs.joinToString(separator)
}

/** "Meine Ziele" on the start screen: the saved goal with its menu, or the offer to make one. */
@Composable
internal fun MyGoals(
    goal: Goal?,
    onNew: () -> Unit,
    onRemove: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(dimensionResource(R.dimen.goals_spacing))) {
        Text(
            text = stringResource(R.string.goals_title),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.semantics { heading() },
        )
        if (goal == null) {
            Text(text = stringResource(R.string.goals_none), style = MaterialTheme.typography.bodyMedium)
            OutlinedButton(
                onClick = onNew,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = dimensionResource(R.dimen.min_touch_target))
                        .testTag(NEW_GOAL_TAG),
            ) {
                Text(stringResource(R.string.goals_new))
            }
        } else {
            GoalRow(goal, onRemove)
        }
    }
}

@Composable
private fun GoalRow(
    goal: Goal,
    onRemove: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    Surface(
        shape = RoundedCornerShape(dimensionResource(R.dimen.goal_row_corner_radius)),
        border = BorderStroke(dimensionResource(R.dimen.goal_row_border), MaterialTheme.colorScheme.primary),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(start = dimensionResource(R.dimen.goal_row_padding_start)),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text = goalName(goal), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Box {
                IconButton(onClick = { menuOpen = true }, modifier = Modifier.testTag(GOAL_MENU_TAG)) {
                    Icon(
                        painter = painterResource(R.drawable.ic_more_vert),
                        contentDescription = stringResource(R.string.goal_menu),
                    )
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.goal_remove)) },
                        onClick = {
                            menuOpen = false
                            onRemove()
                        },
                        modifier = Modifier.testTag(REMOVE_GOAL_TAG),
                    )
                }
            }
        }
    }
}

/**
 * "Neues Ziel": Was is answered by any folders on the phone or "Alle", Wann by any years or "Egal"; the number of
 * photos still to decide follows every answer at once. A choice without any cannot be saved. [onSave] gets the
 * goal, back leaves without one.
 */
@Composable
internal fun NewGoalScreen(
    photos: List<Photo>,
    decided: Map<Uri, Decided>,
    goals: GoalSteps,
    onSave: (Goal) -> Unit,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)
    var chosen by rememberSaveable { mutableStateOf(emptyList<String>()) }
    var years by rememberSaveable { mutableStateOf(emptyList<Int>()) }
    val goal = Goal(chosen.toSet(), years.toSet())
    val count = remember(photos, decided, goal) { goals.count(goal) }
    val title = stringResource(R.string.new_goal_title)
    // Only the choice scrolls: "Ziel speichern" stays at the bottom edge, however many folders there are.
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .semantics { paneTitle = title }
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(dimensionResource(R.dimen.screen_padding_horizontal)),
        verticalArrangement = Arrangement.spacedBy(dimensionResource(R.dimen.content_spacing)),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(
                    painter = painterResource(R.drawable.ic_back),
                    contentDescription = stringResource(R.string.new_goal_back),
                )
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.semantics { heading() },
            )
        }
        Column(
            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(dimensionResource(R.dimen.content_spacing)),
        ) {
            Text(text = stringResource(R.string.new_goal_what), style = MaterialTheme.typography.titleSmall)
            FolderChoice(folders = remember(photos, decided) { foldersByOpen(photos, decided) }, chosen) {
                chosen = it
            }
            Text(text = stringResource(R.string.new_goal_when), style = MaterialTheme.typography.titleSmall)
            YearChoice(years = remember(photos, decided) { yearsByOpen(photos, decided) }, years) { years = it }
            GoalCount(goal, count)
        }
        Button(
            onClick = { onSave(goal) },
            enabled = count > 0,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = dimensionResource(R.dimen.min_touch_target))
                    .testTag(SAVE_GOAL_TAG),
        ) {
            Text(stringResource(R.string.new_goal_save))
        }
    }
}

/**
 * Was: "Alle", then the first [FIRST_FOLDERS] of [folders] and "… N weitere", which shows the rest right there.
 * Folders are tapped on and off, in any number; "Alle" clears the choice.
 */
@Composable
private fun FolderChoice(
    folders: List<String>,
    chosen: List<String>,
    onChoose: (List<String>) -> Unit,
) {
    var showAll by rememberSaveable { mutableStateOf(false) }
    val hidden = if (showAll) 0 else (folders.size - FIRST_FOLDERS).coerceAtLeast(0)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(dimensionResource(R.dimen.goals_spacing))) {
        FilterChip(
            selected = chosen.isEmpty(),
            onClick = { onChoose(emptyList()) },
            label = { Text(stringResource(R.string.new_goal_any)) },
            modifier = Modifier.testTag(folderOptionTag(null)),
        )
        folders.dropLast(hidden).forEach { folder ->
            FilterChip(
                selected = folder in chosen,
                onClick = { onChoose(if (folder in chosen) chosen - folder else chosen + folder) },
                label = { Text(folder) },
                modifier = Modifier.testTag(folderOptionTag(folder)),
            )
        }
        if (hidden > 0) {
            SuggestionChip(
                onClick = { showAll = true },
                label = { Text(pluralStringResource(R.plurals.new_goal_more_folders, hidden, hidden)) },
                modifier = Modifier.testTag(MORE_FOLDERS_TAG),
            )
        }
    }
}

/**
 * Wann: "Egal", then the newest [FIRST_YEARS] of [years] and "älter …", which shows the rest right there. Years
 * are tapped on and off, in any number; "Egal" clears the choice.
 */
@Composable
private fun YearChoice(
    years: List<Int>,
    chosen: List<Int>,
    onChoose: (List<Int>) -> Unit,
) {
    var showAll by rememberSaveable { mutableStateOf(false) }
    val shown = if (showAll) years else years.take(FIRST_YEARS)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(dimensionResource(R.dimen.goals_spacing))) {
        FilterChip(
            selected = chosen.isEmpty(),
            onClick = { onChoose(emptyList()) },
            label = { Text(stringResource(R.string.new_goal_any_year)) },
            modifier = Modifier.testTag(yearOptionTag(null)),
        )
        shown.forEach { year ->
            FilterChip(
                selected = year in chosen,
                onClick = { onChoose(if (year in chosen) chosen - year else chosen + year) },
                label = { Text(stringResource(R.string.goal_year, year)) },
                modifier = Modifier.testTag(yearOptionTag(year)),
            )
        }
        if (shown.size < years.size) {
            SuggestionChip(
                onClick = { showAll = true },
                label = { Text(stringResource(R.string.new_goal_older_years)) },
                modifier = Modifier.testTag(OLDER_YEARS_TAG),
            )
        }
    }
}

/** The goal being made and how many photos it still holds, or why it holds none to save. */
@Composable
private fun GoalCount(
    goal: Goal,
    count: Int,
) {
    MessageCard(
        title = goalName(goal),
        text =
            if (count > 0) {
                pluralStringResource(R.plurals.new_goal_count, count, count)
            } else {
                stringResource(R.string.new_goal_empty)
            },
        hint = null,
        button = null,
        textTag = if (count > 0) GOAL_COUNT_TAG else GOAL_EMPTY_TAG,
    )
}
