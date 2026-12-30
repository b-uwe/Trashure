package io.github.buwe.trashure.ui.photos

import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.buwe.trashure.R
import io.github.buwe.trashure.photos.Decided
import io.github.buwe.trashure.photos.Decision
import io.github.buwe.trashure.photos.Goal
import io.github.buwe.trashure.photos.GoalSize
import io.github.buwe.trashure.photos.MemorySortingStore
import io.github.buwe.trashure.photos.NeverAskedStore
import io.github.buwe.trashure.photos.Photo
import io.github.buwe.trashure.photos.PhotoAccessViewModel
import io.github.buwe.trashure.photos.RecordingPhotoTrash
import io.github.buwe.trashure.photos.SavedGoal
import io.github.buwe.trashure.photos.Sorting
import io.github.buwe.trashure.photos.noPlaces
import io.github.buwe.trashure.photos.photo
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Promises of PR 9, part 1 (page rev 13): "Neues Ziel" asks Was and at once shows how many photos are still
 * to decide (promise 2). A saved goal waits on the start; its round takes every open photo of the goal
 * (promise 3). "Ziel entfernen" removes only the goal (D). PR 10, item 1 (page rev 6): a pause shows the goals too.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
// A common phone: Robolectric's default 320x470dp leaves "Meine Ziele" no room under the fixed start card.
@Config(qualifiers = "w360dp-h780dp")
class GoalsScreenTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    // Ids 0..13 in Camera, ids 14..15 in Screenshots.
    private val library =
        List(CAMERA_PHOTOS + SCREENSHOTS) {
            photo(it).copy(folder = if (it < CAMERA_PHOTOS) CAMERA else SCREENSHOTS_FOLDER)
        }

    private val sortingStore = MemorySortingStore()
    private lateinit var viewModel: PhotoAccessViewModel

    private fun show(photos: List<Photo> = library) {
        val trash = RecordingPhotoTrash()
        viewModel =
            PhotoAccessViewModel({ photos }, NeverAskedStore(), Dispatchers.Unconfined, sortingStore, trash, noPlaces())
        viewModel.refresh(granted = true, rationale = false)
        rule.setContent { PhotoAccessRoute(viewModel, appDataReset = {}, thumbnailLoader = NoThumbnails) }
        rule.waitForIdle()
    }

    private fun tapTag(tag: String) {
        rule.onNodeWithTag(tag).performScrollTo().performClick()
        rule.waitForIdle()
    }

    /** "Ziel speichern" stays at the bottom edge, outside the scrolling choice, so it is tapped as it is. */
    private fun saveGoal() {
        rule.onNodeWithTag(SAVE_GOAL_TAG).performClick()
        rule.waitForIdle()
    }

    private fun countShows(count: Int) =
        rule.onNodeWithTag(GOAL_COUNT_TAG).assert(hasText(count.toString(), substring = true))

    private fun startButton(count: Int) =
        rule.activity.resources.getQuantityString(R.plurals.first_start_button, count, count)

    // Promises 2 and 3: the number follows the answer at once; the saved goal waits on the start, and its
    // round holds all its open photos, more than ten.
    @Test
    fun aNewGoalCountsAtOnceAndItsRoundTakesAllItsPhotos() {
        show()
        tapTag(NEW_GOAL_TAG)
        countShows(CAMERA_PHOTOS + SCREENSHOTS)

        tapTag(folderOptionTag(CAMERA))
        countShows(CAMERA_PHOTOS)
        tapTag(folderOptionTag(null))
        countShows(CAMERA_PHOTOS + SCREENSHOTS)
        tapTag(folderOptionTag(CAMERA))

        saveGoal()
        rule.onAllNodesWithTag(ROUND_PHOTO_TAG).assertCountEquals(0)
        rule.onNodeWithText(startButton(CAMERA_PHOTOS)).performScrollTo().performClick()
        rule.waitForIdle()

        assertEquals(library.take(CAMERA_PHOTOS), viewModel.round.value?.photos)
    }

    // PR 12, item 2: "Wie groß?" narrows the folder chosen, the goal's name states the size and the number follows
    // at once; the saved goal's round
    // takes exactly its big photos.
    @Test
    fun aSizeWithAFolderCountsAtOnceAndMakesTheRound() {
        val sized = library.mapIndexed { id, shot -> shot.copy(size = if (id % 2 == 0) TEN_MB else TEN_MB - 1) }
        val ofGoal = sized.filter { it.folder == CAMERA && it.size >= TEN_MB }
        show(sized)
        tapTag(NEW_GOAL_TAG)
        tapTag(folderOptionTag(CAMERA))
        tapTag(sizeOptionTag(GoalSize.FROM_5_MB))
        shows(text(R.string.goal_from_5_mb))
        tapTag(sizeOptionTag(GoalSize.FROM_10_MB))
        shows(text(R.string.goal_from_10_mb))
        countShows(ofGoal.size)
        tapTag(sizeOptionTag(GoalSize.ANY))
        countShows(CAMERA_PHOTOS)
        tapTag(sizeOptionTag(GoalSize.FROM_10_MB))

        saveGoal()
        rule.onNodeWithText(startButton(ofGoal.size)).performScrollTo().performClick()
        rule.waitForIdle()

        assertEquals(ofGoal, viewModel.round.value?.photos)
    }

    // D: "Ziel entfernen" in the goal's menu leaves the start as without a goal: ten photos in order.
    @Test
    fun removingTheGoalLeadsBackToTenPhotos() {
        show()
        tapTag(NEW_GOAL_TAG)
        tapTag(folderOptionTag(SCREENSHOTS_FOLDER))
        saveGoal()
        rule.onNodeWithText(startButton(SCREENSHOTS)).assertExists()

        tapTag(GOAL_MENU_TAG)
        tapTag(REMOVE_GOAL_TAG)

        rule.onAllNodesWithTag(GOAL_MENU_TAG).assertCountEquals(0)
        rule.onNodeWithText(startButton(TEN)).assertExists()
    }

    private fun text(
        id: Int,
        vararg args: Any,
    ) = rule.activity.getString(id, *args)

    private fun pauseRound() {
        rule.onNodeWithContentDescription(text(R.string.round_close)).performClick()
        rule.waitForIdle()
    }

    // PR 10, item 1, "Erst fortsetzen": a pause without a goal offers a new one; it waits behind the round.
    @Test
    fun aGoalMadeInAPauseWaitsBehindTheRound() {
        show()
        rule.onNodeWithText(startButton(TEN)).performScrollTo().performClick()
        rule.waitForIdle()
        pauseRound()

        tapTag(NEW_GOAL_TAG)
        tapTag(folderOptionTag(SCREENSHOTS_FOLDER))
        saveGoal()
        rule.onNodeWithText(text(R.string.paused_resume)).performScrollTo().performClick()
        rule.waitForIdle()

        assertEquals(library.take(TEN), viewModel.round.value?.photos)
    }

    // PR 10, item 1: a pause with a goal shows it with ⋮; "Ziel entfernen" ends the round on
    // "Runde geschafft" with its Trash and the bin button, as at any round's end.
    @Test
    fun removingTheGoalInAPauseShowsTheRoundDone() {
        show()
        tapTag(NEW_GOAL_TAG)
        tapTag(folderOptionTag(SCREENSHOTS_FOLDER))
        saveGoal()
        rule.onNodeWithText(startButton(SCREENSHOTS)).performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithText(text(R.string.round_trash)).performClick()
        rule.waitForIdle()
        pauseRound()
        // PR 11, item 2a (UX FINAL, page rev 8): "+ Neues Ziel" stays in the pause too, goals have no limit.
        rule.onAllNodesWithTag(NEW_GOAL_TAG).assertCountEquals(1)

        tapTag(GOAL_MENU_TAG)
        tapTag(REMOVE_GOAL_TAG)

        rule.onAllNodesWithTag(DONE_TILE_TAG).assertCountEquals(1)
        rule.onNodeWithTag(DONE_TRASH_TAG).assertExists()
    }

    // PR 10, items 1 to 3 with many data: "Ziel speichern" stays at the bottom edge, reachable without
    // scrolling, even on a small phone; "… weitere" shows every folder and "älter …" every year in the same
    // place, no new screen.
    @Test
    @Config(qualifiers = "w320dp-h470dp")
    fun saveStaysInReachWithManyFoldersAndYears() {
        show(List(MANY_FOLDERS) { photo(it).copy(folder = folderName(it), year = FIRST_YEAR + it) })
        tapTag(NEW_GOAL_TAG)
        rule.onNodeWithTag(SAVE_GOAL_TAG).assertIsDisplayed()

        tapTag(MORE_FOLDERS_TAG)
        tapTag(OLDER_YEARS_TAG)

        rule.onAllNodesWithTag(MORE_FOLDERS_TAG).assertCountEquals(0)
        rule.onAllNodesWithTag(OLDER_YEARS_TAG).assertCountEquals(0)
        (0 until MANY_FOLDERS).forEach { rule.onNodeWithTag(folderOptionTag(folderName(it))).performScrollTo() }
        (0 until MANY_FOLDERS).forEach { rule.onNodeWithTag(yearOptionTag(FIRST_YEAR + it)).performScrollTo() }
        rule.onNodeWithTag(SAVE_GOAL_TAG).assertIsDisplayed()
        val title = text(R.string.new_goal_title)
        rule.onNode(SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, title)).assertExists()
    }

    // Folder k holds k + 1 photos: folder 7 the most, folder 0 the fewest.
    private val byFolder =
        (0 until FOLDERS)
            .flatMap { k -> List(k + 1) { folderName(k) } }
            .mapIndexed { i, folder -> photo(i).copy(folder = folder) }

    private fun folderName(k: Int) = "Ordner $k"

    /** The start shows [name] at least once: the goal's card is not its only place. */
    private fun shows(name: String) = rule.onAllNodes(hasText(name, substring = true)).onFirst().assertExists()

    // PR 10, item 2: under "Was?" stand "Alle" and the 5 folders with the most photos still open; a folder all
    // decided gives way; the rest waits behind "… weitere".
    @Test
    fun theFiveFoldersWithTheMostOpenPhotosComeFirst() {
        val done = byFolder.filter { it.folder == folderName(FOLDERS - 1) }
        val treasure = done.associate { it.uri to Decided(Decision.TREASURE, it.dateModified, it.size) }
        sortingStore.sorting = Sorting.EMPTY.copy(decided = treasure)
        show(byFolder + photo(byFolder.size).copy(folder = null))
        tapTag(NEW_GOAL_TAG)

        // A photo in no folder makes no choice of its own: "Alle" is the only option without a folder.
        rule.onAllNodesWithTag(folderOptionTag(null)).assertCountEquals(1)
        (2..6).forEach { rule.onNodeWithTag(folderOptionTag(folderName(it))).assertExists() }
        listOf(0, 1, 7).forEach { rule.onAllNodesWithTag(folderOptionTag(folderName(it))).assertCountEquals(0) }
        rule.onNodeWithTag(MORE_FOLDERS_TAG).assertExists()
    }

    // PR 10, item 2: any number of folders can be tapped on and off, TalkBack hears each as chosen; the number
    // and the round hold the photos of all of them; the goal's name gives both folders.
    @Test
    fun severalFoldersTogetherMakeTheGoal() {
        show(byFolder)
        tapTag(NEW_GOAL_TAG)

        tapTag(folderOptionTag(folderName(6)))
        tapTag(folderOptionTag(folderName(4)))
        tapTag(folderOptionTag(folderName(5)))
        tapTag(folderOptionTag(folderName(4)))

        rule.onNodeWithTag(folderOptionTag(folderName(4))).assertIsNotSelected()
        rule.onNodeWithTag(folderOptionTag(folderName(6))).assertIsSelected()
        rule.onNodeWithTag(folderOptionTag(folderName(5))).assertIsSelected()
        rule.onNodeWithTag(folderOptionTag(null)).assertIsNotSelected()
        countShows(7 + 6)
        saveGoal()
        shows(folderName(6))
        shows(folderName(5))
        rule.onNodeWithText(startButton(7 + 6)).performScrollTo().performClick()
        rule.waitForIdle()

        val ofGoal = byFolder.filter { it.folder in setOf(folderName(5), folderName(6)) }
        assertEquals(ofGoal, viewModel.round.value?.photos)
    }

    // PR 10, item 2: from three folders on the name stays short, the first folder chosen and how many more,
    // never an endless list of names.
    @Test
    fun aGoalOfThreeFoldersNamesOnlyTheFirst() {
        show(byFolder)
        tapTag(NEW_GOAL_TAG)
        listOf(6, 5, 4).forEach { tapTag(folderOptionTag(folderName(it))) }

        saveGoal()

        shows(folderName(6))
        rule.onAllNodes(hasText(folderName(4), substring = true)).assertCountEquals(0)
    }

    // PR 10, item 2: "Alle" clears the choice: the number is every open photo again, the goal takes them all.
    @Test
    fun allClearsTheChoice() {
        show(byFolder)
        tapTag(NEW_GOAL_TAG)
        tapTag(folderOptionTag(folderName(6)))
        tapTag(folderOptionTag(folderName(5)))

        tapTag(folderOptionTag(null))

        rule.onNodeWithTag(folderOptionTag(folderName(6))).assertIsNotSelected()
        countShows(byFolder.size)
        saveGoal()
        assertEquals(listOf(Goal()), viewModel.savedGoals.value.map { it.goal })
    }

    // Ids 0..11: two photos in each year from 2019 to 2024, Camera first, then Screenshots.
    private val byYear =
        (0 until YEARS * 2).map { i ->
            photo(i).copy(folder = if (i % 2 == 0) CAMERA else SCREENSHOTS_FOLDER, year = FIRST_SHOWN + i / 2)
        }

    private fun ofYears(vararg years: Int) = byYear.filter { it.year in years.toSet() }

    // PR 10, item 3: under "Wann?" stand "Egal", chosen at first, and the 3 newest years with photos still open;
    // a year all decided gives way; the rest waits behind "älter …" and shows in the same place.
    @Test
    fun theThreeNewestYearsWithOpenPhotosComeFirst() {
        val done = ofYears(FIRST_SHOWN + 4).associate { it.uri to Decided(Decision.TRASH, it.dateModified, it.size) }
        sortingStore.sorting = Sorting.EMPTY.copy(decided = done)
        show(byYear)
        tapTag(NEW_GOAL_TAG)

        rule.onNodeWithTag(yearOptionTag(null)).assertIsSelected()
        listOf(5, 3, 2).forEach { rule.onNodeWithTag(yearOptionTag(FIRST_SHOWN + it)).assertExists() }
        listOf(4, 1, 0).forEach { rule.onAllNodesWithTag(yearOptionTag(FIRST_SHOWN + it)).assertCountEquals(0) }

        tapTag(OLDER_YEARS_TAG)

        listOf(1, 0).forEach { rule.onNodeWithTag(yearOptionTag(FIRST_SHOWN + it)).assertExists() }
        rule.onAllNodesWithTag(yearOptionTag(FIRST_SHOWN + 4)).assertCountEquals(0)
    }

    // PR 10, item 3: with no more than 3 years there is nothing older to show.
    @Test
    fun fewYearsNeedNoOlder() {
        show(ofYears(FIRST_SHOWN, FIRST_SHOWN + 1, FIRST_SHOWN + 2))
        tapTag(NEW_GOAL_TAG)

        rule.onAllNodesWithTag(OLDER_YEARS_TAG).assertCountEquals(0)
    }

    // PR 10, item 3: years are tapped on and off like folders and narrow the folders chosen; the round takes
    // exactly those photos, and its head names the goal: the folder, then the years as runs upward.
    @Test
    fun severalYearsWithAFolderMakeTheGoalAndNameTheRound() {
        val years = setOf(FIRST_SHOWN + 5, FIRST_SHOWN + 2, FIRST_SHOWN + 3)
        show(byYear)
        tapTag(NEW_GOAL_TAG)
        tapTag(folderOptionTag(CAMERA))
        tapTag(OLDER_YEARS_TAG)
        (years + (FIRST_SHOWN + 1)).forEach { tapTag(yearOptionTag(it)) }
        tapTag(yearOptionTag(FIRST_SHOWN + 1))

        years.forEach { rule.onNodeWithTag(yearOptionTag(it)).assertIsSelected() }
        rule.onNodeWithTag(yearOptionTag(FIRST_SHOWN + 1)).assertIsNotSelected()
        rule.onNodeWithTag(yearOptionTag(null)).assertIsNotSelected()
        val ofGoal = byYear.filter { it.folder == CAMERA && it.year in years }
        countShows(ofGoal.size)
        saveGoal()
        rule.onNodeWithText(startButton(ofGoal.size)).performScrollTo().performClick()
        rule.waitForIdle()

        assertEquals(ofGoal, viewModel.round.value?.photos)
        val ofYears =
            listOf(
                text(R.string.goal_year_run, FIRST_SHOWN + 2, FIRST_SHOWN + 3),
                text(R.string.goal_year, FIRST_SHOWN + 5),
            ).joinToString(text(R.string.goal_years_separator))
        rule.onNodeWithTag(ROUND_GOAL_TAG).assert(hasText(text(R.string.goal_folders_years, CAMERA, ofYears)))
    }

    // PR 10, item 3: "Egal" clears the years; a goal of years alone is named by its years only.
    @Test
    fun egalClearsTheYearsAndYearsAloneNameTheRound() {
        show(byYear)
        tapTag(NEW_GOAL_TAG)
        tapTag(yearOptionTag(FIRST_SHOWN + 5))
        tapTag(yearOptionTag(null))

        rule.onNodeWithTag(yearOptionTag(FIRST_SHOWN + 5)).assertIsNotSelected()
        countShows(byYear.size)

        tapTag(yearOptionTag(FIRST_SHOWN + 4))
        saveGoal()
        rule.onNodeWithText(startButton(2)).performScrollTo().performClick()
        rule.waitForIdle()

        rule.onNodeWithTag(ROUND_GOAL_TAG).assert(hasText(text(R.string.goal_year, FIRST_SHOWN + 4)))
    }

    // PR 10, item 3: a choice without photos still to decide cannot be saved and says why; any change that
    // brings photos back makes it savable again.
    @Test
    fun aChoiceWithoutOpenPhotosCannotBeSaved() {
        val done = ofYears(FIRST_SHOWN + 5).associate { it.uri to Decided(Decision.TREASURE, it.dateModified, it.size) }
        sortingStore.sorting = Sorting.EMPTY.copy(decided = done)
        show(byYear.filter { it.folder == CAMERA || it.year == FIRST_SHOWN + 5 })
        tapTag(NEW_GOAL_TAG)
        tapTag(folderOptionTag(SCREENSHOTS_FOLDER))

        // The sentence stands instead of the number (FINAL rev 8), never a bare "0".
        rule.onAllNodesWithTag(GOAL_COUNT_TAG).assertCountEquals(0)
        rule.onNodeWithTag(GOAL_EMPTY_TAG).assertExists()
        rule.onNodeWithTag(SAVE_GOAL_TAG).assertIsNotEnabled()

        tapTag(folderOptionTag(CAMERA))

        rule.onAllNodesWithTag(GOAL_EMPTY_TAG).assertCountEquals(0)
        countShows(YEARS - 1)
        rule.onNodeWithTag(SAVE_GOAL_TAG).assertIsEnabled()
    }

    private fun goalProgress(
        done: Int,
        total: Int,
    ) = rule.activity.resources.getQuantityString(R.plurals.goal_progress, total, done, total)

    private fun tapText(id: Int) {
        rule.onNodeWithText(text(id)).performClick()
        rule.waitForIdle()
    }

    // PR 11, item 1 (page rev 6): "Meine Ziele" shows "x von y" from "0 von 2" on; once through, the goal keeps
    // its tick and the start says "Ziel geschafft!" until the next round of ten begins.
    @Test
    fun aGoalShowsItsProgressAndIsCheeredOnceThrough() {
        show()
        tapTag(NEW_GOAL_TAG)
        tapTag(folderOptionTag(SCREENSHOTS_FOLDER))
        saveGoal()
        rule.onNodeWithTag(GOAL_PROGRESS_TAG, useUnmergedTree = true).assert(hasText(goalProgress(0, SCREENSHOTS)))
        rule.onAllNodesWithTag(GOAL_DONE_TAG, useUnmergedTree = true).assertCountEquals(0)

        rule.onNodeWithText(startButton(SCREENSHOTS)).performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithText(text(R.string.round_trash)).performClick()
        rule.onNodeWithText(text(R.string.round_treasure)).performClick()
        rule.waitForIdle()
        tapText(R.string.round_done_button)

        rule.onNodeWithTag(GOAL_FINISHED_TAG).assertExists()
        rule
            .onNodeWithTag(GOAL_PROGRESS_TAG, useUnmergedTree = true)
            .assert(hasText(goalProgress(SCREENSHOTS, SCREENSHOTS)))
        rule.onNodeWithTag(GOAL_DONE_TAG, useUnmergedTree = true).assertExists()

        rule.onNodeWithText(startButton(TEN)).performScrollTo().performClick()
        rule.waitForIdle()
        pauseRound()

        rule.onAllNodesWithTag(GOAL_FINISHED_TAG).assertCountEquals(0)
        rule.onNodeWithTag(GOAL_DONE_TAG, useUnmergedTree = true).assertExists()
    }

    // PR 11, item 1 (page rev 5, "Name über volle Breite"): in the round's head the goal's name takes the whole
    // row between ✕ and the count, the bar sits in its own row below; a name that fits there is never cut, and
    // the count is never cut either.
    @Test
    fun theGoalsNameTakesTheWholeRowAboveTheBar() {
        show(library.map { if (it.folder == SCREENSHOTS_FOLDER) it.copy(folder = LONG_FOLDER) else it })
        tapTag(NEW_GOAL_TAG)
        tapTag(folderOptionTag(LONG_FOLDER))
        saveGoal()
        rule.onNodeWithText(startButton(SCREENSHOTS)).performScrollTo().performClick()
        rule.waitForIdle()

        val name = rule.onNodeWithTag(ROUND_GOAL_TAG)
        name.assert(hasText(LONG_FOLDER))
        assertFalse(name.cut())
        val count = rule.onNodeWithText(roundProgress(1, SCREENSHOTS))
        assertFalse(count.cut())
        val bar = rule.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo))
        assertTrue(bar.boundsInRoot().top >= name.boundsInRoot().bottom)
    }

    private fun roundProgress(
        position: Int,
        total: Int,
    ) = rule.activity.resources.getQuantityString(R.plurals.round_progress, total, position, total)

    /** True if the text ends in "…": its line was cut to fit. */
    private fun SemanticsNodeInteraction.cut(): Boolean {
        val layouts = mutableListOf<TextLayoutResult>()
        val laidOut = fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
        check(laidOut == true)
        return layouts.single().isLineEllipsized(0)
    }

    private fun SemanticsNodeInteraction.boundsInRoot() = fetchSemanticsNode().boundsInRoot

    private fun goalRow(index: Int) = rule.onAllNodesWithTag(GOAL_ROW_TAG)[index]

    private fun goalNext(
        name: String,
        count: Int,
    ) = rule.activity.resources.getQuantityString(R.plurals.goal_next_text, count, name, count)

    private fun goals(vararg goals: Goal) {
        sortingStore.sorting = Sorting.EMPTY.copy(goals = goals.map { SavedGoal(it) })
    }

    // PR 11, item 2a with many data: goals line up without limit, the newest at the bottom; "+ Neues Ziel" stays
    // reachable below a list longer than the screen.
    @Test
    @Config(qualifiers = "w320dp-h470dp")
    fun aNewGoalStaysReachableBelowManyGoals() {
        val photos = List(MANY_GOALS) { photo(it).copy(year = FIRST_YEAR + it) }
        goals(*Array(MANY_GOALS) { Goal(years = setOf(FIRST_YEAR + it)) })
        show(photos)

        rule.onAllNodesWithTag(GOAL_ROW_TAG).assertCountEquals(MANY_GOALS)
        tapTag(NEW_GOAL_TAG)

        val title = text(R.string.new_goal_title)
        rule.onNode(SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, title)).assertExists()
    }

    // PR 11, item 2a (Uwe: „Ich tippe das Ziel an“): the goal tapped is the active one, TalkBack hears it as
    // chosen, the others not; the start offers its round.
    @Test
    fun theGoalTappedIsChosenAndGivesTheRound() {
        goals(Goal(setOf(SCREENSHOTS_FOLDER)), Goal(setOf(CAMERA)))
        show()
        goalRow(0).assertIsSelected()

        goalRow(1).performScrollTo().performClick()
        rule.waitForIdle()

        goalRow(0).assertIsNotSelected()
        goalRow(1).assertIsSelected()
        rule.onNodeWithText(startButton(CAMERA_PHOTOS)).assertExists()
    }

    // PR 11, item 2a (UX FINAL, page rev 8): once its round is through, the card names the goal of that round,
    // below it "Weiter mit <Name>: N Fotos." of the goal now on top.
    @Test
    fun theCardNamesTheRoundsGoalAndWhatComesNext() {
        goals(Goal(setOf(SCREENSHOTS_FOLDER)), Goal(setOf(CAMERA)))
        show()
        rule.onNodeWithText(startButton(SCREENSHOTS)).performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithText(text(R.string.round_trash)).performClick()
        rule.onNodeWithText(text(R.string.round_treasure)).performClick()
        rule.waitForIdle()
        tapText(R.string.round_done_button)

        rule.onNode(hasTestTag(GOAL_FINISHED_TAG) and hasText(SCREENSHOTS_FOLDER, substring = true)).assertExists()
        rule.onNodeWithTag(GOAL_NEXT_TAG).assert(hasText(goalNext(CAMERA, CAMERA_PHOTOS)))
    }

    // PR 11, device test (page rev 10, Uwe: „A endet mit Papierkorb-Dialog“): another goal tapped in a pause ends
    // the paused round on "Runde geschafft"; back at the start the goal tapped is ready, nothing to continue.
    @Test
    fun aGoalTappedInAPauseEndsThePausedRoundAndIsReadyNext() {
        goals(Goal(setOf(SCREENSHOTS_FOLDER)), Goal(setOf(CAMERA)))
        show()
        rule.onNodeWithText(startButton(SCREENSHOTS)).performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithText(text(R.string.round_trash)).performClick()
        rule.waitForIdle()
        pauseRound()

        goalRow(1).performScrollTo().performClick()
        rule.waitForIdle()
        tapText(R.string.round_done_button)

        rule.onAllNodesWithText(text(R.string.paused_resume)).assertCountEquals(0)
        rule.onAllNodesWithTag(GOAL_FINISHED_TAG).assertCountEquals(0)
        rule.onNodeWithText(startButton(CAMERA_PHOTOS)).assertExists()
    }

    // PR 11, item 2a (UX FINAL, page rev 8): a round that leaves two goals through cheers once, for its own goal;
    // the other gets its tick without a second card.
    @Test
    fun twoGoalsThroughAtOnceAreCheeredOnce() {
        goals(Goal(setOf(SCREENSHOTS_FOLDER)), Goal(setOf(SCREENSHOTS_FOLDER, EMPTY_FOLDER)))
        show()
        rule.onNodeWithText(startButton(SCREENSHOTS)).performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithText(text(R.string.round_trash)).performClick()
        rule.onNodeWithText(text(R.string.round_treasure)).performClick()
        rule.waitForIdle()
        tapText(R.string.round_done_button)

        rule.onAllNodesWithTag(GOAL_FINISHED_TAG).assertCountEquals(1)
        rule.onAllNodesWithTag(GOAL_DONE_TAG, useUnmergedTree = true).assertCountEquals(2)
        rule.onAllNodesWithTag(GOAL_NEXT_TAG).assertCountEquals(0)
    }

    // PR 11, fix (page rev 9, Uwe: „Beides in einer Karte“): a goal's round that decides the last open photos of
    // all shows "Ziel geschafft!", below it what "Alles sortiert" says and its bin button, no start; "Meine Ziele"
    // stays with its list and "+ Neues Ziel".
    @Test
    fun aGoalThatSortsTheLastPhotosIsCheeredAboveAllSorted() {
        val screenshots = library.filter { it.folder == SCREENSHOTS_FOLDER }
        goals(Goal(setOf(SCREENSHOTS_FOLDER)))
        show(screenshots)
        rule.onNodeWithText(startButton(SCREENSHOTS)).performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithText(text(R.string.round_trash)).performClick()
        rule.onNodeWithText(text(R.string.round_treasure)).performClick()
        rule.waitForIdle()
        tapText(R.string.round_done_button)

        val card = rule.onNodeWithTag(GOAL_FINISHED_TAG)
        rule.onNodeWithText(text(R.string.all_sorted_text)).assertExists()
        val bin = rule.activity.resources.getQuantityString(R.plurals.all_sorted_trash_button, 1, 1)
        assertTrue(rule.onNodeWithText(bin).boundsInRoot().top >= card.boundsInRoot().bottom)
        rule.onAllNodesWithText(startButton(TEN)).assertCountEquals(0)
        rule.onAllNodesWithTag(GOAL_ROW_TAG).assertCountEquals(1)
        rule.onNodeWithTag(NEW_GOAL_TAG).assertExists()
    }

    // PR 11, slice C (UX FINAL): TalkBack reads a goal row as its name and "x von y", the bar beside it adds no
    // second, percent reading of the same.
    @Test
    fun aGoalsBarIsNotReadOutBesideItsCount() {
        goals(Goal(setOf(SCREENSHOTS_FOLDER)))
        show()

        // The merged row is what TalkBack reads: it must not take on the bar's range.
        val noRange = SemanticsMatcher.keyNotDefined(SemanticsProperties.ProgressBarRangeInfo)
        rule.onNodeWithTag(GOAL_ROW_TAG).assert(noRange)
        rule.onNodeWithTag(GOAL_PROGRESS_TAG, useUnmergedTree = true).assert(hasText(goalProgress(0, SCREENSHOTS)))
    }

    // PR 10, item 1: TalkBack announces the change to "Neues Ziel".
    @Test
    fun theNewGoalScreenIsAnnounced() {
        show()
        tapTag(NEW_GOAL_TAG)

        val title = rule.activity.getString(R.string.new_goal_title)
        rule.onNode(SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, title)).assertExists()
    }

    private companion object {
        const val CAMERA = "Camera"
        const val SCREENSHOTS_FOLDER = "Screenshots"
        const val CAMERA_PHOTOS = 14
        const val SCREENSHOTS = 2
        const val TEN = 10
        const val TEN_MB = 10_000_000L
        const val MANY_FOLDERS = 40
        const val FOLDERS = 8
        const val FIRST_YEAR = 1980
        const val FIRST_SHOWN = 2019
        const val YEARS = 6
        const val MANY_GOALS = 20

        // A folder of the goal that holds no photo: its goal has only the photos of the other folder.
        const val EMPTY_FOLDER = "Leer"

        // Fits the whole row of a common phone beside ✕ and "1 von 2", not half of it.
        const val LONG_FOLDER = "Urlaub in der Toskana 2019"
    }
}
