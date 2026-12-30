package io.github.buwe.trashure.ui.photos

import android.Manifest
import android.app.Application
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.buwe.trashure.R
import io.github.buwe.trashure.photos.GERMAN_PLACE
import io.github.buwe.trashure.photos.MemorySortingStore
import io.github.buwe.trashure.photos.NeverAskedStore
import io.github.buwe.trashure.photos.PhotoAccessViewModel
import io.github.buwe.trashure.photos.PlaceChoice
import io.github.buwe.trashure.photos.PlaceCount
import io.github.buwe.trashure.photos.RecordingPhotoTrash
import io.github.buwe.trashure.photos.photo
import io.github.buwe.trashure.photos.placeReader
import io.github.buwe.trashure.places.Place
import io.github.buwe.trashure.places.PlaceKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Promises of PR 14, item 1 (page rev 1798635138-1c20): "Wo?" in "Neues Ziel" offers Egal and "Ort wählen …",
 * which asks Android on every tap (1, 2); the countries carry their German name and the photos still open (5, 6);
 * the place chosen shows in the row and in the goal's name, counts and makes the round (9, 10, 12); once Android no
 * longer asks, "Wo?" says so and Was still works (13). "N von M Fotos gelesen" and a failure with retry (3).
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h780dp")
class PlaceGoalScreenTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @get:Rule
    val folder = TemporaryFolder()

    private val registry = FakeRegistry()

    // Ids 0, 1, 2 and 5 in Germany, 3 at sea, 4 without a position; 0..3 in Camera, 4 and 5 in Screenshots.
    private val library = List(PHOTOS) { photo(it).copy(folder = if (it < CAMERA_PHOTOS) CAMERA else SCREENSHOTS) }

    private fun where(id: Int): Place =
        when (id) {
            SEA_PHOTO -> Place.AT_SEA
            UNKNOWN_PHOTO -> Place.NONE
            else -> GERMAN_PLACE
        }

    private lateinit var viewModel: PhotoAccessViewModel

    private fun show() {
        val reader = placeReader(library, File(folder.root, "places"), Dispatchers.Unconfined, ::where)
        viewModel =
            PhotoAccessViewModel(
                { library },
                NeverAskedStore(),
                Dispatchers.Unconfined,
                MemorySortingStore(),
                RecordingPhotoTrash(),
                reader,
            )
        viewModel.refresh(granted = true, rationale = false)
        rule.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides registry) {
                PhotoAccessRoute(viewModel, appDataReset = {}, thumbnailLoader = NoThumbnails)
            }
        }
        rule.waitForIdle()
    }

    private fun tapTag(tag: String) {
        rule.onNodeWithTag(tag).performScrollTo().performClick()
        rule.waitForIdle()
    }

    /** Android's answer to the location in photos; Robolectric shows no rationale. */
    private fun android(granted: Boolean) {
        if (granted) {
            shadowOf(ApplicationProvider.getApplicationContext<Application>())
                .grantPermissions(Manifest.permission.ACCESS_MEDIA_LOCATION)
        }
        registry.answer(granted)
        rule.waitForIdle()
    }

    private fun countShows(count: Int) =
        rule.onNodeWithTag(GOAL_COUNT_TAG).assert(hasText(count.toString(), substring = true))

    @Test
    fun aCountryChosenNamesCountsAndMakesTheGoal() {
        show()
        tapTag(NEW_GOAL_TAG)
        rule.onNodeWithTag(placeOptionTag(null)).assertIsSelected()

        tapTag(CHOOSE_PLACE_TAG)
        assertEquals(listOf(listOf(Manifest.permission.ACCESS_MEDIA_LOCATION)), registry.launches)
        android(granted = true)

        val germany = placeOptionTag(PlaceKey.Country("DE"))
        rule.onNodeWithTag(germany).assert(hasText(GERMANY, substring = true))
        rule.onNodeWithTag(germany).assert(hasText(IN_GERMANY.size.toString(), substring = true))
        rule.onNodeWithTag(placeOptionTag(PlaceKey.AtSea)).assertExists()
        rule.onNodeWithTag(placeOptionTag(PlaceKey.NoLocation)).assertExists()
        tapTag(germany)
        rule.onNodeWithTag(APPLY_PLACE_TAG).performClick()

        rule.onNodeWithTag(germany).assertIsSelected()
        countShows(IN_GERMANY.size)
        rule.onNodeWithTag(GOAL_NAME_TAG).assert(hasText(GERMANY, substring = true))
        // Together with Was: only the German photos in Camera.
        tapTag(folderOptionTag(CAMERA))
        countShows(IN_GERMANY.count { it < CAMERA_PHOTOS })

        // Promise 2: Android is asked again on every tap.
        tapTag(CHOOSE_PLACE_TAG)
        assertEquals(2, registry.launches.size)
    }

    @Test
    fun theRoundOfACountryGoalHoldsOnlyItsPhotos() {
        show()
        tapTag(NEW_GOAL_TAG)
        tapTag(CHOOSE_PLACE_TAG)
        android(granted = true)
        tapTag(placeOptionTag(PlaceKey.Country("DE")))
        rule.onNodeWithTag(APPLY_PLACE_TAG).performClick()
        rule.onNodeWithTag(SAVE_GOAL_TAG).performClick()
        rule.waitForIdle()

        val count = IN_GERMANY.size
        val start = rule.activity.resources.getQuantityString(R.plurals.first_start_button, count, count)
        rule.onNodeWithText(start).performScrollTo().performClick()
        rule.waitForIdle()

        assertEquals(IN_GERMANY.map { library[it].uri }, viewModel.round.value?.photos?.map { it.uri })
    }

    // Promise 13: Android no longer asks; "Wo?" says so instead of "Ort wählen …", and Was still counts.
    @Test
    fun withoutThePermissionWoSaysSoAndTheOtherFiltersStillWork() {
        show()
        tapTag(NEW_GOAL_TAG)
        tapTag(CHOOSE_PLACE_TAG)
        android(granted = false)

        rule.onNodeWithTag(PLACE_NO_PERMISSION_TAG).assertExists()
        rule.onNodeWithTag(CHOOSE_PLACE_TAG).assertDoesNotExist()
        tapTag(folderOptionTag(CAMERA))
        countShows(CAMERA_PHOTOS)
    }

    @Test
    fun whileReadingTheCountShowsAndAFailureCanBeRetried() {
        val choice = MutableStateFlow<PlaceChoice>(PlaceChoice.Reading(DONE, PHOTOS))
        var retried = 0
        rule.setContent {
            PlaceScreen(PlaceActions(choice, {}, { retried++ }, {}), emptyList<PlaceCount>(), null, {}, {})
        }
        rule.onNodeWithTag(PLACE_PROGRESS_TAG).assert(hasText(DONE.toString(), substring = true))
        rule.onNodeWithTag(PLACE_PROGRESS_TAG).assert(hasText(PHOTOS.toString(), substring = true))

        choice.value = PlaceChoice.Failed
        rule.waitForIdle()
        rule.onNodeWithTag(PLACE_FAILED_TAG).assertExists()
        tapTag(PLACE_RETRY_TAG)

        assertEquals(1, retried)
    }

    private companion object {
        const val PHOTOS = 6
        const val CAMERA_PHOTOS = 4
        const val SEA_PHOTO = 3
        const val UNKNOWN_PHOTO = 4
        const val DONE = 2
        const val CAMERA = "Camera"
        const val SCREENSHOTS = "Screenshots"
        const val GERMANY = "Deutschland"
        val IN_GERMANY = listOf(0, 1, 2, 5)
    }
}
