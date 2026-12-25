package io.github.buwe.trashure.photos

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Promises: a refusal is remembered (also across process death); only a second real refusal
 * leads to the "denied" screen, a dismissed dialog never does; a grant shows the current count.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class PhotoAccessViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val photos = FakePhotoCountSource(count = 3)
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

    // A start with access must not flash the first-ask screen while counting.
    @Test
    fun startWithAccessShowsNoAccessScreenWhileCounting() =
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

    // Android 11+: tapping outside the dialog is no refusal, but leaves rationale false.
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
    fun grantShowsPhotoCount() =
        runTest(dispatcher) {
            val vm = viewModel()
            vm.ask(granted = true, rationale = false)
            advanceUntilIdle()

            assertEquals(PhotoAccessState.Granted(count = 3), vm.state.value)
        }

    @Test
    fun grantWithoutPhotosShowsZero() =
        runTest(dispatcher) {
            photos.count = 0
            val vm = viewModel()
            vm.ask(granted = true, rationale = false)
            advanceUntilIdle()

            assertEquals(PhotoAccessState.Granted(count = 0), vm.state.value)
        }

    // Grant given later in the system settings, back in the app via onResume.
    @Test
    fun refreshAfterDenialPicksUpGrantAndCurrentCount() =
        runTest(dispatcher) {
            val vm = viewModel()
            vm.ask(granted = false, rationale = true)
            vm.ask(granted = false, rationale = false)
            advanceUntilIdle()

            photos.count = 7
            vm.refresh(granted = true, rationale = false)
            advanceUntilIdle()

            assertEquals(PhotoAccessState.Granted(count = 7), vm.state.value)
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
}

private class FakePhotoCountSource(
    var count: Int,
) : PhotoCountSource {
    override fun count(): Int = count
}

private class FakeAskedStore : AskedStore {
    override var asked: Boolean = false
    override var sawRationale: Boolean = false
}
