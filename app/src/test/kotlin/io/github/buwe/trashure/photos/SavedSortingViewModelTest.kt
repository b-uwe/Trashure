package io.github.buwe.trashure.photos

import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Promises: a step that could not be saved never looks done. On a full phone the same photo stays, no
 * next photo, no start screen and no round is shown as if saved; "storage full" shows until a save really
 * works, and then exactly the failed step is saved. On "Runde geschafft" a tile tap turns a Trash photo
 * into Später and back, only for a Trash photo of the finished round, and the change is saved.
 * Losing access drops the round, never the decisions saved so far.
 *
 * Robolectric only provides android.net.Uri here.
 */
@RunWith(AndroidJUnit4::class)
@OptIn(ExperimentalCoroutinesApi::class)
class SavedSortingViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private var library = photos(3)

    /** Outlives every ViewModel, as the file on the device does. */
    private val sortingStore = MemorySortingStore()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun viewModel() =
        PhotoAccessViewModel({ library }, NeverAsked(), dispatcher, sortingStore, RecordingPhotoTrash(), noPlaces())

    private fun roundRunning(): PhotoAccessViewModel {
        val vm = viewModel()
        vm.refresh(granted = true, rationale = false)
        dispatcher.scheduler.advanceUntilIdle()
        vm.steps.startRound()
        dispatcher.scheduler.advanceUntilIdle()
        checkNotNull(vm.round.value)
        return vm
    }

    /** Taps [decision] for photo [id] and waits until it is saved (or failed). */
    private fun PhotoAccessViewModel.decided(
        id: Int,
        decision: Decision,
    ) {
        steps.decide(photo(id).uri, decision)
        dispatcher.scheduler.advanceUntilIdle()
    }

    /** What the store keeps for photo [id] decided as [decision]. */
    private fun entry(
        id: Int,
        decision: Decision,
    ) = Decided(decision, photo(id).dateModified, photo(id).size)

    /** A finished round of photos 0 to 2: 0 and 2 Trash, 1 Treasure. */
    private fun roundDone(): PhotoAccessViewModel {
        val vm = roundRunning()
        vm.decided(0, Decision.TRASH)
        vm.decided(1, Decision.TREASURE)
        vm.decided(2, Decision.TRASH)
        checkNotNull(vm.round.value).also { check(it.current == null) }
        return vm
    }

    /** Taps the tile of photo [id] on "Runde geschafft" and waits until it is saved. */
    private fun PhotoAccessViewModel.tapped(id: Int) {
        steps.toggleLater(photo(id).uri)
        dispatcher.scheduler.advanceUntilIdle()
    }

    // Phone full: a decision that could not be saved does not count. The same photo stays, no next one
    // shows, nothing is recorded, and the app says "storage full" instead of acting as if it were saved.
    @Test
    fun aDecisionThatCannotBeSavedShowsNoNextPhoto() =
        runTest(dispatcher) {
            val vm = roundRunning()
            val before = vm.round.value
            val saved = sortingStore.sorting

            sortingStore.full = true
            vm.decided(0, Decision.TRASH)

            assertTrue(vm.storageFull.value)
            assertEquals(before, vm.round.value)
            assertEquals(saved, sortingStore.sorting)
        }

    // "Try again" after space was freed saves exactly the decision that failed, then the next photo shows.
    @Test
    fun aSuccessfulRetrySavesTheDecisionAndShowsTheNextPhoto() =
        runTest(dispatcher) {
            val vm = roundRunning()
            sortingStore.full = true
            vm.decided(0, Decision.TRASH)

            sortingStore.full = false
            vm.retrySave()
            advanceUntilIdle()

            assertFalse(vm.storageFull.value)
            val round = checkNotNull(vm.round.value)
            assertEquals(mapOf(photo(0).uri to Decision.TRASH), round.decisions)
            assertEquals(photo(1), round.current)
            assertEquals(round, sortingStore.sorting.round)
            assertEquals(mapOf(photo(0).uri to entry(0, Decision.TRASH)), sortingStore.sorting.decided)
        }

    // Still full: the message stays, the decision still does not count.
    @Test
    fun aRetryThatFailsAgainKeepsTheMessage() =
        runTest(dispatcher) {
            val vm = roundRunning()
            val before = vm.round.value
            sortingStore.full = true
            vm.decided(0, Decision.TRASH)

            vm.retrySave()
            advanceUntilIdle()

            assertTrue(vm.storageFull.value)
            assertEquals(before, vm.round.value)
        }

    // Returning to the app while the phone is still full must not wave the failed decision through:
    // the message and the same photo stay, nothing is saved.
    @Test
    fun returningToTheAppKeepsTheMessageWhileTheDecisionIsNotSaved() =
        runTest(dispatcher) {
            val vm = roundRunning()
            val before = vm.round.value
            val saved = sortingStore.sorting
            sortingStore.full = true
            vm.decided(0, Decision.TRASH)

            vm.refresh(granted = true, rationale = false)
            advanceUntilIdle()

            assertTrue(vm.storageFull.value)
            assertEquals(before, vm.round.value)
            assertEquals(saved, sortingStore.sorting)
        }

    // The message only goes once the failed decision is really saved, also when a later save does it.
    @Test
    fun aLaterSaveThatWorksSavesTheFailedDecisionToo() =
        runTest(dispatcher) {
            val vm = roundRunning()
            sortingStore.full = true
            vm.decided(0, Decision.TRASH)

            sortingStore.full = false
            vm.refresh(granted = true, rationale = false)
            advanceUntilIdle()

            assertFalse(vm.storageFull.value)
            assertEquals(photo(1), checkNotNull(vm.round.value).current)
            assertEquals(mapOf(photo(0).uri to entry(0, Decision.TRASH)), sortingStore.sorting.decided)
        }

    // X with a full phone: no start screen as if the round were left; after a successful retry it is.
    @Test
    fun leavingTheRoundThatCannotBeSavedKeepsItUntilARetryWorks() =
        runTest(dispatcher) {
            val vm = roundRunning()
            val before = vm.round.value
            sortingStore.full = true

            vm.steps.leaveRound()
            advanceUntilIdle()

            assertTrue(vm.storageFull.value)
            assertEquals(before, vm.round.value)

            sortingStore.full = false
            vm.retrySave()
            advanceUntilIdle()

            assertFalse(vm.storageFull.value)
            assertNull(vm.round.value)
            assertNull(sortingStore.sorting.round)
        }

    // Access lost: the round goes, but what was decided stays on the device for the next round.
    @Test
    fun losingAccessDropsTheRoundAndKeepsTheDecisions() =
        runTest(dispatcher) {
            val vm = roundRunning()
            vm.decided(0, Decision.TRASH)

            vm.refresh(granted = false, rationale = false)
            advanceUntilIdle()

            assertNull(vm.round.value)
            assertNull(sortingStore.sorting.round)
            assertEquals(mapOf(photo(0).uri to entry(0, Decision.TRASH)), sortingStore.sorting.decided)
        }

    // Access lost with a full phone: the same message, and the saved round is not silently kept as if dropped.
    @Test
    fun losingAccessWhenTheRoundCannotBeDroppedShowsStorageFull() =
        runTest(dispatcher) {
            val vm = roundRunning()
            sortingStore.full = true

            vm.refresh(granted = false, rationale = false)
            advanceUntilIdle()

            assertTrue(vm.storageFull.value)

            sortingStore.full = false
            vm.retrySave()
            advanceUntilIdle()

            assertFalse(vm.storageFull.value)
            assertNull(sortingStore.sorting.round)
        }

    // A tile tapped on "Runde geschafft" keeps the photo out of the bin: it becomes Später, in the round
    // and among the saved decisions. A second tap makes it Trash again (Uwe, rev 18).
    @Test
    fun aTappedTileBecomesLaterAndASecondTapMakesItTrashAgain() =
        runTest(dispatcher) {
            val vm = roundDone()

            vm.tapped(0)

            assertEquals(Decision.LATER, checkNotNull(vm.round.value).decisions[photo(0).uri])
            assertEquals(Decision.TRASH, checkNotNull(vm.round.value).decisions[photo(2).uri])
            assertEquals(entry(0, Decision.LATER), sortingStore.sorting.decided[photo(0).uri])
            assertEquals(vm.round.value, sortingStore.sorting.round)

            vm.tapped(0)

            assertEquals(Decision.TRASH, checkNotNull(vm.round.value).decisions[photo(0).uri])
            assertEquals(entry(0, Decision.TRASH), sortingStore.sorting.decided[photo(0).uri])
        }

    // Promises 13, 14 and 23: after "Zurück zum Start" the next round brings only new and Später photos,
    // and its "Runde geschafft" still holds the Trash of the round before.
    @Test
    fun theNextRoundBringsOnlyUndecidedPhotosAndKeepsEarlierTrash() =
        runTest(dispatcher) {
            val vm = roundDone()
            vm.tapped(2)
            vm.steps.leaveRound()
            advanceUntilIdle()
            library = photos(4)
            vm.refresh(granted = true, rationale = false)
            advanceUntilIdle()

            vm.steps.startRound()
            advanceUntilIdle()

            val round = checkNotNull(vm.round.value)
            assertEquals(listOf(photo(2), photo(3)), round.photos)
            assertEquals(listOf(photo(0)), round.carried)
        }

    // Promise 25 (Reviewer's case): "Zurück zum Start" with nothing open, only Trash of earlier rounds left:
    // the start opens "Runde geschafft" with exactly that Trash.
    @Test
    fun withNothingOpenTheStartOpensOnlyTheTrashLeft() =
        runTest(dispatcher) {
            val vm = roundDone()
            vm.steps.leaveRound()
            advanceUntilIdle()

            vm.steps.startRound()
            advanceUntilIdle()

            val round = checkNotNull(vm.round.value)
            assertNull(round.current)
            assertEquals(listOf(photo(0), photo(2)), round.tilesIn(library))
        }

    // Promise 10: the app ended on "Runde geschafft" or during Android's dialog: the same board comes back.
    @Test
    fun aFinishedRoundComesBackWithTheSameTilesAfterTheAppIsClosed() =
        runTest(dispatcher) {
            roundDone().tapped(0)

            val reopened = viewModel()
            reopened.refresh(granted = true, rationale = false)
            advanceUntilIdle()

            val round = checkNotNull(reopened.round.value)
            assertNull(round.current)
            assertEquals(listOf(photo(0), photo(2)), round.tilesIn(library))
            assertEquals(listOf(photo(2)), round.trashable(library))
        }

    // "Zurück zum Start" ends the round; what the tiles changed stays decided.
    @Test
    fun backToTheStartKeepsWhatTheTilesChanged() =
        runTest(dispatcher) {
            val vm = roundDone()
            vm.tapped(0)

            vm.steps.leaveRound()
            advanceUntilIdle()

            assertNull(vm.round.value)
            assertEquals(entry(0, Decision.LATER), sortingStore.sorting.decided[photo(0).uri])
            assertEquals(entry(2, Decision.TRASH), sortingStore.sorting.decided[photo(2).uri])
        }

    // Only a Trash photo of the finished round has a tile: a Treasure photo, a photo of another round or
    // a tap while the round still runs never turns anything into Später or Trash, and nothing is saved.
    @Test
    fun aTileTapForNoTrashPhotoOfTheFinishedRoundChangesNothing() =
        runTest(dispatcher) {
            val running = roundRunning()
            running.decided(0, Decision.TRASH)
            val before = sortingStore.sorting
            // Any save would now show "storage full", so none may happen.
            sortingStore.full = true

            running.tapped(0)
            assertFalse(running.storageFull.value)
            assertEquals(before, sortingStore.sorting)
            assertEquals(before.round, running.round.value)

            sortingStore.full = false
            running.decided(1, Decision.TREASURE)
            running.decided(2, Decision.TRASH)
            val done = sortingStore.sorting
            sortingStore.full = true

            running.tapped(1)
            running.tapped(9)

            assertFalse(running.storageFull.value)
            assertEquals(done, sortingStore.sorting)
            assertEquals(done.round, running.round.value)
        }

    // A tile tap that cannot be saved does not count: the message instead, and "Try again" saves it.
    @Test
    fun aTileTapThatCannotBeSavedShowsStorageFullUntilARetryWorks() =
        runTest(dispatcher) {
            val vm = roundDone()
            val done = vm.round.value
            sortingStore.full = true

            vm.tapped(0)

            assertTrue(vm.storageFull.value)
            assertEquals(done, vm.round.value)

            sortingStore.full = false
            vm.retrySave()
            advanceUntilIdle()

            assertFalse(vm.storageFull.value)
            assertEquals(entry(0, Decision.LATER), sortingStore.sorting.decided[photo(0).uri])
        }

    // Starting a round that cannot be saved: no round as if started, no start screen either; the message.
    @Test
    fun startingARoundThatCannotBeSavedShowsStorageFullUntilARetryWorks() =
        runTest(dispatcher) {
            val vm = viewModel()
            vm.refresh(granted = true, rationale = false)
            advanceUntilIdle()
            sortingStore.full = true

            vm.steps.startRound()
            advanceUntilIdle()

            assertTrue(vm.storageFull.value)
            assertNull(vm.round.value)

            sortingStore.full = false
            vm.retrySave()
            advanceUntilIdle()

            assertFalse(vm.storageFull.value)
            assertEquals(Round(photos(3)), vm.round.value)
            assertEquals(vm.round.value, sortingStore.sorting.round)
        }
}

private class NeverAsked : AskedStore {
    override var asked = false
    override var sawRationale = false
}
