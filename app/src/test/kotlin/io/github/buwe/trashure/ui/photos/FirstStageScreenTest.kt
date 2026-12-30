package io.github.buwe.trashure.ui.photos

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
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
import io.github.buwe.trashure.photos.STAGE_FROM
import io.github.buwe.trashure.photos.STAGE_SIZE
import io.github.buwe.trashure.photos.SavedGoal
import io.github.buwe.trashure.photos.Sorting
import io.github.buwe.trashure.photos.noPlaces
import io.github.buwe.trashure.photos.photo
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * PR 12, item 1 (page of 29.12., pictures A to C): a goal with 300 or more open photos offers "Erst mal 200"
 * beside its start button, on the start and on the "Ziel geschafft!" card; with fewer only the start button.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
// A common phone: Robolectric's default 320x470dp leaves "Meine Ziele" no room under the fixed start card.
@Config(qualifiers = "w360dp-h780dp")
class FirstStageScreenTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val sortingStore = MemorySortingStore()
    private lateinit var viewModel: PhotoAccessViewModel

    private val camera = Goal(setOf(CAMERA))

    private fun cameraPhotos(count: Int) = List(count) { photo(it).copy(folder = CAMERA) }

    /** The app on [library] with [goals] saved and the newest photo already Treasure: one photo fewer open. */
    private fun show(
        library: List<Photo>,
        vararg goals: Goal,
    ) {
        val first = library.first()
        sortingStore.sorting =
            Sorting.EMPTY.copy(
                decided = mapOf(first.uri to Decided(Decision.TREASURE, first.dateModified, first.size)),
                goals = goals.map { SavedGoal(it) },
            )
        val trash = RecordingPhotoTrash()
        viewModel =
            PhotoAccessViewModel(
                { library },
                NeverAskedStore(),
                Dispatchers.Unconfined,
                sortingStore,
                trash,
                noPlaces(),
            )
        viewModel.refresh(granted = true, rationale = false)
        rule.setContent { PhotoAccessRoute(viewModel, appDataReset = {}, thumbnailLoader = NoThumbnails) }
        rule.waitForIdle()
    }

    private fun startButton(count: Int) =
        rule.activity.resources.getQuantityString(R.plurals.first_start_button, count, count)

    private fun tap(text: String) {
        rule.onNodeWithText(text).performScrollTo().performClick()
        rule.waitForIdle()
    }

    // The edge counts open photos, not all of the goal: 301 photos with one decided are 300 open.
    @Test
    fun aGoalWith300OpenPhotosOffersAStageOf200() {
        val library = cameraPhotos(STAGE_FROM + 1)
        show(library, camera)

        rule.onNodeWithTag(FIRST_STAGE_TAG).performScrollTo().performClick()
        rule.waitForIdle()

        assertEquals(library.drop(1).take(STAGE_SIZE), viewModel.round.value?.photos)
    }

    @Test
    fun aGoalWith299OpenPhotosOffersOnlyItsStartButton() {
        show(cameraPhotos(STAGE_FROM), camera)

        rule.onAllNodesWithTag(FIRST_STAGE_TAG).assertCountEquals(0)
        rule.onNodeWithText(startButton(STAGE_FROM - 1)).assertExists()
    }

    // Picture A: the next goal is large, so the card of the goal just through offers its stage too.
    @Test
    fun theCardOfAGoalThroughOffersTheStageOfTheNextLargeGoal() {
        val library =
            List(SCREENSHOTS + 1) { photo(it).copy(folder = SCREENSHOTS_FOLDER) } +
                List(STAGE_FROM) { photo(SCREENSHOTS + 1 + it).copy(folder = CAMERA) }
        show(library, Goal(setOf(SCREENSHOTS_FOLDER)), camera)
        tap(startButton(SCREENSHOTS))
        // The round's own buttons stay in place, no scrolling to them.
        repeat(SCREENSHOTS) { rule.onNodeWithText(rule.activity.getString(R.string.round_treasure)).performClick() }
        rule.waitForIdle()
        rule.onNodeWithText(rule.activity.getString(R.string.round_done_button)).performClick()
        rule.waitForIdle()

        rule.onNodeWithTag(GOAL_FINISHED_TAG).assertExists()
        rule.onNodeWithTag(FIRST_STAGE_TAG).assertExists()
    }

    private companion object {
        const val CAMERA = "Camera"
        const val SCREENSHOTS_FOLDER = "Screenshots"
        const val SCREENSHOTS = 2
    }
}
