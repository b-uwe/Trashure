package io.github.buwe.trashure.photos

import android.content.IntentSender
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Promises of the bin button (PR-6 page, rev 13): the app never deletes on its own, it only asks Android,
 * and only for the photos marked Trash that are unchanged and still shared right before the dialog. With
 * nothing left to throw away no dialog opens. "Zulassen" ends the round and keeps every decision;
 * "Ablehnen" changes nothing and the user can confirm again. A step that cannot be saved does not count.
 *
 * Robolectric provides android.net.Uri and a real IntentSender here.
 */
@RunWith(AndroidJUnit4::class)
@OptIn(ExperimentalCoroutinesApi::class)
class TrashRequestsTest {
    private val dispatcher = StandardTestDispatcher()

    /** What MediaStore lists right now; a test changes it as another app or the user would. */
    private var library: () -> List<Photo> = { photos(FEW) }
    private val sortingStore = MemorySortingStore()
    private val photoTrash = RecordingPhotoTrash()
    private val dialogs = mutableListOf<IntentSender>()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    /** "Runde geschafft" for photos 0 to 2: 0 and 2 Trash, 1 Treasure, dialogs collected as the screen does. */
    private fun TestScope.roundDone(): PhotoAccessViewModel {
        val vm = PhotoAccessViewModel({ library() }, NoAnswers(), dispatcher, sortingStore, photoTrash, noPlaces())
        collectDialogs(vm)
        vm.refresh(granted = true, rationale = false)
        settle()
        vm.steps.startRound()
        settle()
        listOf(Decision.TRASH, Decision.TREASURE, Decision.TRASH).forEachIndexed { id, decision ->
            vm.steps.decide(photo(id).uri, decision)
            settle()
        }
        checkNotNull(vm.round.value).also { check(it.current == null) }
        return vm
    }

    /** Collects the dialogs as the screen does, at once, so none waits unseen in the channel. */
    private fun TestScope.collectDialogs(vm: PhotoAccessViewModel) {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.trash.dialogs.collect { dialogs += it } }
    }

    private fun settle() = dispatcher.scheduler.advanceUntilIdle()

    private fun PhotoAccessViewModel.confirmed() {
        trash.request()
        settle()
    }

    // Promises 1 to 3: the button asks Android for exactly the Trash photos; nothing is deleted or changed.
    @Test
    fun theButtonAsksAndroidForExactlyTheTrashPhotos() =
        runTest(dispatcher) {
            val vm = roundDone()
            val before = sortingStore.sorting

            vm.confirmed()

            assertEquals(listOf(listOf(photo(0).uri, photo(2).uri)), photoTrash.requests)
            assertEquals(1, dialogs.size)
            assertSameDecisionsAndRound(before)
            assertEquals(before.round, vm.round.value)
        }

    // A double tap on the button opens Android's dialog once, not twice.
    @Test
    fun aDoubleTapAsksAndroidOnce() =
        runTest(dispatcher) {
            val vm = roundDone()

            vm.trash.request()
            vm.trash.request()
            settle()

            assertEquals(1, photoTrash.requests.size)
            assertEquals(1, dialogs.size)
        }

    // Promise 4: the button right after a tile tap, while the tap is still being saved: still not in the request.
    @Test
    fun aTileTappedJustBeforeTheButtonIsNotInTheRequest() =
        runTest(dispatcher) {
            val vm = roundDone()

            vm.steps.toggleLater(photo(0).uri)
            vm.trash.request()
            settle()

            assertEquals(listOf(listOf(photo(2).uri)), photoTrash.requests)
        }

    // Promise 4: a tile tapped while the photos are read again right before the dialog is not in the request.
    @Test
    fun aTileTappedWhileThePhotosAreReadIsNotInTheRequest() =
        runTest(dispatcher) {
            val vm = roundDone()
            var tapped = false
            library = {
                if (!tapped) {
                    tapped = true
                    vm.steps.toggleLater(photo(0).uri)
                }
                photos(FEW)
            }

            vm.confirmed()

            assertTrue(photoTrash.requests.flatten().none { it == photo(0).uri })
        }

    // Promises 4 and 21: a tile tap that could not be saved halts the bin too; once saved, the photo stays out.
    @Test
    fun whileATileTapIsNotSavedNothingIsAsked() =
        runTest(dispatcher) {
            val vm = roundDone()
            sortingStore.full = true
            vm.steps.toggleLater(photo(0).uri)
            settle()

            vm.confirmed()

            assertEquals(emptyList<List<Any>>(), photoTrash.requests)
            assertTrue(dialogs.isEmpty())

            sortingStore.full = false
            vm.retrySave()
            settle()
            vm.confirmed()

            assertEquals(listOf(listOf(photo(2).uri)), photoTrash.requests)
        }

    // Promises 6 to 8: checked right before the dialog against what MediaStore lists now.
    @Test
    fun aPhotoEditedDeletedOrNoLongerSharedIsNotInTheRequest() =
        runTest(dispatcher) {
            val vm = roundDone()
            library = { listOf(photo(0).copy(size = photo(0).size + 1), photo(1)) }

            vm.confirmed()

            assertEquals(emptyList<List<Any>>(), photoTrash.requests)
            assertTrue(dialogs.isEmpty())
        }

    // MediaStore not readable or access lost right before the dialog: no dialog; unreadable keeps the round.
    @Test
    fun withoutAFreshListNoDialogOpens() =
        runTest(dispatcher) {
            val vm = roundDone()
            val before = vm.round.value

            library = { throw PhotoLibraryUnavailableException() }
            vm.confirmed()
            assertEquals(before, vm.round.value)
            library = { throw SecurityException("revoked") }
            vm.confirmed()

            assertEquals(emptyList<List<Any>>(), photoTrash.requests)
            assertTrue(dialogs.isEmpty())
        }

    // "Zulassen": back to the start; every decision stays, Trash included.
    @Test
    fun allowingEndsTheRoundAndKeepsTheDecisions() =
        runTest(dispatcher) {
            val vm = roundDone()
            val decided = sortingStore.sorting.decided
            vm.confirmed()

            vm.trash.result(allowed = true)
            settle()

            assertNull(vm.round.value)
            assertNull(sortingStore.sorting.round)
            assertEquals(decided, sortingStore.sorting.decided)
        }

    // Promise 12: the hint on the start counts the photos really gone to the bin, not those asked for;
    // with none gone there is no hint.
    @Test
    fun theHintCountsOnlyThePhotosReallyInTheBin() =
        runTest(dispatcher) {
            val vm = roundDone()
            vm.confirmed()
            library = { listOf(photo(1), photo(2)) }

            vm.trash.result(allowed = true)
            settle()

            assertEquals(1, vm.trash.binned.value)

            // Shown to its end: gone for good, a later look at the start does not show it again.
            vm.trash.binnedShown()
            assertNull(vm.trash.binned.value)
        }

    @Test
    fun withNothingGoneThereIsNoHint() =
        runTest(dispatcher) {
            val vm = roundDone()
            vm.confirmed()

            vm.trash.result(allowed = true)
            settle()

            assertNull(vm.trash.binned.value)
        }

    // Without a fresh list after "Zulassen" nothing is known to be gone: no hint claims too much, the round ends.
    @Test
    fun withoutAFreshListAfterAllowingThereIsNoHint() =
        runTest(dispatcher) {
            val vm = roundDone()
            vm.confirmed()
            library = { throw PhotoLibraryUnavailableException() }

            vm.trash.result(allowed = true)
            settle()

            assertNull(vm.trash.binned.value)
            assertNull(vm.round.value)
        }

    // Promise 12: Android ended the app while its dialog was open. After "Zulassen" the hint still counts
    // the photos really gone; after "Ablehnen" there is none.
    @Test
    fun afterTheAppWasEndedDuringTheDialogTheHintStillCounts() =
        runTest(dispatcher) {
            roundDone().confirmed()
            library = { listOf(photo(1), photo(2)) }

            val reopened = reopened()
            reopened.trash.result(allowed = true)
            settle()

            assertEquals(1, reopened.trash.binned.value)
        }

    @Test
    fun afterTheAppWasEndedDuringTheDialogRefusingShowsNoHint() =
        runTest(dispatcher) {
            roundDone().confirmed()
            library = { listOf(photo(1)) }

            val reopened = reopened()
            // Reopening alone is no "Zulassen": no hint from the photos once asked for.
            assertNull(reopened.trash.binned.value)
            reopened.trash.result(allowed = false)
            settle()

            assertNull(reopened.trash.binned.value)
            assertNotNull(reopened.round.value)
        }

    /**
     * Round and decisions are as [before]; what Android was asked for may be kept so that the hint
     * still counts after the app was ended (promise 12).
     */
    private fun assertSameDecisionsAndRound(before: Sorting) {
        assertEquals(before.round, sortingStore.sorting.round)
        assertEquals(before.decided, sortingStore.sorting.decided)
    }

    /** A new ViewModel on the same saved file, as after Android ended the app. */
    private fun reopened(): PhotoAccessViewModel {
        val vm = PhotoAccessViewModel({ library() }, NoAnswers(), dispatcher, sortingStore, photoTrash, noPlaces())
        vm.refresh(granted = true, rationale = false)
        settle()
        return vm
    }

    // Promise 9: "Ablehnen" changes nothing; the user can confirm again and Android asks again.
    @Test
    fun refusingChangesNothingAndTheUserCanConfirmAgain() =
        runTest(dispatcher) {
            val vm = roundDone()
            val before = sortingStore.sorting
            vm.confirmed()

            vm.trash.result(allowed = false)
            settle()
            vm.confirmed()

            assertSameDecisionsAndRound(before)
            assertEquals(before.round, vm.round.value)
            assertEquals(2, photoTrash.requests.size)
            assertEquals(2, dialogs.size)
        }

    // Phone full after "Zulassen": the end of the round does not count, "storage full" shows.
    @Test
    fun anAllowedBinThatCannotBeSavedKeepsTheRound() =
        runTest(dispatcher) {
            val vm = roundDone()
            val before = sortingStore.sorting
            vm.confirmed()

            sortingStore.full = true
            vm.trash.result(allowed = true)
            settle()

            assertTrue(vm.storageFull.value)
            assertEquals(before.round, vm.round.value)
            assertSameDecisionsAndRound(before)
        }

    // Phone full before the dialog: what Android would be asked for cannot be kept, so Android is not asked
    // and "storage full" shows instead of a dialog whose result would get lost.
    @Test
    fun aBinThatCannotBeNotedAsksNothing() =
        runTest(dispatcher) {
            val vm = roundDone()
            val before = sortingStore.sorting

            sortingStore.full = true
            vm.confirmed()

            assertTrue(photoTrash.requests.isEmpty())
            assertTrue(dialogs.isEmpty())
            assertTrue(vm.storageFull.value)
            assertSameDecisionsAndRound(before)

            // "Erneut versuchen" saves, but only a new tap on the button opens Android's dialog.
            sortingStore.full = false
            vm.retrySave()
            settle()
            assertTrue(dialogs.isEmpty())
            vm.confirmed()
            assertEquals(1, dialogs.size)
        }

    // Without a finished round there is no button, and a stray request asks nothing.
    @Test
    fun withoutARoundNothingIsAsked() =
        runTest(dispatcher) {
            val vm = PhotoAccessViewModel({ library() }, NoAnswers(), dispatcher, sortingStore, photoTrash, noPlaces())
            collectDialogs(vm)
            vm.refresh(granted = true, rationale = false)
            settle()

            vm.confirmed()

            assertEquals(emptyList<List<Any>>(), photoTrash.requests)
            assertTrue(dialogs.isEmpty())
        }

    // A running round has no bin yet: a stray request before "Runde geschafft" asks nothing, even with Trash.
    @Test
    fun aRunningRoundAsksNothing() =
        runTest(dispatcher) {
            val vm = PhotoAccessViewModel({ library() }, NoAnswers(), dispatcher, sortingStore, photoTrash, noPlaces())
            collectDialogs(vm)
            vm.refresh(granted = true, rationale = false)
            settle()
            vm.steps.startRound()
            settle()
            vm.steps.decide(photo(0).uri, Decision.TRASH)
            settle()

            vm.confirmed()

            assertEquals(emptyList<List<Any>>(), photoTrash.requests)
            assertTrue(dialogs.isEmpty())
        }

    private companion object {
        const val FEW = 3
    }
}

private class NoAnswers : AskedStore {
    override var asked = false
    override var sawRationale = false
}
