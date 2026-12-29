package io.github.buwe.trashure.photos

import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * PR 11, the device test (page rev 10, Uwe: „A endet mit Papierkorb-Dialog“): a goal tapped while a round waits
 * paused ends that round as "Ziel entfernen" does, then the goal tapped is the one to start.
 *
 * Robolectric only provides android.net.Uri here.
 */
@RunWith(AndroidJUnit4::class)
class GoalTappedInAPauseTest {
    // Even ids in Camera, odd ids in WhatsApp; more than ten of each, so a round of ten would show.
    private val library = List(LIBRARY) { photo(it).copy(folder = if (it % 2 == 0) CAMERA else WHATSAPP) }
    private val camera = Goal(folders = setOf(CAMERA))
    private val cameraPhotos = library.filter { it.folder == CAMERA }
    private val whatsapp = Goal(folders = setOf(WHATSAPP))
    private val whatsappPhotos = library.filter { it.folder == WHATSAPP }

    @get:Rule
    internal val app = AppOnStores { library }
    private val dispatcher = app.dispatcher
    private val sortingStore = app.sortingStore

    private fun settle() = app.settle()

    private fun opened() = app.opened()

    private fun PhotoAccessViewModel.saved(goal: Goal) {
        goals.save(goal)
        settle()
    }

    private fun PhotoAccessViewModel.started() {
        steps.startRound()
        settle()
    }

    private fun PhotoAccessViewModel.decided(
        photo: Photo,
        decision: Decision,
    ) {
        steps.decide(photo.uri, decision)
        settle()
    }

    /** A Kamera round with its first photo decided as [decision], then ✕: the round waits paused. */
    private fun PhotoAccessViewModel.pausedWith(decision: Decision) {
        saved(camera)
        started()
        decided(cameraPhotos[0], decision)
        steps.pauseRound()
        settle()
    }

    /** Row [index] of "Meine Ziele" tapped as it shows. */
    private fun PhotoAccessViewModel.chose(index: Int) {
        goals.choose(savedGoals.value[index].goal)
        settle()
    }

    private fun active() = sortingStore.sorting.activeGoal(library)

    private fun progress(index: Int) = sortingStore.sorting.goalProgress(library)[index]

    /** The goal "Ziel geschafft!" names, by its place in the list; null: no card. */
    private fun cheer() = sortingStore.sorting.cheer(library)

    // PR 11, device test (page rev 10, Uwe: „A endet mit Papierkorb-Dialog“): another goal tapped in a pause ends
    // the paused round as "Ziel entfernen" does: "Runde geschafft" with what was decided, no "Ziel geschafft!"; the
    // decision counts for its own goal, and the next round is the goal tapped.
    @Test
    fun aGoalTappedInAPauseEndsThePausedRound() =
        runTest(dispatcher) {
            val vm = opened()
            vm.saved(camera)
            vm.saved(whatsapp)
            vm.pausedWith(Decision.TRASH)

            vm.chose(1)
            assertNull(vm.paused.value)
            assertEquals(listOf(cameraPhotos[0]), vm.round.value?.photos)
            assertNull(vm.round.value?.current)
            vm.steps.leaveRound()
            settle()

            assertNull(cheer())
            assertEquals(GoalProgress(done = 1, total = cameraPhotos.size), progress(0))
            assertEquals(1, active())
            vm.started()
            assertEquals(whatsappPhotos, vm.round.value?.photos)
        }

    // PR 11, device test (UX FINAL): tapping the paused round's own goal changes nothing, the round goes on.
    @Test
    fun tappingThePausedRoundsOwnGoalKeepsItPaused() =
        runTest(dispatcher) {
            val vm = opened()
            vm.saved(camera)
            vm.saved(whatsapp)
            vm.pausedWith(Decision.TRASH)
            val paused = checkNotNull(vm.paused.value)

            vm.chose(0)

            assertEquals(paused, vm.paused.value)
            vm.started()
            assertEquals(cameraPhotos[1], vm.round.value?.current)
        }

    // PR 11, device test (UX FINAL): a paused round of ten, without a goal, ends the same way when a goal is tapped.
    @Test
    fun aGoalTappedInThePauseOfARoundOfTenEndsIt() =
        runTest(dispatcher) {
            val vm = opened()
            vm.started()
            vm.decided(library[0], Decision.TRASH)
            vm.steps.pauseRound()
            settle()
            vm.saved(camera)

            vm.chose(0)

            assertNull(vm.paused.value)
            assertEquals(listOf(library[0]), vm.round.value?.photos)
            assertNull(vm.round.value?.current)
        }

    // PR 11, device test with storage full: no half state, the round stays paused and the goal before stays
    // active until a retry ends the round and makes the goal tapped the active one.
    @Test
    fun aGoalTappedInAPauseWithStorageFullKeepsThePauseUntilARetryWorks() =
        runTest(dispatcher) {
            val vm = opened()
            vm.saved(camera)
            vm.saved(whatsapp)
            vm.pausedWith(Decision.TRASH)
            val paused = checkNotNull(vm.paused.value)
            sortingStore.full = true

            vm.chose(1)

            assertTrue(vm.storageFull.value)
            assertEquals(paused, opened().paused.value)
            assertEquals(0, active())
            sortingStore.full = false
            vm.retrySave()
            settle()
            assertNull(opened().paused.value)
            assertEquals(1, active())
        }

    private companion object {
        const val LIBRARY = 30
        const val CAMERA = "Camera"
        const val WHATSAPP = "WhatsApp Images"
    }
}
