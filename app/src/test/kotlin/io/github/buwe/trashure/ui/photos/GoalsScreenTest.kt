package io.github.buwe.trashure.ui.photos

import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.buwe.trashure.R
import io.github.buwe.trashure.photos.Decided
import io.github.buwe.trashure.photos.Decision
import io.github.buwe.trashure.photos.Goal
import io.github.buwe.trashure.photos.MemorySortingStore
import io.github.buwe.trashure.photos.NeverAskedStore
import io.github.buwe.trashure.photos.Photo
import io.github.buwe.trashure.photos.PhotoAccessViewModel
import io.github.buwe.trashure.photos.RecordingPhotoTrash
import io.github.buwe.trashure.photos.Sorting
import io.github.buwe.trashure.photos.photo
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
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
        viewModel = PhotoAccessViewModel({ photos }, NeverAskedStore(), Dispatchers.Unconfined, sortingStore, trash)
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

    private fun text(id: Int) = rule.activity.getString(id)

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

    // PR 10, item 1: a pause with a goal shows it with ⋮ and no second goal; "Ziel entfernen" ends the round on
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
        rule.onAllNodesWithTag(NEW_GOAL_TAG).assertCountEquals(0)

        tapTag(GOAL_MENU_TAG)
        tapTag(REMOVE_GOAL_TAG)

        rule.onAllNodesWithTag(DONE_TILE_TAG).assertCountEquals(1)
        rule.onNodeWithTag(DONE_TRASH_TAG).assertExists()
    }

    // PR 10, items 1 and 2 with many data: "Ziel speichern" stays at the bottom edge, reachable without
    // scrolling, even on a small phone; "… weitere" shows every folder in the same place, no new screen.
    @Test
    @Config(qualifiers = "w320dp-h470dp")
    fun saveStaysInReachWithManyFolders() {
        show(List(MANY_FOLDERS) { photo(it).copy(folder = folderName(it)) })
        tapTag(NEW_GOAL_TAG)
        rule.onNodeWithTag(SAVE_GOAL_TAG).assertIsDisplayed()

        tapTag(MORE_FOLDERS_TAG)

        rule.onAllNodesWithTag(MORE_FOLDERS_TAG).assertCountEquals(0)
        (0 until MANY_FOLDERS).forEach { rule.onNodeWithTag(folderOptionTag(folderName(it))).performScrollTo() }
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
        assertEquals(Goal(), viewModel.goal.value)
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
        const val MANY_FOLDERS = 40
        const val FOLDERS = 8
    }
}
