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
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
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
 * PR 16, item 2 (page rev 1798851256-0da2): several places in one goal, each row with a box (9, 13 to 16); places
 * taken out of a chosen area (10 to 12, 15 to 17, picture E).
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

        rule.onNodeWithTag(CHOSEN_PLACES_TAG).assert(hasText(GERMANY, substring = true))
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
        rule.onNodeWithTag(placeOptionTag(OUTSIDE_CITIES)).assertIsOn()
        rule.onNodeWithTag(APPLY_PLACE_TAG).performClick()
        rule.waitForIdle()
        countShows(IN_GERMANY.size - 1)
        // Item 1, 8 (page rev 1798729859-5d96): "Außerhalb der Städte" alone does not tell which province.
        rule.onNodeWithTag(CHOSEN_PLACES_TAG).assert(hasText(PROVINCE_NAME, substring = true))
        rule.onNodeWithTag(GOAL_NAME_TAG).assert(hasText(PROVINCE_NAME, substring = true))

        tapTag(CHOOSE_PLACE_TAG)
        android(granted = true)
        tapTag(placeDeeperTag(GERMANY_KEY))
        tapTag(placeDeeperTag(PROVINCE))
        // PR 16, item 2 (page rev 1798851256-0da2), 9: a second tap unticks.
        tapTag(placeOptionTag(OUTSIDE_CITIES))
        rule.onNodeWithTag(placeOptionTag(OUTSIDE_CITIES)).assertIsOff()
        tapTag(placeOptionTag(CITY))
        systemBack()
        // PR 16, item 2, 12: an area partly chosen shows a dash and names the choice.
        partlyShows(PROVINCE, GERMAN_CITY)
        systemBack()
        partlyShows(GERMANY_KEY, GERMAN_CITY)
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
    // shows it, "Übernehmen" takes exactly it; reopened, "Wo?" starts with the countries, the same marked.
    // PR 16, item 2 (page rev 1798851256-0da2), 9: another place ticked joins it instead of replacing it.
    @Test
    fun aChosenProvinceStaysChosenAboveAndAnotherPlaceJoinsIt() {
        show()
        tapTag(NEW_GOAL_TAG)
        tapTag(CHOOSE_PLACE_TAG)
        android(granted = true)
        tapTag(placeDeeperTag(GERMANY_KEY))
        tapTag(placeOptionTag(PROVINCE))
        rule.onNodeWithContentDescription(rule.activity.getString(R.string.place_back_countries)).performClick()
        rule.waitForIdle()
        germanyShowsTheProvince()

        rule.onNodeWithTag(APPLY_PLACE_TAG).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(GOAL_NAME_TAG).assert(hasText(PROVINCE_NAME, substring = true))
        countShows(IN_GERMANY.size)

        tapTag(CHOOSE_PLACE_TAG)
        android(granted = true)
        rule.onNodeWithTag(PLACE_CRUMB_TAG).assertDoesNotExist()
        germanyShowsTheProvince()

        tapTag(placeOptionTag(SEA))
        rule.onNodeWithTag(placeOptionTag(SEA)).assertIsOn()
        germanyShowsTheProvince()
        rule.onNodeWithTag(APPLY_PLACE_TAG).performClick()
        rule.waitForIdle()
        countShows(IN_GERMANY.size + 1)
        val both = rule.activity.getString(R.string.place_two, PROVINCE_NAME, SEA_NAME)
        rule.onNodeWithTag(CHOSEN_PLACES_TAG).assert(hasText(both, substring = true))
        rule.onNodeWithTag(GOAL_NAME_TAG).assert(hasText(both, substring = true))

        // PR 16, item 2, picture E: a tap on the dash chooses the whole country, the province in it counts no more.
        tapTag(CHOOSE_PLACE_TAG)
        android(granted = true)
        tapTag(placeOptionTag(GERMANY_KEY))
        rule.onNodeWithTag(placeOptionTag(GERMANY_KEY)).assertIsOn()
        rule.onNodeWithTag(SELECTED_PLACES_TAG).assert(hasText(GERMANY, substring = true))
        rule.onNodeWithTag(SELECTED_PLACES_TAG).assert(!hasText(PROVINCE_NAME, substring = true))
    }

    // PR 16, item 2 (page rev 1798851256-0da2), 9, 13, 14 and 16: places of several countries, a sea and levels are
    // ticked together. Above "Übernehmen" every level names the whole choice and its photos, the path no choice;
    // "Übernehmen" takes exactly it, and is grey with nothing ticked. The choice outlives the end of the process.
    @Test
    fun severalPlacesAreTickedTogetherAndNameTheGoal() {
        abroad = ABROAD
        val ticked = 1 + 1 + IN_GERMANY.size - 1
        show()
        tapTag(NEW_GOAL_TAG)
        tapTag(CHOOSE_PLACE_TAG)
        android(granted = true)
        rule.onNodeWithTag(APPLY_PLACE_TAG).assertIsNotEnabled()
        tapTag(placeOptionTag(SEA))
        tapTag(placeOptionTag(EGYPT_KEY))
        rule.onNodeWithTag(placeOptionTag(SEA)).assertIsOn()
        rule.onNodeWithTag(placeOptionTag(EGYPT_KEY)).assertIsOn()
        choiceShows(rule.activity.getString(R.string.place_two, SEA_NAME, EGYPT), 2)

        tapTag(placeDeeperTag(GERMANY_KEY))
        tapTag(placeOptionTag(PROVINCE))
        restoration.emulateSavedInstanceStateRestore()
        rule.onNodeWithTag(placeOptionTag(PROVINCE)).assertIsOn()
        rule.onNodeWithTag(PLACE_CRUMB_TAG).assertTextEquals(GERMANY)
        val three = rule.activity.resources.getQuantityString(R.plurals.place_more, 2, SEA_NAME, 2)
        choiceShows(three, ticked)
        rule.onNodeWithTag(APPLY_PLACE_TAG).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(CHOSEN_PLACES_TAG).assert(hasText(three, substring = true))
        rule.onNodeWithTag(GOAL_NAME_TAG).assert(hasText(three, substring = true))
        countShows(ticked)

        tapTag(CHOOSE_PLACE_TAG)
        android(granted = true)
        tapTag(placeOptionTag(SEA))
        tapTag(placeOptionTag(EGYPT_KEY))
        tapTag(placeDeeperTag(GERMANY_KEY))
        tapTag(placeOptionTag(PROVINCE))
        rule.onNodeWithTag(placeOptionTag(PROVINCE)).assertIsOff()
        rule.onNodeWithTag(APPLY_PLACE_TAG).assertIsNotEnabled()
    }

    // PR 16, item 2, 13 and 15 (UX FINAL, page rev 1798856077-9dc8): what is taken out of a later place does not
    // name the first one; the goal still takes none of its photos. It outlives the end of the process.
    @Test
    fun whatIsTakenOutOfALaterPlaceDoesNotNameTheFirst() {
        inCity = CITY_PHOTO
        show()
        tapTag(NEW_GOAL_TAG)
        tapTag(CHOOSE_PLACE_TAG)
        android(granted = true)
        tapTag(placeOptionTag(SEA))
        tapTag(placeOptionTag(GERMANY_KEY))
        tapTag(placeDeeperTag(GERMANY_KEY))
        tapTag(placeDeeperTag(PROVINCE))
        tapTag(placeOptionTag(CITY))
        restoration.emulateSavedInstanceStateRestore()
        rule.onNodeWithTag(APPLY_PLACE_TAG).performClick()
        rule.waitForIdle()

        val named = rule.activity.resources.getQuantityString(R.plurals.place_more, 1, SEA_NAME, 1)
        for (tag in listOf(CHOSEN_PLACES_TAG, GOAL_NAME_TAG)) {
            rule.onNodeWithTag(tag).assert(hasText(named, substring = true))
            rule.onNodeWithTag(tag).assert(!hasText(GERMAN_CITY, substring = true))
        }
        countShows(IN_GERMANY.size)
    }

    /** Whether the line above "Übernehmen" names [name] and counts [photos]. */
    private fun choiceShows(
        name: String,
        photos: Int,
    ) {
        val line = rule.onNodeWithTag(SELECTED_PLACES_TAG)
        line.assert(hasText(name, substring = true))
        line.assert(hasText(photos.toString(), substring = true))
    }

    // UX FINAL (Uwe: "Ja, abgestimmt"): "Außerhalb der Städte" names its province wherever that is not beside it,
    // in the row of its country and, since PR 16, above "Übernehmen"; in the row of its own province it need not,
    // chosen or taken out.
    @Test
    fun outsideTheCitiesNamesItsProvinceWhereItIsNotBesideIt() {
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
        rule.onNodeWithTag(SELECTED_PLACES_TAG).assert(hasText(named, substring = true))

        // PR 16, item 2, 12: taken out of its chosen country, it is named the same way after "ohne".
        tapTag(placeOptionTag(GERMANY_KEY))
        tapTag(placeDeeperTag(GERMANY_KEY))
        tapTag(placeDeeperTag(PROVINCE))
        tapTag(placeOptionTag(OUTSIDE_CITIES))
        rule.onNodeWithTag(placeOptionTag(OUTSIDE_CITIES)).assertIsOff()
        systemBack()
        province.assert(hasText(rule.activity.getString(R.string.place_outside_cities), substring = true))
        province.assert(!hasText(named, substring = true))
        systemBack()
        rule.onNodeWithTag(placeOptionTag(GERMANY_KEY)).assert(hasText(named, substring = true))
    }

    // TalkBack (UX FINAL): the path is read as one sentence, the country before its province and without "›";
    // the path on the screen keeps its "›".
    @Test
    fun thePathIsReadWithoutItsArrows() {
        show()
        tapTag(NEW_GOAL_TAG)
        tapTag(CHOOSE_PLACE_TAG)
        android(granted = true)
        tapTag(placeDeeperTag(GERMANY_KEY))
        tapTag(placeDeeperTag(PROVINCE))
        val crumb = rule.onNodeWithTag(PLACE_CRUMB_TAG)
        val config = crumb.fetchSemanticsNode().config
        val spoken =
            config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString()
                ?: config[SemanticsProperties.Text].joinToString()
        assertFalse(spoken, ARROW in spoken)
        assertTrue(spoken, spoken.indexOf(GERMANY) in 0 until spoken.indexOf(PROVINCE_NAME))
        crumb.assert(hasText(ARROW, substring = true))
    }

    /** The row of Germany says that its province is chosen; ticked itself it is not, but partly. */
    private fun germanyShowsTheProvince() = partlyShows(GERMANY_KEY, PROVINCE_NAME)

    /** The row of the area [key] shows a dash and names [place], chosen in it or taken out of it. */
    private fun partlyShows(
        key: PlaceKey,
        place: String,
    ) {
        val row = rule.onNodeWithTag(placeOptionTag(key))
        row.assert(SemanticsMatcher.expectValue(SemanticsProperties.ToggleableState, ToggleableState.Indeterminate))
        row.assert(hasText(place, substring = true))
    }

    // PR 16, item 2 (page rev 1798851256-0da2), 10 to 12 and 15 to 17: a ticked country ticks all within it, a place
    // unticked there is taken out, its province and country show a dash and name it; the goal takes none of its
    // photos. Picture E: a tap on a dash ticks the whole area again; another tap unticks the country (UX FINAL).
    @Test
    fun aPlaceUntickedInAChosenCountryIsTakenOut() {
        inCity = CITY_PHOTO
        show()
        tapTag(NEW_GOAL_TAG)
        tapTag(CHOOSE_PLACE_TAG)
        android(granted = true)
        tapTag(placeOptionTag(GERMANY_KEY))
        tapTag(placeDeeperTag(GERMANY_KEY))
        rule.onNodeWithTag(placeOptionTag(PROVINCE)).assertIsOn()
        tapTag(placeDeeperTag(PROVINCE))
        tapTag(placeOptionTag(CITY))
        rule.onNodeWithTag(placeOptionTag(CITY)).assertIsOff()
        tapTag(placeOptionTag(CITY))
        rule.onNodeWithTag(placeOptionTag(CITY)).assertIsOn()
        tapTag(placeOptionTag(CITY))
        restoration.emulateSavedInstanceStateRestore()
        rule.onNodeWithTag(placeOptionTag(CITY)).assertIsOff()
        rule.onNodeWithTag(placeOptionTag(OUTSIDE_CITIES)).assertIsOn()
        // A second place taken out of the same country joins the first; ticked again, it leaves the first out.
        tapTag(placeOptionTag(OUTSIDE_CITIES))
        rule.onNodeWithTag(placeOptionTag(OUTSIDE_CITIES)).assertIsOff()
        rule.onNodeWithTag(placeOptionTag(CITY)).assertIsOff()
        tapTag(placeOptionTag(OUTSIDE_CITIES))
        rule.onNodeWithTag(placeOptionTag(OUTSIDE_CITIES)).assertIsOn()
        rule.onNodeWithTag(placeOptionTag(CITY)).assertIsOff()
        systemBack()
        partlyShows(PROVINCE, GERMAN_CITY)
        systemBack()
        partlyShows(GERMANY_KEY, GERMAN_CITY)
        val named = rule.activity.getString(R.string.place_without, GERMANY, GERMAN_CITY)
        choiceShows(named, IN_GERMANY.size - 1)
        rule.onNodeWithTag(APPLY_PLACE_TAG).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(GOAL_NAME_TAG).assert(hasText(named, substring = true))
        countShows(IN_GERMANY.size - 1)

        tapTag(CHOOSE_PLACE_TAG)
        android(granted = true)
        // Within the chosen country, a tap on the dash of its province ticks it whole, yet only the country names it.
        tapTag(placeDeeperTag(GERMANY_KEY))
        tapTag(placeOptionTag(PROVINCE))
        rule.onNodeWithTag(placeOptionTag(PROVINCE)).assertIsOn()
        systemBack()
        rule.onNodeWithTag(placeOptionTag(GERMANY_KEY)).assertIsOn()
        rule.onNodeWithTag(placeOptionTag(GERMANY_KEY)).assert(!hasText(GERMAN_CITY, substring = true))
        choiceShows(GERMANY, IN_GERMANY.size)
        rule.onNodeWithTag(SELECTED_PLACES_TAG).assert(!hasText(PROVINCE_NAME, substring = true))
        tapTag(placeOptionTag(GERMANY_KEY))
        rule.onNodeWithTag(placeOptionTag(GERMANY_KEY)).assertIsOff()
        rule.onNodeWithTag(APPLY_PLACE_TAG).assertIsNotEnabled()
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
        val list = PlaceList(rows, PlaceSelection(setOf(PROVINCE)))
        rule.setContent { PlaceScreen(PlaceActions(ready, {}, {}, {}), list, {}, {}) }

        rule.onNodeWithTag(placeOptionTag(GERMANY_KEY)).assertIsOff()
        rule.onNodeWithTag(placeOptionTag(GERMANY_KEY)).assert(!hasText(PROVINCE.text, substring = true))
    }

    @Test
    fun whileReadingTheCountShowsAndAFailureCanBeRetried() {
        val choice = MutableStateFlow<PlaceChoice>(PlaceChoice.Reading(DONE, PHOTOS))
        var retried = 0
        rule.setContent {
            PlaceScreen(PlaceActions(choice, {}, { retried++ }, {}), PlaceList(emptyList(), PlaceSelection()), {}, {})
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
