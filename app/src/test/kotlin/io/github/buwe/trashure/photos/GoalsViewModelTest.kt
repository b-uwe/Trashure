package io.github.buwe.trashure.photos

import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Promises of PR 9, part 1 (page rev 13): "Neues Ziel" counts the photos still to decide (promise 2); the
 * goal's round takes all its open photos (promise 3); goal and progress survive the app being ended (promise 5);
 * "Ziel entfernen" removes only the goal, photos and decisions stay (D). A goal that cannot be saved or removed
 * shows "storage full" instead of looking done.
 *
 * Robolectric only provides android.net.Uri here.
 */
@RunWith(AndroidJUnit4::class)
class GoalsViewModelTest {
    // Even ids in Camera, odd ids in WhatsApp; more than ten of each, so a round of ten would show.
    private val library = List(LIBRARY) { photo(it).copy(folder = if (it % 2 == 0) CAMERA else WHATSAPP) }
    private val camera = Goal(folder = CAMERA)
    private val cameraPhotos = library.filter { it.folder == CAMERA }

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

    // Promise 2: the number under "Neues Ziel" is the goal's photos still to decide; Später still counts.
    @Test
    fun theNumberForANewGoalIsItsPhotosStillToDecide() =
        runTest(dispatcher) {
            val vm = opened()
            vm.started()
            vm.decided(library[0], Decision.TRASH)
            vm.decided(library[1], Decision.TREASURE)
            vm.decided(library[2], Decision.LATER)

            assertEquals(cameraPhotos.size - 1, vm.goals.count(camera))
            assertEquals(LIBRARY - 2, vm.goals.count(Goal()))
        }

    // Promises 3 and 5: the goal's round holds every open photo of the goal; after the app was ended the goal,
    // the round and its place in it are back.
    @Test
    fun aGoalsRoundTakesTheWholeGoalAndSurvivesARestart() =
        runTest(dispatcher) {
            val vm = opened()
            vm.saved(camera)
            vm.started()
            vm.decided(cameraPhotos[0], Decision.TRASH)
            val round = checkNotNull(vm.round.value)

            assertEquals(camera, vm.goal.value)
            assertEquals(cameraPhotos, round.photos)

            val restarted = opened()

            assertEquals(camera, restarted.goal.value)
            assertEquals(round, restarted.round.value)
            assertEquals(cameraPhotos[1], restarted.round.value?.current)
        }

    // Promise 5 with a storage error: a goal that cannot be saved is not there and says so until a retry works.
    @Test
    fun aGoalThatCannotBeSavedShowsStorageFullUntilARetryWorks() =
        runTest(dispatcher) {
            val vm = opened()
            sortingStore.full = true
            vm.saved(camera)

            assertTrue(vm.storageFull.value)
            assertNull(opened().goal.value)

            sortingStore.full = false
            vm.retrySave()
            settle()

            assertFalse(vm.storageFull.value)
            assertEquals(camera, opened().goal.value)
        }

    // D: "Ziel entfernen" removes only the goal: every decision stays, nothing goes to the bin, and the next
    // round is ten in order again.
    @Test
    fun removingAGoalKeepsEveryDecision() =
        runTest(dispatcher) {
            val decided =
                mapOf(
                    library[0].uri to Decided(Decision.TRASH, library[0].dateModified, library[0].size),
                    library[1].uri to Decided(Decision.TREASURE, library[1].dateModified, library[1].size),
                )
            sortingStore.sorting = Sorting.EMPTY.copy(decided = decided)
            val vm = opened()
            vm.saved(camera)

            vm.goals.remove()
            settle()

            assertNull(vm.goal.value)
            assertEquals(decided, opened().decided.value)
            assertEquals(emptyList<Any>(), app.photoTrash.requests)
            vm.started()
            assertEquals(library.drop(2).take(TEN), vm.round.value?.photos)
        }

    // D with a storage error: a goal that cannot be removed stays after a restart and says so until a retry works.
    @Test
    fun aGoalThatCannotBeRemovedShowsStorageFullUntilARetryWorks() =
        runTest(dispatcher) {
            val vm = opened()
            vm.saved(camera)
            sortingStore.full = true
            vm.goals.remove()
            settle()

            assertTrue(vm.storageFull.value)
            assertEquals(camera, opened().goal.value)

            sortingStore.full = false
            vm.retrySave()
            settle()

            assertFalse(vm.storageFull.value)
            assertNull(opened().goal.value)
        }

    private companion object {
        const val LIBRARY = 30
        const val TEN = 10
        const val CAMERA = "Camera"
        const val WHATSAPP = "WhatsApp Images"
    }
}
