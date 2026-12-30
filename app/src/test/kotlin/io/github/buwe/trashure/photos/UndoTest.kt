package io.github.buwe.trashure.photos

import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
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
 * Promises 15 to 21, 28 and 29 (PR-8 page, rev 12): "Rückgängig" takes back the last decision of the round,
 * step by step down to photo 1, also after ✕, after the app was ended and after a restart; on "Runde
 * geschafft" it leads back to the last photo of the round. Nothing is deleted on the way, and a step that
 * cannot be saved shows "storage full" instead of looking done. ✕ pauses the round: the start offers to go on
 * at the same place. The app says which decision was taken back.
 *
 * Robolectric only provides android.net.Uri here.
 */
@RunWith(AndroidJUnit4::class)
@OptIn(ExperimentalCoroutinesApi::class)
class UndoTest {
    private val dispatcher = StandardTestDispatcher()
    private var library = photos(3)

    /** Outlives every ViewModel, as the file on the device does. */
    private val sortingStore = MemorySortingStore()
    private val photoTrash = RecordingPhotoTrash()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun settle() = dispatcher.scheduler.advanceUntilIdle()

    /** The app opened on the saved file, as after a restart. */
    private fun opened(): PhotoAccessViewModel {
        val vm = PhotoAccessViewModel({ library }, UndoNeverAsked(), dispatcher, sortingStore, photoTrash, noPlaces())
        vm.refresh(granted = true, rationale = false)
        settle()
        return vm
    }

    private fun roundRunning(): PhotoAccessViewModel =
        opened().also {
            it.steps.startRound()
            settle()
        }

    private fun PhotoAccessViewModel.decided(
        id: Int,
        decision: Decision,
    ) {
        steps.decide(photo(id).uri, decision)
        settle()
    }

    private fun PhotoAccessViewModel.undone() {
        steps.undo()
        settle()
    }

    private fun PhotoAccessViewModel.round() = checkNotNull(round.value)

    // Promise 15: the last decision is taken back, the photo is open again and is decided anew.
    @Test
    fun undoOpensTheLastPhotoAgain() =
        runTest(dispatcher) {
            val vm = roundRunning()
            vm.decided(0, Decision.TRASH)
            vm.decided(1, Decision.TREASURE)

            vm.undone()

            assertEquals(photo(1), vm.round().current)
            assertEquals(mapOf(photo(0).uri to Decision.TRASH), vm.round().decisions)
            assertEquals(setOf(photo(0).uri), sortingStore.sorting.decided.keys)
            assertEquals(vm.round(), sortingStore.sorting.round)

            vm.decided(1, Decision.LATER)
            assertEquals(Decision.LATER, vm.round().decisions[photo(1).uri])
            assertEquals(photo(2), vm.round().current)
        }

    // Promises 16 and 17: step by step down to photo 1; there nothing is left to take back.
    @Test
    fun undoGoesBackStepByStepToPhotoOne() =
        runTest(dispatcher) {
            val vm = roundRunning()
            vm.decided(0, Decision.TRASH)
            vm.decided(1, Decision.TREASURE)

            vm.undone()
            vm.undone()
            vm.steps.undoneShown()

            assertEquals(photo(0), vm.round().current)
            assertTrue(vm.round().decisions.isEmpty())
            assertTrue(sortingStore.sorting.decided.isEmpty())

            val atPhotoOne = sortingStore.sorting
            vm.undone()
            assertEquals(atPhotoOne, sortingStore.sorting)
            assertEquals(photo(0), vm.round().current)
            // Nothing taken back, so nothing is said.
            assertNull(vm.steps.undone.value)
        }

    // Promises 19, 29 and the class "process death": a round paused with ✕ and the app ended goes on at the same
    // place, the start names that place, and "Rückgängig" still reaches what was decided before.
    @Test
    fun aPausedRoundGoesOnAfterARestartAndItsDecisionsCanBeTakenBack() =
        runTest(dispatcher) {
            val vm = roundRunning()
            vm.decided(0, Decision.TRASH)
            vm.decided(1, Decision.TREASURE)
            vm.steps.pauseRound()
            settle()
            assertNull(vm.round.value)
            assertEquals(3, vm.paused.value?.position)

            val reopened = opened()
            assertNull(reopened.round.value)
            assertEquals(3, reopened.paused.value?.position)
            reopened.steps.startRound()
            settle()
            assertEquals(photo(2), reopened.round().current)
            assertNull(reopened.paused.value)

            reopened.undone()
            assertEquals(photo(1), reopened.round().current)
            assertEquals(setOf(photo(0).uri), sortingStore.sorting.decided.keys)
        }

    // Promise 19: a paused round whose photos were all deleted meanwhile does not come back empty; the start
    // no longer offers to go on, and the next start brings a new round of the photos there are now.
    @Test
    fun aPausedRoundWhosePhotosAreGoneGivesWayToANewOne() =
        runTest(dispatcher) {
            val vm = roundRunning()
            vm.decided(0, Decision.TRASH)
            vm.steps.pauseRound()
            settle()

            library = listOf(photo(5))
            vm.refresh(granted = true, rationale = false)
            settle()
            assertNull(vm.paused.value)
            // Nothing paused is kept without a round: no later start can come up paused.
            assertFalse(sortingStore.sorting.paused)
            vm.steps.startRound()
            settle()

            assertEquals(photo(5), vm.round().current)
        }

    // Promise 28: the hint belongs to the moment of the step back; after a pause it does not show up again
    // when the round goes on.
    @Test
    fun theHintDoesNotOutliveAPause() =
        runTest(dispatcher) {
            val vm = roundRunning()
            vm.decided(0, Decision.TRASH)
            vm.undone()
            vm.steps.pauseRound()
            settle()

            vm.steps.startRound()
            settle()

            assertNull(vm.steps.undone.value)
            assertEquals(photo(0), vm.round().current)
        }

    // Promise 28: a hint "… zurückgenommen" never shows in a round where nothing was taken back: deciding on
    // after "Rückgängig" ends it, before it ran its course, and the next round does not inherit it.
    @Test
    fun theHintOfAnUndoEndsWithTheNextDecision() =
        runTest(dispatcher) {
            val vm = roundRunning()
            vm.decided(0, Decision.TRASH)
            vm.undone()

            vm.decided(0, Decision.TRASH)
            assertNull(vm.steps.undone.value)
            vm.decided(1, Decision.TREASURE)
            vm.decided(2, Decision.TREASURE)
            vm.steps.leaveRound()
            settle()
            vm.steps.startRound()
            settle()

            assertNull(vm.steps.undone.value)
        }

    // Promise 19 and the class "storage error": a pause that cannot be saved does not look saved; "storage full"
    // shows, and a retry that works saves the round as paused.
    @Test
    fun aPauseThatCannotBeSavedShowsStorageFullUntilARetryWorks() =
        runTest(dispatcher) {
            val vm = roundRunning()
            vm.decided(0, Decision.TRASH)
            val saved = sortingStore.sorting

            sortingStore.full = true
            vm.steps.pauseRound()
            settle()

            assertTrue(vm.storageFull.value)
            assertEquals(saved, sortingStore.sorting)

            sortingStore.full = false
            vm.retrySave()
            settle()

            assertFalse(vm.storageFull.value)
            assertTrue(sortingStore.sorting.paused)
            assertEquals(2, opened().paused.value?.position)
        }

    // Decisions outlive their round: a "Rückgängig" arriving after the round was left takes nothing back and
    // says nothing; a round left via "Zurück zum Start" is not offered to go on.
    @Test
    fun undoBetweenRoundsKeepsEveryDecision() =
        runTest(dispatcher) {
            val vm = roundRunning()
            vm.decided(0, Decision.TRASH)
            vm.steps.leaveRound()
            settle()
            val between = sortingStore.sorting

            vm.undone()

            assertEquals(between, sortingStore.sorting)
            assertNull(vm.steps.undone.value)
            assertNull(vm.paused.value)
        }

    // Promise 28: after "Rückgängig" the app says which decision was taken back, once.
    @Test
    fun undoSaysWhichDecisionWasTakenBackOnce() =
        runTest(dispatcher) {
            val vm = roundRunning()
            vm.decided(0, Decision.TRASH)
            vm.decided(1, Decision.TREASURE)
            assertNull(vm.steps.undone.value)

            vm.undone()
            assertEquals(Decision.TREASURE, vm.steps.undone.value)

            vm.steps.undoneShown()
            assertNull(vm.steps.undone.value)
        }

    // Promise 18 and the class "process death": a decision taken back stays taken back after the app was
    // ended, and the step before can still be taken back then.
    @Test
    fun aDecisionTakenBackStaysOpenAfterARestart() =
        runTest(dispatcher) {
            val vm = roundRunning()
            vm.decided(0, Decision.TRASH)
            vm.decided(1, Decision.TREASURE)
            vm.undone()

            val reopened = opened()

            assertEquals(photo(1), reopened.round().current)
            assertEquals(mapOf(photo(0).uri to Decision.TRASH), reopened.round().decisions)

            reopened.undone()
            assertEquals(photo(0), reopened.round().current)
            assertTrue(sortingStore.sorting.decided.isEmpty())
        }

    // Promise 21 and the class "storage error": a step back that cannot be saved does not look done;
    // "storage full" shows, and a retry that works saves exactly that step.
    @Test
    fun anUndoThatCannotBeSavedShowsStorageFullUntilARetryWorks() =
        runTest(dispatcher) {
            val vm = roundRunning()
            vm.decided(0, Decision.TRASH)
            vm.decided(1, Decision.TREASURE)
            val before = vm.round()
            val saved = sortingStore.sorting

            sortingStore.full = true
            vm.undone()

            assertTrue(vm.storageFull.value)
            assertNull(vm.steps.undone.value)
            assertEquals(before, vm.round())
            assertEquals(saved, sortingStore.sorting)

            sortingStore.full = false
            vm.retrySave()
            settle()

            assertFalse(vm.storageFull.value)
            assertEquals(photo(1), vm.round().current)
            assertEquals(setOf(photo(0).uri), sortingStore.sorting.decided.keys)
        }

    // Promise 20: on "Runde geschafft" the step back leads to the last photo of the round and takes back its
    // decision, even after its tile was tapped; other tapped tiles stay Später, and nothing goes to the bin.
    @Test
    fun undoOnTheFinishedRoundLeadsBackToItsLastPhoto() =
        runTest(dispatcher) {
            val vm = roundRunning()
            vm.decided(0, Decision.TRASH)
            vm.decided(1, Decision.TREASURE)
            vm.decided(2, Decision.TRASH)
            vm.steps.toggleLater(photo(0).uri)
            vm.steps.toggleLater(photo(2).uri)
            settle()

            vm.undone()

            assertEquals(photo(2), vm.round().current)
            assertEquals(
                mapOf(photo(0).uri to Decision.LATER, photo(1).uri to Decision.TREASURE),
                vm.round().decisions,
            )
            assertEquals(setOf(photo(0).uri, photo(1).uri), sortingStore.sorting.decided.keys)
            assertTrue(photoTrash.requests.isEmpty())
        }

    // Trash carried over from earlier rounds is not the round's own: the step back leads to the last photo of
    // this round; every carried photo stays Trash and stays in the bin count. The class "many data" does not
    // apply to the step back itself: it touches one photo, however many there are. Many photos on
    // "Runde geschafft" are covered by RoundDoneTest/manyTrashPhotosLoadOnlyWhatShowsButTheBinTakesAll.
    @Test
    fun undoWithCarriedPhotosTakesBackOnlyTheRoundsOwn() =
        runTest(dispatcher) {
            library = photos(WITH_CARRIED)
            sortingStore.sorting =
                Sorting(
                    round =
                        Round(
                            library.take(ROUND_SIZE),
                            library.associate { it.uri to Decision.TRASH },
                            carried = library.drop(ROUND_SIZE),
                        ),
                    decided = library.associate { it.uri to Decided(Decision.TRASH, it.dateModified, it.size) },
                )
            val vm = opened()
            assertNull(vm.round().current)

            vm.undone()

            assertEquals(photo(ROUND_SIZE - 1), vm.round().current)
            assertEquals(library.drop(ROUND_SIZE), vm.round().carried)
            assertEquals(WITH_CARRIED - 1, vm.round().trashable(library).size)
            assertEquals(WITH_CARRIED - 1, sortingStore.sorting.decided.size)
        }
}

/** A full round and Trash carried over from earlier rounds. */
private const val WITH_CARRIED = 12

/** Photos of the round itself; the others came over from earlier rounds. */
private const val ROUND_SIZE = 10

private class UndoNeverAsked : AskedStore {
    override var asked = false
    override var sawRationale = false
}
