package io.github.buwe.trashure.photos

import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.buwe.trashure.places.PlaceKey
import io.github.buwe.trashure.places.PlaceReader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import java.io.File

/**
 * Promises of PR 14, item 1 (page rev 1798635138-1c20), 2, 3, 12, 13: Android's yes reads the places, "N von M"
 * while it does, then the places can be chosen; a no without rationale is "J", Android no longer asks, and the
 * places read before stay; a failed reading can be retried. Places once read come with the photos at every start,
 * without asking again, and a place goal counts its photos through the end of its round.
 */
@RunWith(AndroidJUnit4::class)
@OptIn(ExperimentalCoroutinesApi::class)
class PlaceChoiceViewModelTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private val library = photos(MANY)
    private val located = located(library)
    private val trouble = PlaceTrouble()

    /** A ViewModel with access to the photos, as after a start; a new one on the same file is a restart. */
    private fun granted(): PhotoAccessViewModel =
        PhotoAccessViewModel(
            { library },
            NeverAskedStore(),
            dispatcher,
            MemorySortingStore(),
            RecordingPhotoTrash(),
            placeReader(library, File(folder.root, "places"), dispatcher, trouble = trouble),
        ).also {
            it.refresh(granted = true, rationale = false)
            dispatcher.scheduler.advanceUntilIdle()
        }

    private fun PhotoAccessViewModel.shown() = (state.value as PhotoAccessState.Granted).photos

    private fun PhotoAccessViewModel.android(
        granted: Boolean,
        rationale: Boolean = false,
    ) {
        onLocationResult(granted, rationale)
        dispatcher.scheduler.advanceUntilIdle()
    }

    @Test
    fun androidsYesReadsThePlacesCountingAndThenTheyCanBeChosen() =
        runTest(dispatcher) {
            val vm = granted()
            val seen = mutableListOf<PlaceChoice>()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.places.toList(seen) }

            vm.android(granted = true)

            assertEquals(PlaceChoice.Ready, seen.last())
            assertTrue(seen.toString(), PlaceChoice.Reading(MANY, MANY) in seen)
            assertEquals(located, vm.shown())
        }

    // Promise 13: Android no longer asks, so "Wo?" says so; a dismissed dialog only leaves "Wo?" as it was. The
    // places read before stay with the photos either way.
    @Test
    fun aNoWithoutRationaleIsNoPermissionAnyOtherNoChangesNothing() {
        val vm = granted()
        vm.android(granted = true)
        vm.leavePlaces()

        vm.android(granted = false, rationale = true)
        assertEquals(PlaceChoice.Idle, vm.places.value)

        vm.android(granted = false)
        assertEquals(PlaceChoice.NoPermission, vm.places.value)
        assertEquals(located, vm.shown())
    }

    @Test
    fun aFailedReadingCanBeRetried() {
        trouble.listsBroken = true
        val vm = granted()
        vm.android(granted = true)
        assertEquals(PlaceChoice.Failed, vm.places.value)

        trouble.listsBroken = false
        vm.retryPlaces()
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals(PlaceChoice.Ready, vm.places.value)
        assertEquals(located, vm.shown())
    }

    // Without the location permission (taken back in the settings) "Wo?" is as before the question, no photo is kept
    // as one without a position, and the next yes reads them all.
    @Test
    fun withoutTheLocationPermissionWoIsAsBeforeAndTheNextYesReadsAll() {
        trouble.refused = true
        val vm = granted()
        vm.android(granted = true)
        assertEquals(PlaceChoice.Idle, vm.places.value)
        assertEquals(library, vm.shown())

        trouble.refused = false
        vm.android(granted = true)
        assertEquals(PlaceChoice.Ready, vm.places.value)
        assertEquals(located, vm.shown())
    }

    // The places stay with the photos after "Wo?" is left, after the app comes back to the foreground and after a
    // restart, without asking Android again.
    @Test
    fun placesReadComeWithThePhotosLaterAndAfterARestart() {
        val vm = granted()
        vm.android(granted = true)

        vm.leavePlaces()
        vm.refresh(granted = true, rationale = false)
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals(PlaceChoice.Idle, vm.places.value)
        assertEquals(located, vm.shown())

        val restarted = granted()
        assertEquals(PlaceChoice.Idle, restarted.places.value)
        assertEquals(located, restarted.shown())
    }

    // A photo is judged without its place (Photo.kt asJudged); the goal still counts every photo decided in its
    // round, and a photo put off to Später brings the next round back to the same place goal.
    @Test
    fun aPlaceGoalHoldsItsPhotosAcrossTheEndOfItsRound() {
        val vm = granted()
        vm.android(granted = true)
        vm.leavePlaces()
        val goal = Goal(places = setOf(PlaceKey.Country("DE")))
        val germany = located.filter { it.place == GERMAN_PLACE }.map { it.uri }
        vm.goals.save(goal)
        vm.steps.startRound()
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals(germany, vm.round.value?.photos?.map { it.uri })

        germany.forEachIndexed { at, uri -> vm.steps.decide(uri, if (at == 0) Decision.LATER else Decision.TREASURE) }
        vm.steps.leaveRound()
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals(germany.drop(1).toSet(), vm.savedGoals.value.single().done)

        vm.steps.startRound()
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals(goal, vm.round.value?.goal)
        assertEquals(germany.take(1), vm.round.value?.photos?.map { it.uri })
    }

    private companion object {
        const val MANY = 2 * PlaceReader.BATCH + 1
    }
}
