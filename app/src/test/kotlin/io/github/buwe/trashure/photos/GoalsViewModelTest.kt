package io.github.buwe.trashure.photos

import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import java.io.File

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

    /** What MediaStore lists; photos leave it once Android moved them to the bin. */
    private var listed = library
    private val camera = Goal(folders = setOf(CAMERA))
    private val cameraPhotos = library.filter { it.folder == CAMERA }

    @get:Rule
    internal val app = AppOnStores { listed }
    private val dispatcher = app.dispatcher
    private val sortingStore = app.sortingStore

    private fun settle() = app.settle()

    private fun opened() = app.opened()

    @get:Rule
    val folder = TemporaryFolder()

    /** The app ended and started anew on what the real file on the phone kept of the last save. */
    private fun restartedOnFile(): PhotoAccessViewModel {
        val file = FileSortingStore(File(folder.root, "sorting"))
        file.save(sortingStore.sorting)
        sortingStore.sorting = file.load()
        return opened()
    }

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

    // Promise 5 with a storage error, a goal of several folders and years (PR 10, items 2 and 3): a goal that
    // cannot be saved is not there and says so until a retry works.
    @Test
    fun aGoalThatCannotBeSavedShowsStorageFullUntilARetryWorks() =
        runTest(dispatcher) {
            val several = Goal(folders = setOf(CAMERA, WHATSAPP), years = setOf(Y2021, Y2023))
            val vm = opened()
            sortingStore.full = true
            vm.saved(several)

            assertTrue(vm.storageFull.value)
            assertNull(opened().goal.value)

            sortingStore.full = false
            vm.retrySave()
            settle()

            assertFalse(vm.storageFull.value)
            assertEquals(several, opened().goal.value)
        }

    // PR 10, items 2 and 3 after a process death: a goal of two folders and two years apart comes back with the
    // same number and takes the photos of both folders in both years in order, never one of the third folder or
    // of the year between.
    @Test
    fun aGoalOfFoldersAndYearsCountsAndTakesTheSameAfterARestart() =
        runTest(dispatcher) {
            listed =
                library.mapIndexed { i, photo ->
                    photo.copy(folder = FOLDERS[i % FOLDERS.size], year = YEARS[i % YEARS.size])
                }
            val goal = Goal(folders = setOf(SCREENSHOTS, CAMERA), years = setOf(Y2023, Y2021))
            val ofGoal = listed.filter { it.folder != WHATSAPP && it.year != Y2022 }
            val vm = opened()
            assertEquals(ofGoal.size, vm.goals.count(goal))
            vm.saved(goal)

            val restarted = restartedOnFile()
            assertEquals(goal, restarted.goal.value)
            assertEquals(ofGoal.size, restarted.goals.count(goal))
            restarted.started()

            assertEquals(ofGoal, restarted.round.value?.photos)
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

    /** A goal's round with its first photos decided as [decisions] say, in order, then ✕: the round waits paused. */
    private fun PhotoAccessViewModel.pausedWith(vararg decisions: Decision) {
        saved(camera)
        started()
        decisions.forEachIndexed { index, decision -> decided(cameraPhotos[index], decision) }
        steps.pauseRound()
        settle()
    }

    private fun PhotoAccessViewModel.removed() {
        goals.remove()
        settle()
    }

    private fun PhotoAccessViewModel.binRequested() {
        trash.request()
        settle()
    }

    // PR 10, item 1: "Ziel entfernen" in a pause ends the round like any round's end: "Runde geschafft" with
    // what was decided, every photo not decided yet stays open for later rounds.
    @Test
    fun removingTheGoalInAPauseEndsTheRound() =
        runTest(dispatcher) {
            val vm = opened()
            vm.pausedWith(Decision.TRASH, Decision.TREASURE)

            vm.removed()

            assertNull(vm.goal.value)
            assertEquals(listOf(cameraPhotos[0], cameraPhotos[1]), vm.round.value?.photos)
            assertNull(vm.round.value?.current)
            assertEquals(LIBRARY - 2, vm.goals.count(Goal()))
        }

    // PR 10, item 1, the bin: only Trash goes to Android's dialog, never Treasure, never a photo not decided;
    // nothing is gone before "Zulassen".
    @Test
    fun theBinAfterRemovingInAPauseAsksOnlyForTrash() =
        runTest(dispatcher) {
            val vm = opened()
            vm.pausedWith(Decision.TRASH, Decision.TREASURE, Decision.TRASH)
            vm.removed()

            vm.binRequested()

            assertEquals(listOf(listOf(cameraPhotos[0].uri, cameraPhotos[2].uri)), app.photoTrash.requests)
            assertEquals(Decision.TRASH, vm.decided.value[cameraPhotos[0].uri]?.decision)
        }

    // PR 10, item 1, "Ablehnen": as at any round's end "Runde geschafft" stays with its Trash; the goal is gone.
    @Test
    fun refusingTheBinAfterRemovingInAPauseKeepsRoundDone() =
        runTest(dispatcher) {
            val vm = opened()
            vm.pausedWith(Decision.TRASH)
            vm.removed()
            vm.binRequested()
            val done = vm.round.value

            vm.trash.result(allowed = false)
            settle()

            assertEquals(done, vm.round.value)
            assertEquals(listOf(cameraPhotos[0]), vm.round.value?.trashable(listed))
            assertNull(vm.goal.value)
        }

    // PR 10, item 1, process death while Android's dialog is open: after "Zulassen" the photos asked for still
    // count, and the next round is ten in order, without the old goal.
    @Test
    fun theBinsAnswerCountsAfterARestartWhileItsDialogWasOpen() =
        runTest(dispatcher) {
            val vm = opened()
            vm.pausedWith(Decision.TRASH)
            vm.removed()
            vm.binRequested()
            listed = library - cameraPhotos[0]

            val restarted = opened()
            restarted.trash.result(allowed = true)
            settle()

            assertEquals(1, restarted.trash.binned.value)
            assertNull(restarted.round.value)
            restarted.started()
            assertEquals(listed.take(TEN), restarted.round.value?.photos)
        }

    // PR 10, item 1: a paused round without any decision ends at the start; the next round is ten in order.
    @Test
    fun removingTheGoalOfAnUntouchedPauseLeadsToTenInOrder() =
        runTest(dispatcher) {
            val vm = opened()
            vm.pausedWith()

            vm.removed()
            assertNull(vm.round.value)
            vm.started()

            assertEquals(library.take(TEN), vm.round.value?.photos)
            assertEquals(emptyList<Any>(), app.photoTrash.requests)
        }

    // PR 10, item 1 with a storage error: the goal and the paused round stay as they were, after a restart too,
    // and "storage full" shows until a retry ends the round.
    @Test
    fun removingInAPauseWithStorageFullKeepsThePauseUntilARetryWorks() =
        runTest(dispatcher) {
            val vm = opened()
            vm.pausedWith(Decision.TRASH)
            val paused = checkNotNull(vm.paused.value)
            sortingStore.full = true

            vm.removed()

            assertTrue(vm.storageFull.value)
            assertEquals(camera, opened().goal.value)
            assertEquals(paused, opened().paused.value)

            sortingStore.full = false
            vm.retrySave()
            settle()

            val restarted = opened()
            assertNull(restarted.goal.value)
            assertNull(restarted.paused.value)
            assertEquals(listOf(cameraPhotos[0]), restarted.round.value?.photos)
        }

    // PR 10, item 1, "Erst fortsetzen": a goal made in a pause leaves the paused round as it is; it begins
    // with the next round.
    @Test
    fun aGoalMadeInAPauseBeginsAfterThePausedRound() =
        runTest(dispatcher) {
            val vm = opened()
            vm.started()
            vm.decided(library[0], Decision.TRASH)
            vm.steps.pauseRound()
            settle()
            val paused = checkNotNull(vm.paused.value)

            vm.saved(Goal(folders = setOf(WHATSAPP)))
            assertEquals(paused, vm.paused.value)
            vm.started()

            assertEquals(paused, vm.round.value)
        }

    // PR 10, item 1 (page rev 7): a goal made in the pause of a round that is not its own leaves that round
    // paused when it is removed again, after a restart too; only the goal is gone.
    @Test
    fun removingAGoalMadeInThePauseOfARoundOfTenKeepsThatRoundPaused() =
        runTest(dispatcher) {
            val vm = opened()
            vm.started()
            vm.decided(library[0], Decision.TRASH)
            vm.steps.pauseRound()
            settle()
            vm.saved(camera)
            val restarted = restartedOnFile()
            // As the file keeps it: no folder of a round's photos.
            val paused = checkNotNull(restarted.paused.value)

            restarted.removed()

            assertNull(restarted.goal.value)
            assertEquals(paused, restarted.paused.value)
            assertEquals(paused, restartedOnFile().paused.value)
            assertEquals(emptyList<Any>(), app.photoTrash.requests)
        }

    // PR 10, item 1, the counter-check (page rev 7): the paused round of the goal itself still ends on "Runde
    // geschafft" when the goal is removed after a restart.
    @Test
    fun removingTheGoalAfterARestartStillEndsItsOwnPausedRound() =
        runTest(dispatcher) {
            opened().pausedWith(Decision.TRASH)

            val restarted = restartedOnFile()
            restarted.removed()

            assertNull(restarted.goal.value)
            assertNull(restarted.paused.value)
            // The file keeps no folder of a round's photos: what counts is which photos stay on the board.
            val onBoard = checkNotNull(restarted.round.value).photos.map { it.uri }
            assertEquals(listOf(cameraPhotos[0].uri), onBoard)
            assertNull(restartedOnFile().paused.value)
        }

    /** Every photo of the round on screen decided, Trash and Treasure in turn, then "Zurück zum Start". */
    private fun PhotoAccessViewModel.throughTheRound() {
        checkNotNull(round.value).photos.forEachIndexed { i, photo ->
            decided(photo, if (i % 2 == 0) Decision.TRASH else Decision.TREASURE)
        }
        steps.leaveRound()
        settle()
    }

    private fun progress() = sortingStore.sorting.goalProgress(listed)

    // PR 11, item 1 with a process death in the middle of the goal's round: the file keeps no folder of a
    // round's photos, yet a decision after the restart counts for the goal as one before it does.
    @Test
    fun decisionsCountForTheGoalAcrossARestart() =
        runTest(dispatcher) {
            val vm = opened()
            vm.saved(camera)
            vm.started()
            vm.decided(cameraPhotos[0], Decision.TRASH)

            val restarted = restartedOnFile()
            restarted.decided(cameraPhotos[1], Decision.TREASURE)

            assertEquals(GoalProgress(done = 2, total = cameraPhotos.size), progress())
            restartedOnFile()
            assertEquals(GoalProgress(done = 2, total = cameraPhotos.size), progress())
        }

    // PR 11, item 1: a goal made in the pause of a round of ten counts that round's photos of the goal decided
    // after it was made, never those decided before.
    @Test
    fun aGoalMadeInAPauseCountsOnlyWhatIsDecidedAfterwards() =
        runTest(dispatcher) {
            val vm = opened()
            vm.started()
            vm.decided(library[0], Decision.TRASH)
            vm.steps.pauseRound()
            settle()
            vm.saved(camera)
            vm.started()
            vm.decided(library[1], Decision.TRASH)
            vm.decided(library[2], Decision.TREASURE)

            // Photo 0 was decided before the goal: neither counted nor open.
            assertEquals(GoalProgress(done = 1, total = cameraPhotos.size - 1), progress())
        }

    // PR 11, item 1: saving a new goal starts it at "0 von …"; removing the goal forgets its count, so a goal
    // made later never inherits it.
    @Test
    fun aNewGoalStartsAtZeroAndRemovingForgetsTheCount() =
        runTest(dispatcher) {
            val vm = opened()
            vm.saved(camera)
            vm.started()
            vm.decided(cameraPhotos[0], Decision.TRASH)
            vm.steps.pauseRound()
            settle()

            vm.saved(Goal(folders = setOf(CAMERA, WHATSAPP)))
            assertEquals(GoalProgress(done = 0, total = LIBRARY - 1), progress())

            vm.removed()
            vm.saved(camera)
            assertEquals(GoalProgress(done = 0, total = cameraPhotos.size - 1), progress())
        }

    // PR 11, item 1: a goal through shows "Ziel geschafft!" until the next round starts, after a process death
    // too; that round is ten in order as without a goal. A new photo of the goal opens it again, and once through
    // again it is cheered again.
    @Test
    fun aGoalThroughIsCheeredOnceUntilTheNextRoundAndAgainWhenThroughAgain() =
        runTest(dispatcher) {
            val vm = opened()
            vm.saved(camera)
            vm.started()
            vm.throughTheRound()

            assertEquals(GoalProgress(done = cameraPhotos.size, total = cameraPhotos.size), progress())
            assertTrue(checkNotNull(progress()).finished)
            assertFalse(sortingStore.sorting.goalCheered)

            val restarted = restartedOnFile()
            assertFalse(sortingStore.sorting.goalCheered)
            restarted.started()
            assertTrue(sortingStore.sorting.goalCheered)
            assertEquals(library.filter { it.folder == WHATSAPP }.take(TEN), restarted.round.value?.photos)
            restarted.throughTheRound()

            val newPhoto = photo(LIBRARY).copy(folder = CAMERA)
            listed = library + newPhoto
            assertFalse(checkNotNull(progress()).finished)
            // The app sees the new photo once it reads the library again, as on its next start.
            val again = opened()
            again.started()
            assertEquals(listOf(newPhoto), again.round.value?.photos)
            assertFalse(sortingStore.sorting.goalCheered)
            again.throughTheRound()
            assertTrue(checkNotNull(progress()).finished)
            assertFalse(sortingStore.sorting.goalCheered)
        }

    private companion object {
        const val LIBRARY = 30
        const val TEN = 10
        const val CAMERA = "Camera"
        const val WHATSAPP = "WhatsApp Images"
        const val SCREENSHOTS = "Screenshots"
        val FOLDERS = listOf(CAMERA, WHATSAPP, SCREENSHOTS)
        const val Y2021 = 2021
        const val Y2022 = 2022
        const val Y2023 = 2023

        // Four to the three folders: every folder has photos of every year.
        val YEARS = listOf(Y2021, Y2022, Y2023, Y2021)
    }
}
