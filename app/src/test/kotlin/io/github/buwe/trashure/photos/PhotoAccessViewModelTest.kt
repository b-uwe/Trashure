package io.github.buwe.trashure.photos

import android.net.Uri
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Promises: a refusal is remembered (also across process death); only a second real refusal
 * leads to the "denied" screen, a dismissed dialog never does; a grant shows the current photos.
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

    private fun viewModel() = PhotoAccessViewModel(photos, store, dispatcher)

    private fun PhotoAccessViewModel.ask(
        granted: Boolean,
        rationale: Boolean,
    ) {
        onRequestStarted()
        onPermissionResult(granted = granted, rationale = rationale)
    }

    // A start with access must not flash the first-ask screen while loading.
    @Test
    fun startWithAccessShowsNoAccessScreenWhileLoading() =
        runTest(dispatcher) {
            val vm = viewModel()
            vm.refresh(granted = true, rationale = false)

            assertEquals(PhotoAccessState.Checking, vm.state.value)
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
            assertEquals(firstRound(photos.photos), vm.round.value)

            vm.leaveRound()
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

    private fun roundRunning(): PhotoAccessViewModel {
        val vm = viewModel()
        vm.refresh(granted = true, rationale = false)
        dispatcher.scheduler.advanceUntilIdle()
        vm.startRound()
        checkNotNull(vm.round.value)
        return vm
    }

    // Access revoked between the check and the query: no crash, the normal "not allowed" path instead.
    private fun revokedDuringLoad(): PhotoAccessState {
        val vm = PhotoAccessViewModel({ throw SecurityException("revoked") }, store, dispatcher)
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

private fun photos(count: Int) = List(count) { Uri.parse("content://media/external/images/media/$it") }

private class FakePhotoLibrary(
    var photos: List<Uri>,
) : PhotoLibrary {
    var revoked = false

    override fun photos(): List<Uri> = if (revoked) throw SecurityException("revoked") else photos
}

private class FakeAskedStore : AskedStore {
    override var asked: Boolean = false
    override var sawRationale: Boolean = false
}
