package io.github.buwe.trashure.photos

import androidx.test.ext.junit.runners.AndroidJUnit4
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Promises: a refusal is remembered (also across process death); only a second real refusal
 * leads to the "denied" screen, a dismissed dialog never does; a grant shows the current photos,
 * an unreadable library the failure screen with a retry.
 *
 * Robolectric only provides android.net.Uri here.
 */
@RunWith(AndroidJUnit4::class)
@OptIn(ExperimentalCoroutinesApi::class)
class PhotoAccessViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val photos = FakePhotoLibrary(photos(3))
    private val store = FakeAskedStore()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    /** Outlives every ViewModel, as the file on the device does: a new ViewModel on it is a restarted app. */
    private val sortingStore = MemorySortingStore()

    private fun viewModel() = PhotoAccessViewModel(photos, store, dispatcher, sortingStore)

    /** Taps [decision] for photo [id] and waits until it is saved and the next photo shows. */
    private fun PhotoAccessViewModel.decided(
        id: Int,
        decision: Decision,
    ) {
        decide(photo(id).uri, decision)
        dispatcher.scheduler.advanceUntilIdle()
    }

    private fun PhotoAccessViewModel.ask(
        granted: Boolean,
        rationale: Boolean,
    ) {
        onRequestStarted()
        onPermissionResult(granted = granted, rationale = rationale)
    }

    // A start with access shows the loading indicator, never the first-ask screen.
    @Test
    fun startWithAccessShowsLoading() =
        runTest(dispatcher) {
            val vm = viewModel()
            vm.refresh(granted = true, rationale = false)

            assertEquals(PhotoAccessState.Loading, vm.state.value)
        }

    // An unreadable library is no empty gallery and no crash: the failure screen (1c) instead.
    @Test
    fun unavailableLibraryShowsLoadFailed() =
        runTest(dispatcher) {
            photos.unavailable = true
            val vm = viewModel()
            vm.refresh(granted = true, rationale = false)
            advanceUntilIdle()

            assertEquals(PhotoAccessState.LoadFailed, vm.state.value)
        }

    // "Try again" shows the loading indicator and then the current photos.
    @Test
    fun retryAfterFailureShowsLoadingThenThePhotos() =
        runTest(dispatcher) {
            photos.unavailable = true
            val vm = viewModel()
            vm.refresh(granted = true, rationale = false)
            advanceUntilIdle()

            photos.unavailable = false
            vm.retry()
            assertEquals(PhotoAccessState.Loading, vm.state.value)
            advanceUntilIdle()

            assertEquals(PhotoAccessState.Granted(photos(3)), vm.state.value)
        }

    // Every return to the app reloads; the shown photos must not flicker to the loading indicator.
    @Test
    fun returningToTheAppKeepsThePhotosWhileReloading() =
        runTest(dispatcher) {
            val vm = viewModel()
            vm.refresh(granted = true, rationale = false)
            advanceUntilIdle()

            vm.refresh(granted = true, rationale = false)

            assertEquals(PhotoAccessState.Granted(photos(3)), vm.state.value)
        }

    // A failed reload on returning to the app must not take away what is shown: photos and round stay.
    @Test
    fun failedReloadKeepsThePhotosAndTheRound() =
        runTest(dispatcher) {
            val vm = roundRunning()
            val round = vm.round.value

            photos.unavailable = true
            vm.refresh(granted = true, rationale = false)
            advanceUntilIdle()

            assertEquals(PhotoAccessState.Granted(photos(3)), vm.state.value)
            assertEquals(round, vm.round.value)
        }

    // A load overtaken by the next refresh is cancelled; that is no failure and must never show 1c.
    @Test
    fun overtakenLoadNeverShowsLoadFailed() =
        runTest(dispatcher) {
            val seen = mutableListOf<PhotoAccessState>()
            lateinit var vm: PhotoAccessViewModel
            var calls = 0
            vm =
                PhotoAccessViewModel(
                    {
                        // The second refresh arrives while the first load is still running.
                        if (++calls == 1) vm.refresh(granted = true, rationale = false)
                        photos(3)
                    },
                    store,
                    dispatcher,
                    sortingStore,
                )
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.state.toList(seen) }

            vm.refresh(granted = true, rationale = false)
            advanceUntilIdle()

            assertEquals(2, calls)
            assertFalse(PhotoAccessState.LoadFailed in seen)
            assertEquals(PhotoAccessState.Granted(photos(3)), vm.state.value)
        }

    @Test
    fun neverAskedShowsFirstAsk() =
        runTest(dispatcher) {
            val vm = viewModel()
            vm.refresh(granted = false, rationale = false)
            advanceUntilIdle()

            assertEquals(PhotoAccessState.NotAsked, vm.state.value)
        }

    @Test
    fun firstRefusalShowsRefusedAndIsRemembered() =
        runTest(dispatcher) {
            val vm = viewModel()
            vm.ask(granted = false, rationale = true)
            advanceUntilIdle()

            assertEquals(PhotoAccessState.Refused, vm.state.value)
            assertTrue(store.asked)
        }

    // Tapping outside the dialog is no refusal, but leaves rationale false.
    @Test
    fun dismissedDialogShowsRefusedNotDenied() =
        runTest(dispatcher) {
            val vm = viewModel()
            vm.ask(granted = false, rationale = false)
            advanceUntilIdle()

            assertEquals(PhotoAccessState.Refused, vm.state.value)
        }

    @Test
    fun secondRefusalShowsDenied() =
        runTest(dispatcher) {
            val vm = viewModel()
            vm.ask(granted = false, rationale = true)
            vm.ask(granted = false, rationale = false)
            advanceUntilIdle()

            assertEquals(PhotoAccessState.Denied, vm.state.value)
        }

    @Test
    fun refusalSurvivesProcessDeath() =
        runTest(dispatcher) {
            viewModel().ask(granted = false, rationale = true)
            advanceUntilIdle()

            val recreated = viewModel()
            recreated.refresh(granted = false, rationale = true)
            advanceUntilIdle()

            assertEquals(PhotoAccessState.Refused, recreated.state.value)
        }

    // After process death the system no longer reports a rationale; the stored refusal must win.
    @Test
    fun dismissedDialogSurvivesProcessDeathAsRefused() =
        runTest(dispatcher) {
            viewModel().ask(granted = false, rationale = false)
            advanceUntilIdle()

            val recreated = viewModel()
            recreated.refresh(granted = false, rationale = false)
            advanceUntilIdle()

            assertEquals(PhotoAccessState.Refused, recreated.state.value)
        }

    @Test
    fun denialSurvivesProcessDeath() =
        runTest(dispatcher) {
            viewModel().apply {
                ask(granted = false, rationale = true)
                ask(granted = false, rationale = false)
            }
            advanceUntilIdle()

            val recreated = viewModel()
            recreated.refresh(granted = false, rationale = false)
            advanceUntilIdle()

            assertEquals(PhotoAccessState.Denied, recreated.state.value)
        }

    @Test
    fun grantShowsThePhotos() =
        runTest(dispatcher) {
            val vm = viewModel()
            vm.ask(granted = true, rationale = false)
            advanceUntilIdle()

            assertEquals(PhotoAccessState.Granted(photos(3)), vm.state.value)
        }

    @Test
    fun grantWithoutPhotosShowsNone() =
        runTest(dispatcher) {
            photos.photos = emptyList()
            val vm = viewModel()
            vm.ask(granted = true, rationale = false)
            advanceUntilIdle()

            assertEquals(PhotoAccessState.Granted(emptyList()), vm.state.value)
        }

    // Grant given later in the system settings, back in the app via onResume.
    @Test
    fun refreshAfterDenialPicksUpGrantAndCurrentPhotos() =
        runTest(dispatcher) {
            val vm = viewModel()
            vm.ask(granted = false, rationale = true)
            vm.ask(granted = false, rationale = false)
            advanceUntilIdle()

            photos.photos = photos(7)
            vm.refresh(granted = true, rationale = false)
            advanceUntilIdle()

            assertEquals(PhotoAccessState.Granted(photos(7)), vm.state.value)
        }

    // Access revoked in the system settings while the app was in the background.
    @Test
    fun refreshAfterRevokeShowsRefused() =
        runTest(dispatcher) {
            val vm = viewModel()
            vm.ask(granted = true, rationale = false)
            advanceUntilIdle()

            vm.refresh(granted = false, rationale = true)
            advanceUntilIdle()

            assertEquals(PhotoAccessState.Refused, vm.state.value)
        }

    // After a grant, an auto-revoke for disuse lets the app ask again: Refused, not a dead-end Denied.
    @Test
    fun grantAfterRationaleForgetsTheDenialPath() =
        runTest(dispatcher) {
            val vm = viewModel()
            vm.ask(granted = false, rationale = true)
            vm.refresh(granted = true, rationale = false)
            advanceUntilIdle()

            vm.refresh(granted = false, rationale = false)
            advanceUntilIdle()

            assertEquals(PhotoAccessState.Refused, vm.state.value)
        }

    // The first round starts only on request, holds the newest photos, and leaving it returns to the start.
    @Test
    fun startRoundHoldsTheNewestPhotosAndLeaveRoundEndsIt() =
        runTest(dispatcher) {
            photos.photos = photos(MANY)
            val vm = viewModel()
            vm.refresh(granted = true, rationale = false)
            advanceUntilIdle()
            assertNull(vm.round.value)

            vm.startRound()
            advanceUntilIdle()
            assertEquals(firstRound(photos.photos), vm.round.value)

            vm.leaveRound()
            advanceUntilIdle()
            assertNull(vm.round.value)
        }

    @Test
    fun withoutPhotosNoRoundStarts() =
        runTest(dispatcher) {
            photos.photos = emptyList()
            val vm = viewModel()
            vm.refresh(granted = true, rationale = false)
            advanceUntilIdle()

            vm.startRound()
            advanceUntilIdle()

            assertNull(vm.round.value)
        }

    // No access, no photos: neither while checking nor before the first ask.
    @Test
    fun withoutAccessNoRoundStarts() =
        runTest(dispatcher) {
            val vm = viewModel()
            vm.startRound()
            assertNull(vm.round.value)

            vm.refresh(granted = false, rationale = false)
            advanceUntilIdle()
            vm.startRound()
            advanceUntilIdle()

            assertNull(vm.round.value)
        }

    // Coming back to the app re-checks access; a running round must survive that.
    @Test
    fun returningToTheAppKeepsTheRound() =
        runTest(dispatcher) {
            val vm = viewModel()
            vm.refresh(granted = true, rationale = false)
            advanceUntilIdle()
            vm.startRound()
            advanceUntilIdle()
            val round = vm.round.value

            vm.refresh(granted = true, rationale = false)
            advanceUntilIdle()

            assertEquals(round, vm.round.value)
        }

    // A round from before a revoke must not reappear after a new grant: the user starts fresh at the start screen.
    @Test
    fun regrantAfterRevokeStartsWithoutTheOldRound() =
        runTest(dispatcher) {
            val vm = roundRunning()

            vm.refresh(granted = false, rationale = false)
            vm.refresh(granted = true, rationale = false)
            advanceUntilIdle()

            assertNull(vm.round.value)
        }

    // The same when the revoke only shows while loading the photos.
    @Test
    fun regrantAfterRevokeDuringLoadStartsWithoutTheOldRound() =
        runTest(dispatcher) {
            val vm = roundRunning()
            photos.revoked = true
            vm.refresh(granted = true, rationale = false)
            advanceUntilIdle()

            photos.revoked = false
            vm.refresh(granted = true, rationale = false)
            advanceUntilIdle()

            assertNull(vm.round.value)
        }

    // Each tap decides for the photo shown and moves the round on.
    @Test
    fun decideRecordsTheDecisionAndShowsTheNextPhoto() =
        runTest(dispatcher) {
            val vm = roundRunning()

            vm.decided(0, Decision.TRASH)

            val round = checkNotNull(vm.round.value)
            assertEquals(mapOf(photo(0).uri to Decision.TRASH), round.decisions)
            assertEquals(photo(1), round.current)
        }

    // Without a round a stray decision changes nothing.
    @Test
    fun decideWithoutRoundDoesNothing() =
        runTest(dispatcher) {
            val vm = viewModel()
            vm.refresh(granted = true, rationale = false)
            advanceUntilIdle()

            vm.decided(0, Decision.TRASH)

            assertNull(vm.round.value)
        }

    // Swiped away, force-stopped, phone restarted, ended by Android (D) or rotated (K): the same photo
    // with the same "x of 10" comes back, every decision with it.
    @Test
    fun roundAndDecisionsSurviveARestart() =
        runTest(dispatcher) {
            val vm = roundRunning()
            vm.decided(0, Decision.TRASH)
            vm.decided(1, Decision.TREASURE)
            val before = vm.round.value

            val recreated = viewModel()
            recreated.refresh(granted = true, rationale = false)
            advanceUntilIdle()

            assertEquals(before, recreated.round.value)
        }

    // Access revoked in the settings (A) kills the app; the restored round must not survive the
    // check on return, not even after a new grant. The decisions stay.
    @Test
    fun revokeKillingTheAppEndsTheRestoredRound() =
        runTest(dispatcher) {
            roundRunning().decided(0, Decision.TRASH)

            val recreated = viewModel()
            recreated.refresh(granted = false, rationale = false)
            recreated.refresh(granted = true, rationale = false)
            advanceUntilIdle()

            assertNull(recreated.round.value)
            assertEquals(mapOf(photo(0).uri to entry(0, Decision.TRASH)), sortingStore.sorting.decided)
        }

    // Back in the app with none of the round's photos visible (e.g. partial access with nothing
    // selected): the user finished nothing, so the start screen comes, never "round done" (UX FINAL).
    @Test
    fun returningWithNoneOfTheRoundsPhotosLeadsBackToTheStart() =
        runTest(dispatcher) {
            val vm = roundRunning()
            vm.decided(0, Decision.TRASH)

            photos.photos = emptyList()
            vm.refresh(granted = true, rationale = false)
            advanceUntilIdle()

            assertNull(vm.round.value)
        }

    // A round the user finished stays finished on return, even when its photos are gone meanwhile.
    @Test
    fun aFinishedRoundStaysFinishedOnReturn() =
        runTest(dispatcher) {
            val vm = roundRunning()
            repeat(3) { vm.decided(it, Decision.TREASURE) }
            val done = checkNotNull(vm.round.value)

            vm.refresh(granted = true, rationale = false)
            advanceUntilIdle()
            assertEquals(done, vm.round.value)

            photos.photos = listOf(photo(1))
            vm.refresh(granted = true, rationale = false)
            advanceUntilIdle()
            assertNull(checkNotNull(vm.round.value).current)
        }

    // Back in the app after deleting a photo elsewhere (C): it leaves the round, decisions stay.
    @Test
    fun returningToTheAppDropsVanishedPhotosFromTheRound() =
        runTest(dispatcher) {
            val vm = roundRunning()
            vm.decided(0, Decision.TRASH)
            vm.decided(1, Decision.TREASURE)

            photos.photos = listOf(photo(1), photo(2))
            vm.refresh(granted = true, rationale = false)
            advanceUntilIdle()

            val round = checkNotNull(vm.round.value)
            assertEquals(listOf(photo(1), photo(2)), round.photos)
            assertEquals(mapOf(photo(1).uri to Decision.TREASURE), round.decisions)
        }

    // Every round shown is already on the device: ending the app right after a tap loses nothing.
    @Test
    fun everyRoundShownIsAlreadySaved() =
        runTest(dispatcher) {
            val seen = mutableListOf<Round?>()
            val unsaved = mutableListOf<Round?>()
            val vm = viewModel()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                vm.round.collect {
                    seen += it
                    if (it != sortingStore.sorting.round) unsaved += it
                }
            }

            vm.refresh(granted = true, rationale = false)
            advanceUntilIdle()
            vm.startRound()
            advanceUntilIdle()
            vm.decided(0, Decision.TRASH)
            vm.leaveRound()
            advanceUntilIdle()

            assertEquals(4, seen.size)
            assertEquals(emptyList<Round?>(), unsaved)
        }

    // Decisions outlive their round: leaving it, starting the next one or losing access never drop one.
    @Test
    fun decisionsStayAfterTheRoundEnds() =
        runTest(dispatcher) {
            val vm = roundRunning()
            vm.decided(0, Decision.TRASH)
            vm.decided(1, Decision.TREASURE)
            vm.decided(2, Decision.LATER)
            val all =
                mapOf(
                    photo(0).uri to entry(0, Decision.TRASH),
                    photo(1).uri to entry(1, Decision.TREASURE),
                    photo(2).uri to entry(2, Decision.LATER),
                )
            assertEquals(all, sortingStore.sorting.decided)

            vm.leaveRound()
            advanceUntilIdle()
            vm.startRound()
            advanceUntilIdle()
            vm.refresh(granted = false, rationale = false)
            advanceUntilIdle()

            assertEquals(all, sortingStore.sorting.decided)
        }

    // Sorting on after a restart adds to what was decided before; nothing from before the restart is lost.
    @Test
    fun decisionsFromBeforeARestartStayWhenSortingGoesOn() =
        runTest(dispatcher) {
            roundRunning().decided(0, Decision.TREASURE)

            val recreated = viewModel()
            recreated.refresh(granted = true, rationale = false)
            advanceUntilIdle()
            recreated.decided(1, Decision.TRASH)

            assertEquals(
                mapOf(photo(0).uri to entry(0, Decision.TREASURE), photo(1).uri to entry(1, Decision.TRASH)),
                sortingStore.sorting.decided,
            )
        }

    // After "Runde geschafft" the next opening shows the start, never the old round.
    @Test
    fun reopeningAfterAFinishedRoundShowsTheStart() =
        runTest(dispatcher) {
            val vm = roundRunning()
            repeat(3) { vm.decided(it, Decision.TREASURE) }

            val recreated = viewModel()
            recreated.refresh(granted = true, rationale = false)
            advanceUntilIdle()

            assertNull(recreated.round.value)
        }

    // Reopened after a photo was deleted elsewhere and new ones were taken: the round shrinks, new ones stay out.
    @Test
    fun aRestoredRoundShrinksAndTakesNoNewPhotos() =
        runTest(dispatcher) {
            roundRunning().decided(0, Decision.TRASH)
            photos.photos = listOf(photo(9), photo(1), photo(2))

            val recreated = viewModel()
            recreated.refresh(granted = true, rationale = false)
            advanceUntilIdle()

            assertEquals(Round(listOf(photo(1), photo(2))), recreated.round.value)
        }

    // Reopened with none of the round's photos left: the start, not an empty round.
    @Test
    fun aRestoredRoundWithoutPhotosLeadsToTheStart() =
        runTest(dispatcher) {
            roundRunning().decided(0, Decision.TRASH)
            photos.photos = listOf(photo(9))

            val recreated = viewModel()
            recreated.refresh(granted = true, rationale = false)
            advanceUntilIdle()

            assertNull(recreated.round.value)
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

            vm.leaveRound()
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

    /** What the store keeps for photo [id] decided as [decision]. */
    private fun entry(
        id: Int,
        decision: Decision,
    ) = Decided(decision, photo(id).dateModified, photo(id).size)

    private fun roundRunning(): PhotoAccessViewModel {
        val vm = viewModel()
        vm.refresh(granted = true, rationale = false)
        dispatcher.scheduler.advanceUntilIdle()
        vm.startRound()
        dispatcher.scheduler.advanceUntilIdle()
        checkNotNull(vm.round.value)
        return vm
    }

    // Access revoked between the check and the query: no crash, the normal "not allowed" path instead.
    private fun revokedDuringLoad(): PhotoAccessState {
        val vm = PhotoAccessViewModel({ throw SecurityException("revoked") }, store, dispatcher, sortingStore)
        vm.refresh(granted = true, rationale = false)
        dispatcher.scheduler.advanceUntilIdle()
        return vm.state.value
    }

    @Test
    fun revokedDuringLoadBeforeAnyAskShowsFirstAsk() =
        runTest(dispatcher) {
            assertEquals(PhotoAccessState.NotAsked, revokedDuringLoad())
        }

    // Even after an earlier rationale it is Refused, never Denied: the grant reset the denial path.
    @Test
    fun revokedDuringLoadAfterAskShowsRefusedNeverDenied() =
        runTest(dispatcher) {
            store.asked = true
            store.sawRationale = true

            assertEquals(PhotoAccessState.Refused, revokedDuringLoad())
        }

    private companion object {
        const val MANY = 12
    }
}

private class FakePhotoLibrary(
    var photos: List<Photo>,
) : PhotoLibrary {
    var revoked = false
    var unavailable = false

    override fun photos(): List<Photo> =
        when {
            revoked -> throw SecurityException("revoked")
            unavailable -> throw PhotoLibraryUnavailableException()
            else -> photos
        }
}

private class FakeAskedStore : AskedStore {
    override var asked: Boolean = false
    override var sawRationale: Boolean = false
}
