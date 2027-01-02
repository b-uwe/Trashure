package io.github.buwe.trashure.ui.photos

import android.Manifest
import android.app.Application
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.buwe.trashure.R
import io.github.buwe.trashure.photos.EGYPTIAN_PLACE
import io.github.buwe.trashure.photos.EGYPTIAN_PROVINCE
import io.github.buwe.trashure.photos.GERMAN_CITY
import io.github.buwe.trashure.photos.GERMAN_CITY_PLACE
import io.github.buwe.trashure.photos.GERMAN_PLACE
import io.github.buwe.trashure.photos.GERMAN_PROVINCE
import io.github.buwe.trashure.photos.MemorySortingStore
import io.github.buwe.trashure.photos.NeverAskedStore
import io.github.buwe.trashure.photos.PhotoAccessViewModel
import io.github.buwe.trashure.photos.PlaceChoice
import io.github.buwe.trashure.photos.PlaceCount
import io.github.buwe.trashure.photos.RecordingPhotoTrash
import io.github.buwe.trashure.photos.SEA_NAME
import io.github.buwe.trashure.photos.SEA_PLACE
import io.github.buwe.trashure.photos.photo
import io.github.buwe.trashure.photos.placeReader
import io.github.buwe.trashure.places.Place
import io.github.buwe.trashure.places.PlaceKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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

    private val restoration by lazy { StateRestorationTester(rule) }

    // Ids 0, 1, 2 and 5 in Germany, 3 at sea, 4 without a position; 0..3 in Camera, 4 and 5 in Screenshots.
    private val library = List(PHOTOS) { photo(it).copy(folder = if (it < CAMERA_PHOTOS) CAMERA else SCREENSHOTS) }

    /** The photo taken in Egypt, if any. */
    private var abroad: Int? = null

    /** The photo taken in the one German city, if any. */
    private var inCity: Int? = null

    private fun where(id: Int): Place =
        when (id) {
            abroad -> EGYPTIAN_PLACE
            inCity -> GERMAN_CITY_PLACE
            SEA_PHOTO -> SEA_PLACE
            UNKNOWN_PHOTO -> Place.NONE
            else -> GERMAN_PLACE
        }

    private val shown = mutableStateOf<PhotoAccessViewModel?>(null)

    private val viewModel get() = shown.value!!

    /** A ViewModel as at a start; a new one on the same files is the one after process death. */
    private fun newViewModel() =
        PhotoAccessViewModel(
            { library },
            NeverAskedStore(),
            Dispatchers.Unconfined,
            MemorySortingStore(),
            RecordingPhotoTrash(),
            placeReader(library, File(folder.root, "places"), Dispatchers.Unconfined, ::where),
        ).also { it.refresh(granted = true, rationale = false) }

    private fun show() {
        shown.value = newViewModel()
        restoration.setContent {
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
        rule.onNodeWithTag(placeOptionTag(SEA)).assert(hasText(SEA_NAME, substring = true))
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

    // PR 15, item 1 (page rev 1798673187-09a5), 1 to 3 and 8: the arrow › of a country leads to its provinces under
    // the path; back goes one level up, the circle chooses, and the province names "Wo?" and the goal. The level
    // outlives the end of the process.
    @Test
    fun throughTheArrowAProvinceIsChosenAndNamesTheGoal() {
        show()
        tapTag(NEW_GOAL_TAG)
        tapTag(CHOOSE_PLACE_TAG)
        android(granted = true)
        // PR 16, item 1 (page rev 1798851256-0da2), 2: a sea has no arrow.
        rule.onNodeWithTag(placeDeeperTag(SEA)).assertDoesNotExist()
        rule.onNodeWithTag(placeDeeperTag(PlaceKey.NoLocation)).assertDoesNotExist()

        tapTag(placeDeeperTag(GERMANY_KEY))
        restoration.emulateSavedInstanceStateRestore()
        rule.onNodeWithTag(PLACE_CRUMB_TAG).assert(hasText(GERMANY))
        rule.onNodeWithTag(placeOptionTag(GERMANY_KEY)).assertDoesNotExist()
        rule.onNodeWithTag(placeOptionTag(SEA)).assertDoesNotExist()
        rule.onNodeWithTag(placeOptionTag(PROVINCE)).assert(hasText(PROVINCE_NAME, substring = true))
        rule.onNodeWithTag(placeOptionTag(PROVINCE)).assert(hasText(IN_GERMANY.size.toString(), substring = true))

        // Back, by the arrow at the top and by Android's, goes one level up, not out of "Wo?".
        // The arrow at the top names where it leads: from the provinces to all countries.
        rule.onNodeWithContentDescription(rule.activity.getString(R.string.place_back)).assertDoesNotExist()
        rule.onNodeWithContentDescription(rule.activity.getString(R.string.place_back_countries)).performClick()
        rule.onNodeWithContentDescription(rule.activity.getString(R.string.place_back)).assertExists()
        rule.onNodeWithTag(placeOptionTag(GERMANY_KEY)).assertExists()
        tapTag(placeDeeperTag(GERMANY_KEY))
        systemBack()
        rule.onNodeWithTag(placeOptionTag(GERMANY_KEY)).assertExists()

        tapTag(placeDeeperTag(GERMANY_KEY))
        tapTag(placeOptionTag(PROVINCE))
        rule.onNodeWithTag(APPLY_PLACE_TAG).performClick()
        rule.waitForIdle()

        rule.onNodeWithTag(GOAL_NAME_TAG).assert(hasText(PROVINCE_NAME, substring = true))
        countShows(IN_GERMANY.size)
    }

    // PR 15, item 1 (page rev 1798725363-7199), 2, 3, 7, 8, 10 and 12: › on a province leads to its cities and
    // "Außerhalb der Städte", the path names both levels, back goes up one; a city chosen marks its province and its
    // country; a goal counts only the photos of its place. Process death keeps the level and the choice.
    @Test
    fun throughTheProvinceACityIsChosenAndNamesTheGoal() {
        inCity = CITY_PHOTO
        show()
        tapTag(NEW_GOAL_TAG)
        tapTag(CHOOSE_PLACE_TAG)
        android(granted = true)
        tapTag(placeDeeperTag(GERMANY_KEY))
        tapTag(placeDeeperTag(PROVINCE))
        restoration.emulateSavedInstanceStateRestore()
        rule.onNodeWithTag(PLACE_CRUMB_TAG).assert(hasText(GERMANY, substring = true))
        rule.onNodeWithTag(PLACE_CRUMB_TAG).assert(hasText(PROVINCE_NAME, substring = true))
        rule.onNodeWithTag(placeDeeperTag(CITY)).assertDoesNotExist()
        rule.onNodeWithTag(placeOptionTag(CITY)).assert(hasText(GERMAN_CITY, substring = true))

        tapTag(placeOptionTag(OUTSIDE_CITIES))
        restoration.emulateSavedInstanceStateRestore()
        rule.onNodeWithTag(placeOptionTag(OUTSIDE_CITIES)).assertIsSelected()
        rule.onNodeWithTag(APPLY_PLACE_TAG).performClick()
        rule.waitForIdle()
        countShows(IN_GERMANY.size - 1)
        // Item 1, 8 (page rev 1798729859-5d96): "Außerhalb der Städte" alone does not tell which province.
        rule.onNodeWithTag(placeOptionTag(OUTSIDE_CITIES)).assert(hasText(PROVINCE_NAME, substring = true))
        rule.onNodeWithTag(GOAL_NAME_TAG).assert(hasText(PROVINCE_NAME, substring = true))

        tapTag(CHOOSE_PLACE_TAG)
        android(granted = true)
        tapTag(placeDeeperTag(GERMANY_KEY))
        tapTag(placeDeeperTag(PROVINCE))
        tapTag(placeOptionTag(CITY))
        systemBack()
        rule.onNodeWithTag(placeOptionTag(PROVINCE)).assertIsNotSelected()
        rule.onNodeWithTag(placeOptionTag(PROVINCE)).assert(hasText(GERMAN_CITY, substring = true))
        systemBack()
        rule.onNodeWithTag(placeOptionTag(GERMANY_KEY)).assert(hasText(GERMAN_CITY, substring = true))
        rule.onNodeWithTag(APPLY_PLACE_TAG).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(GOAL_NAME_TAG).assert(hasText(GERMAN_CITY, substring = true))
        countShows(1)
    }

    private fun systemBack() {
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
    }

    // PR 15, item 1 (page rev 1798710292-f99b), 11 to 15: a province chosen stays chosen one level up, its country
    // shows it, "Übernehmen" takes exactly it; reopened, "Wo?" starts with the countries, the same marked; another
    // circle replaces it.
    @Test
    fun aChosenProvinceStaysChosenAboveAndAnotherCircleReplacesIt() {
        show()
        tapTag(NEW_GOAL_TAG)
        tapTag(CHOOSE_PLACE_TAG)
        android(granted = true)
        tapTag(placeDeeperTag(GERMANY_KEY))
        tapTag(placeOptionTag(PROVINCE))
        rule.onNodeWithContentDescription(rule.activity.getString(R.string.place_back_countries)).performClick()
        rule.waitForIdle()
        germanyShowsTheProvince(true)

        rule.onNodeWithTag(APPLY_PLACE_TAG).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(GOAL_NAME_TAG).assert(hasText(PROVINCE_NAME, substring = true))
        countShows(IN_GERMANY.size)

        tapTag(CHOOSE_PLACE_TAG)
        android(granted = true)
        rule.onNodeWithTag(PLACE_CRUMB_TAG).assertDoesNotExist()
        germanyShowsTheProvince(true)

        tapTag(placeOptionTag(SEA))
        rule.onNodeWithTag(placeOptionTag(SEA)).assertIsSelected()
        germanyShowsTheProvince(false)
        rule.onNodeWithTag(APPLY_PLACE_TAG).performClick()
        rule.waitForIdle()
        countShows(1)
        // PR 16, item 1 (page rev 1798851256-0da2), 3: the sea names "Wo?" and the goal.
        rule.onNodeWithTag(placeOptionTag(SEA)).assert(hasText(SEA_NAME, substring = true))
        rule.onNodeWithTag(GOAL_NAME_TAG).assert(hasText(SEA_NAME, substring = true))
    }

    // PR 15, item 1 (page rev 1798722294-9dfa), picture H: with the whole country chosen, its provinces name that
    // choice above them, so "Übernehmen" never takes a place the screen does not name; it takes the country. A circle
    // there replaces the choice, and the path names it no more.
    @Test
    fun belowAChosenCountryThePathNamesTheChoice() {
        val whole = rule.activity.getString(R.string.place_whole, GERMANY)
        show()
        tapTag(NEW_GOAL_TAG)
        tapTag(CHOOSE_PLACE_TAG)
        android(granted = true)
        tapTag(placeOptionTag(GERMANY_KEY))
        tapTag(placeDeeperTag(GERMANY_KEY))

        rule.onNodeWithTag(PLACE_CRUMB_TAG).assert(hasText(whole, substring = true))
        rule.onNodeWithTag(APPLY_PLACE_TAG).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(GOAL_NAME_TAG).assert(hasText(GERMANY, substring = true))
        countShows(IN_GERMANY.size)

        tapTag(CHOOSE_PLACE_TAG)
        android(granted = true)
        tapTag(placeDeeperTag(GERMANY_KEY))
        tapTag(placeOptionTag(PROVINCE))
        rule.onNodeWithTag(PLACE_CRUMB_TAG).assert(!hasText(whole, substring = true))
        rule.onNodeWithTag(APPLY_PLACE_TAG).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(GOAL_NAME_TAG).assert(hasText(PROVINCE_NAME, substring = true))
    }

    // Picture H on every level: in another country the path names the place chosen, a province or a whole country;
    // a place that is a row there, or none, it does not name.
    @Test
    fun inAnotherCountryThePathNamesThePlaceChosen() {
        abroad = ABROAD
        show()
        tapTag(NEW_GOAL_TAG)
        tapTag(CHOOSE_PLACE_TAG)
        android(granted = true)
        tapTag(placeDeeperTag(EGYPT_KEY))
        rule.onNodeWithTag(PLACE_CRUMB_TAG).assertTextEquals(EGYPT)
        backToTheCountries()

        tapTag(placeOptionTag(GERMANY_KEY))
        tapTag(placeDeeperTag(EGYPT_KEY))
        rule.onNodeWithTag(PLACE_CRUMB_TAG).assert(hasText(GERMANY, substring = true))
        backToTheCountries()

        tapTag(placeDeeperTag(GERMANY_KEY))
        tapTag(placeOptionTag(PROVINCE))
        backToTheCountries()
        tapTag(placeDeeperTag(EGYPT_KEY))
        rule.onNodeWithTag(PLACE_CRUMB_TAG).assert(hasText(PROVINCE_NAME, substring = true))

        tapTag(placeOptionTag(PlaceKey.Province(EGYPTIAN_PLACE.province!!)))
        rule.onNodeWithTag(PLACE_CRUMB_TAG).assertTextEquals(EGYPT)
        rule.onNodeWithTag(APPLY_PLACE_TAG).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(GOAL_NAME_TAG).assert(hasText(EGYPTIAN_PROVINCE, substring = true))
    }

    // UX FINAL (Uwe: "Ja, abgestimmt"): "Außerhalb der Städte" names its province wherever that is not beside it,
    // in the row of its country and in the path of another country; in the row of its own province it need not.
    @Test
    fun outsideTheCitiesNamesItsProvinceWhereItIsNotBesideIt() {
        abroad = ABROAD
        show()
        tapTag(NEW_GOAL_TAG)
        tapTag(CHOOSE_PLACE_TAG)
        android(granted = true)
        tapTag(placeDeeperTag(GERMANY_KEY))
        tapTag(placeDeeperTag(PROVINCE))
        tapTag(placeOptionTag(OUTSIDE_CITIES))
        val named = rule.activity.getString(R.string.place_outside_cities_of, PROVINCE_NAME)
        systemBack()
        val province = rule.onNodeWithTag(placeOptionTag(PROVINCE))
        province.assert(hasText(rule.activity.getString(R.string.place_outside_cities), substring = true))
        province.assert(!hasText(named, substring = true))
        systemBack()
        rule.onNodeWithTag(placeOptionTag(GERMANY_KEY)).assert(hasText(named, substring = true))
        tapTag(placeDeeperTag(EGYPT_KEY))
        rule.onNodeWithTag(PLACE_CRUMB_TAG).assert(hasText(named, substring = true))
    }

    // TalkBack (UX FINAL): the path is read as one sentence, the country before its province and without "›",
    // with a choice or without; the path on the screen keeps its "›".
    @Test
    fun thePathIsReadWithoutItsArrows() {
        show()
        tapTag(NEW_GOAL_TAG)
        tapTag(CHOOSE_PLACE_TAG)
        android(granted = true)
        tapTag(placeDeeperTag(GERMANY_KEY))
        tapTag(placeDeeperTag(PROVINCE))
        crumbIsReadWithoutArrows()
        systemBack()
        systemBack()
        tapTag(placeOptionTag(GERMANY_KEY))
        tapTag(placeDeeperTag(GERMANY_KEY))
        tapTag(placeDeeperTag(PROVINCE))
        crumbIsReadWithoutArrows()
    }

    private fun crumbIsReadWithoutArrows() {
        val crumb = rule.onNodeWithTag(PLACE_CRUMB_TAG)
        val config = crumb.fetchSemanticsNode().config
        val spoken =
            config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString()
                ?: config[SemanticsProperties.Text].joinToString()
        assertFalse(spoken, ARROW in spoken)
        assertTrue(spoken, spoken.indexOf(GERMANY) in 0 until spoken.indexOf(PROVINCE_NAME))
        crumb.assert(hasText(ARROW, substring = true))
    }

    private fun backToTheCountries() {
        rule.onNodeWithContentDescription(rule.activity.getString(R.string.place_back_countries)).performClick()
        rule.waitForIdle()
    }

    /** Whether the row of Germany says that its province is chosen; chosen itself it is not. */
    private fun germanyShowsTheProvince(shows: Boolean) {
        val row = rule.onNodeWithTag(placeOptionTag(GERMANY_KEY))
        row.assertIsNotSelected()
        row.assert(if (shows) hasText(PROVINCE_NAME, substring = true) else !hasText(PROVINCE_NAME, substring = true))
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

    // After process death in "Neues Ziel" the chosen province still names the goal, not its code.
    @Test
    fun afterProcessDeathTheChosenProvinceStillNamesTheGoal() {
        show()
        tapTag(NEW_GOAL_TAG)
        tapTag(CHOOSE_PLACE_TAG)
        android(granted = true)
        tapTag(placeDeeperTag(GERMANY_KEY))
        tapTag(placeOptionTag(PROVINCE))
        rule.onNodeWithTag(APPLY_PLACE_TAG).performClick()
        rule.waitForIdle()

        shown.value = newViewModel()
        restoration.emulateSavedInstanceStateRestore()

        rule.onNodeWithTag(GOAL_NAME_TAG).assert(hasText(PROVINCE_NAME, substring = true))
    }

    // While the place lists load, or if they cannot be read, a province shows by its code, never as an empty row.
    @Test
    fun aProvinceWithoutItsNameShowsItsCode() {
        rule.setContent { Text(placeName(PROVINCE)) }

        rule.onNodeWithText(PROVINCE.text).assertExists()
    }

    // PR 15, item 1 (page rev 1798726410-97a0), 12 and 13: a chosen place no photo is known at any more lies in no
    // known country, so no row claims to hold it.
    @Test
    fun aChosenPlaceWithoutPhotosIsHeldByNoRow() {
        val ready = MutableStateFlow<PlaceChoice>(PlaceChoice.Ready)
        val rows = listOf(PlaceCount(GERMANY_KEY, IN_GERMANY.size))
        rule.setContent { PlaceScreen(PlaceActions(ready, {}, {}, {}), PlaceList(rows, PROVINCE), {}, {}) }

        rule.onNodeWithTag(placeOptionTag(GERMANY_KEY)).assertIsNotSelected()
        rule.onNodeWithTag(placeOptionTag(GERMANY_KEY)).assert(!hasText(PROVINCE.text, substring = true))
    }

    @Test
    fun whileReadingTheCountShowsAndAFailureCanBeRetried() {
        val choice = MutableStateFlow<PlaceChoice>(PlaceChoice.Reading(DONE, PHOTOS))
        var retried = 0
        rule.setContent {
            PlaceScreen(PlaceActions(choice, {}, { retried++ }, {}), PlaceList(emptyList(), null), {}, {})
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
        val SEA = PlaceKey.Sea(SEA_PLACE.sea!!)
        const val UNKNOWN_PHOTO = 4
        const val DONE = 2
        const val CAMERA = "Camera"
        const val SCREENSHOTS = "Screenshots"
        const val GERMANY = "Deutschland"
        const val EGYPT = "Ägypten"
        const val ABROAD = 2
        val EGYPT_KEY = PlaceKey.Country("EG")
        const val CITY_PHOTO = 1
        const val ARROW = "›"
        val CITY = PlaceKey.City(GERMAN_CITY_PLACE.city!!)
        val OUTSIDE_CITIES = PlaceKey.OutsideCities(GERMAN_PLACE.province!!)
        const val PROVINCE_NAME = GERMAN_PROVINCE
        val GERMANY_KEY = PlaceKey.Country("DE")
        val PROVINCE = PlaceKey.Province(GERMAN_PLACE.province!!)
        val IN_GERMANY = listOf(0, 1, 2, 5)
    }
}
