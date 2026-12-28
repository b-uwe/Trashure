package io.github.buwe.trashure.ui.photos

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.buwe.trashure.R
import io.github.buwe.trashure.photos.MemorySortingStore
import io.github.buwe.trashure.photos.NeverAskedStore
import io.github.buwe.trashure.photos.PhotoAccessViewModel
import io.github.buwe.trashure.photos.RecordingPhotoTrash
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
 * (promise 3). "Ziel entfernen" removes only the goal (D). Until a goal can wait behind a paused round (1a'),
 * "+ Neues Ziel" is not offered while a round is paused.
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

    private fun show() {
        val trash = RecordingPhotoTrash()
        viewModel = PhotoAccessViewModel({ library }, NeverAskedStore(), Dispatchers.Unconfined, sortingStore, trash)
        viewModel.refresh(granted = true, rationale = false)
        rule.setContent { PhotoAccessRoute(viewModel, appDataReset = {}, thumbnailLoader = NoThumbnails) }
        rule.waitForIdle()
    }

    private fun tapTag(tag: String) {
        rule.onNodeWithTag(tag).performScrollTo().performClick()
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

        tapTag(SAVE_GOAL_TAG)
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
        tapTag(SAVE_GOAL_TAG)
        rule.onNodeWithText(startButton(SCREENSHOTS)).assertExists()

        tapTag(GOAL_MENU_TAG)
        tapTag(REMOVE_GOAL_TAG)

        rule.onAllNodesWithTag(GOAL_MENU_TAG).assertCountEquals(0)
        rule.onNodeWithText(startButton(TEN)).assertExists()
    }

    // Until 1a': a paused round comes first, so no goal can be made behind it.
    @Test
    fun whileARoundIsPausedNoNewGoalIsOffered() {
        show()
        rule.onNodeWithText(startButton(TEN)).performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithContentDescription(rule.activity.getString(R.string.round_close)).performClick()
        rule.waitForIdle()

        rule.onAllNodesWithTag(NEW_GOAL_TAG).assertCountEquals(0)
    }

    private companion object {
        const val CAMERA = "Camera"
        const val SCREENSHOTS_FOLDER = "Screenshots"
        const val CAMERA_PHOTOS = 14
        const val SCREENSHOTS = 2
        const val TEN = 10
    }
}
