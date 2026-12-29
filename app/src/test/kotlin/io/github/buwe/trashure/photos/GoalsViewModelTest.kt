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

    private fun PhotoAccessViewModel.goalList() = savedGoals.value.map { it.goal }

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

            assertEquals(listOf(camera), vm.goalList())
            assertEquals(cameraPhotos, round.photos)

            val restarted = opened()

            assertEquals(listOf(camera), restarted.goalList())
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
            assertEquals(emptyList<Goal>(), opened().goalList())

            sortingStore.full = false
            vm.retrySave()
            settle()

            assertFalse(vm.storageFull.value)
            assertEquals(listOf(several), opened().goalList())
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
            assertEquals(listOf(goal), restarted.goalList())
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

            vm.goals.remove(camera)
            settle()

            assertEquals(emptyList<Goal>(), vm.goalList())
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
            vm.goals.remove(camera)
            settle()

            assertTrue(vm.storageFull.value)
            assertEquals(listOf(camera), opened().goalList())

            sortingStore.full = false
            vm.retrySave()
            settle()

            assertFalse(vm.storageFull.value)
            assertEquals(emptyList<Goal>(), opened().goalList())
        }

    /** A goal's round with its first photos decided as [decisions] say, in order, then ✕: the round waits paused. */
    private fun PhotoAccessViewModel.pausedWith(vararg decisions: Decision) {
        saved(camera)
        started()
        decisions.forEachIndexed { index, decision -> decided(cameraPhotos[index], decision) }
        steps.pauseRound()
        settle()
    }

    /** "Ziel entfernen" on row [index] of "Meine Ziele" as it shows. */
    private fun PhotoAccessViewModel.removed(index: Int = 0) = removed(goalList()[index])

    private fun PhotoAccessViewModel.removed(goal: Goal) {
        goals.remove(goal)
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

            assertEquals(emptyList<Goal>(), vm.goalList())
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
            assertEquals(emptyList<Goal>(), vm.goalList())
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
            assertEquals(listOf(camera), opened().goalList())
            assertEquals(paused, opened().paused.value)

            sortingStore.full = false
            vm.retrySave()
            settle()

            val restarted = opened()
            assertEquals(emptyList<Goal>(), restarted.goalList())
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

            assertEquals(emptyList<Goal>(), restarted.goalList())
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

            assertEquals(emptyList<Goal>(), restarted.goalList())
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

    private fun progress(index: Int = 0) = sortingStore.sorting.goalProgress(listed)[index]

    /** The goal "Ziel geschafft!" names, by its place in the list; null: no card. */
    private fun cheer() = sortingStore.sorting.cheer(listed)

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

    // PR 11, items 1 and 2a: a new goal starts at "0 von …" below the others; removing a goal forgets its count,
    // so the same goal made again never inherits it.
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
            assertEquals(GoalProgress(done = 1, total = cameraPhotos.size), progress(0))
            assertEquals(GoalProgress(done = 0, total = LIBRARY - 1), progress(1))

            vm.removed(0)
            vm.saved(camera)
            assertEquals(listOf(Goal(folders = setOf(CAMERA, WHATSAPP)), camera), vm.goalList())
            assertEquals(GoalProgress(done = 0, total = cameraPhotos.size - 1), progress(1))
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
            assertTrue(progress().finished)
            assertEquals(0, cheer())

            val restarted = restartedOnFile()
            assertEquals(0, cheer())
            restarted.started()
            assertNull(cheer())
            assertEquals(library.filter { it.folder == WHATSAPP }.take(TEN), restarted.round.value?.photos)
            restarted.throughTheRound()

            val newPhoto = photo(LIBRARY).copy(folder = CAMERA)
            listed = library + newPhoto
            assertFalse(progress().finished)
            // The app sees the new photo once it reads the library again, as on its next start.
            val again = opened()
            again.started()
            assertEquals(listOf(newPhoto), again.round.value?.photos)
            assertNull(cheer())
            again.throughTheRound()
            assertTrue(progress().finished)
            assertEquals(0, cheer())
        }

    // PR 11, fix (page rev 9, Uwe: „Nein, nur der Haken“) after a process death: a goal's round left with its last
    // photo for later is not through; once that photo leaves the gallery the goal gets its tick, never the card.
    @Test
    fun aGoalThroughOutsideItsRoundGetsNoCardAfterARestart() =
        runTest(dispatcher) {
            val vm = opened()
            vm.saved(camera)
            vm.started()
            cameraPhotos.forEachIndexed { i, photo ->
                vm.decided(photo, if (i == cameraPhotos.lastIndex) Decision.LATER else Decision.TREASURE)
            }
            vm.steps.leaveRound()
            settle()
            assertFalse(progress().finished)

            listed = library - cameraPhotos.last()
            restartedOnFile()

            assertTrue(progress().finished)
            assertNull(cheer())
        }

    // PR 11, fix (page rev 9): a goal through and cheered, removed and made anew, is "0 von 0" and through, but
    // not by a round of its own: its tick, no card.
    @Test
    fun aGoalMadeAgainAfterItWasThroughGetsNoCard() =
        runTest(dispatcher) {
            val vm = opened()
            vm.saved(camera)
            vm.started()
            vm.throughTheRound()
            assertEquals(0, cheer())

            vm.removed(0)
            vm.saved(camera)

            assertTrue(progress().finished)
            assertNull(cheer())
        }

    // PR 11, fix (page rev 9, Uwe: „Nein, nur der Haken“): a Trash photo carried into the goal's round and put to
    // Später on "Runde geschafft" leaves the goal open; once it leaves the gallery the goal gets its tick, no card.
    @Test
    fun aCarriedPhotoPutToLaterKeepsTheRoundFromFinishingItsGoal() =
        runTest(dispatcher) {
            val vm = opened()
            vm.saved(camera)
            vm.started()
            val carried = cameraPhotos.first()
            cameraPhotos.forEach { vm.decided(it, if (it == carried) Decision.TRASH else Decision.LATER) }
            vm.steps.leaveRound()
            settle()
            vm.started()
            assertEquals(listOf(carried), checkNotNull(vm.round.value).carried)
            (cameraPhotos - carried).forEach { vm.decided(it, Decision.TREASURE) }
            vm.steps.toggleLater(carried.uri)
            settle()
            vm.steps.leaveRound()
            settle()

            listed = library - carried

            assertTrue(progress().finished)
            assertNull(cheer())
        }

    // PR 11, fix (page rev 9, Uwe: „Nein, nur der Haken“): a running round of the goal whose other photos leave the
    // gallery meanwhile ends without the round finishing the goal: the goal gets its tick, no card.
    @Test
    fun aRoundWhosePhotosLeaveTheGalleryDoesNotCheerItsGoal() =
        runTest(dispatcher) {
            val vm = opened()
            vm.saved(camera)
            vm.started()
            vm.decided(cameraPhotos.first(), Decision.TRASH)

            listed = library - cameraPhotos.drop(1).toSet()
            vm.refresh(granted = true, rationale = false)
            settle()

            assertTrue(progress().finished)
            assertNull(cheer())
        }

    private val whatsapp = Goal(folders = setOf(WHATSAPP))
    private val whatsappPhotos = library.filter { it.folder == WHATSAPP }

    /** Row [index] of "Meine Ziele" tapped as it shows. */
    private fun PhotoAccessViewModel.chose(index: Int) = chose(goalList()[index])

    private fun PhotoAccessViewModel.chose(goal: Goal) {
        goals.choose(goal)
        settle()
    }

    private fun active() = sortingStore.sorting.activeGoal(listed)

    /** Three goals on "Meine Ziele", then storage full: Kamera removed, not saved, so the list still shows three. */
    private fun threeGoalsAndKameraRemovedUnsaved(): PhotoAccessViewModel {
        val vm = opened()
        listOf(camera, whatsapp, cameraAndWhatsapp).forEach { vm.saved(it) }
        sortingStore.full = true
        vm.removed(camera)
        assertEquals(listOf(camera, whatsapp, cameraAndWhatsapp), vm.goalList())
        return vm
    }

    private val cameraAndWhatsapp = Goal(folders = setOf(CAMERA, WHATSAPP))

    // PR 11, reviewer finding B: with storage full a goal tapped on the list still shown is the one that goes or is
    // chosen, never the one moved into its place, and the app does not crash.
    @Test
    fun aGoalTappedWhileStorageIsFullIsTheOneRemoved() =
        runTest(dispatcher) {
            val vm = threeGoalsAndKameraRemovedUnsaved()
            vm.removed(whatsapp)
            sortingStore.full = false
            vm.retrySave()
            settle()

            assertEquals(listOf(cameraAndWhatsapp), opened().goalList())
        }

    // PR 11, reviewer finding B: a second tap on a row already gone (a double tap on "Ziel entfernen") changes
    // nothing: the goal chosen stays the one that gives the round, and the app does not crash.
    @Test
    fun aTapOnAGoalAlreadyRemovedChangesNothing() =
        runTest(dispatcher) {
            val vm = opened()
            listOf(camera, whatsapp, cameraAndWhatsapp).forEach { vm.saved(it) }
            vm.chose(cameraAndWhatsapp)
            repeat(2) { vm.removed(camera) }
            vm.chose(camera)

            assertEquals(listOf(whatsapp, cameraAndWhatsapp), opened().goalList())
            assertEquals(1, active())
        }

    @Test
    fun aGoalChosenWhileStorageIsFullIsTheOneThatGivesTheRound() =
        runTest(dispatcher) {
            val vm = threeGoalsAndKameraRemovedUnsaved()
            vm.chose(cameraAndWhatsapp)
            sortingStore.full = false
            vm.retrySave()
            settle()

            assertEquals(listOf(whatsapp, cameraAndWhatsapp), vm.goalList())
            assertEquals(1, active())
        }

    // PR 11, item 2a (page rev 8, Uwe: „Ich tippe das Ziel an“) after a process death: goals line up in the order
    // they were made, the first one made is active; the goal tapped gives the next round, after a restart too.
    @Test
    fun goalsLineUpAndTheOneTappedGivesTheNextRoundAfterARestart() =
        runTest(dispatcher) {
            val vm = opened()
            vm.saved(camera)
            vm.saved(whatsapp)
            assertEquals(listOf(camera, whatsapp), vm.goalList())
            assertEquals(0, active())

            vm.chose(1)
            val restarted = restartedOnFile()

            assertEquals(listOf(camera, whatsapp), restarted.goalList())
            assertEquals(1, restarted.chosen.value)
            restarted.started()
            assertEquals(whatsappPhotos, restarted.round.value?.photos)
        }

    // PR 11, item 2a (UX FINAL, page rev 8): a goal saved again adds no second row; the one there becomes active
    // while open, and one through stays through with its count.
    @Test
    fun savingAGoalAgainAddsNoRow() =
        runTest(dispatcher) {
            val vm = opened()
            vm.saved(camera)
            vm.saved(whatsapp)
            vm.chose(1)

            vm.saved(camera)
            assertEquals(listOf(camera, whatsapp), vm.goalList())
            assertEquals(0, active())

            vm.started()
            vm.throughTheRound()
            val through = progress(0)
            vm.saved(camera)

            assertEquals(listOf(camera, whatsapp), vm.goalList())
            assertEquals(through, progress(0))
            assertTrue(through.finished)
        }

    // PR 11, item 2a: once the goal tapped is through, the topmost open goal is active and gives the next round;
    // the goal through is cheered until then.
    @Test
    fun aGoalThroughHandsOverToTheTopmostOpenOne() =
        runTest(dispatcher) {
            val vm = opened()
            vm.saved(whatsapp)
            vm.saved(camera)
            vm.chose(1)
            vm.started()
            vm.throughTheRound()

            assertTrue(progress(1).finished)
            assertEquals(1, cheer())
            assertEquals(0, active())
            vm.started()
            assertNull(cheer())
            assertEquals(whatsappPhotos, vm.round.value?.photos)
        }

    // PR 11, item 2a (UX FINAL, page rev 8): a paused round goes on first and counts for its own goal even when
    // another goal was tapped in the pause; the goal tapped stays the one after it.
    @Test
    fun aPausedRoundGoesOnFirstAndCountsForItsOwnGoal() =
        runTest(dispatcher) {
            val vm = opened()
            vm.saved(camera)
            vm.saved(whatsapp)
            vm.pausedWith(Decision.TRASH)
            vm.chose(1)

            vm.started()
            assertEquals(cameraPhotos, vm.round.value?.photos)
            vm.decided(cameraPhotos[1], Decision.TREASURE)

            assertEquals(GoalProgress(done = 2, total = cameraPhotos.size), progress(0))
            assertEquals(GoalProgress(done = 0, total = whatsappPhotos.size), progress(1))
            assertEquals(camera, sortingStore.sorting.roundGoal)
            assertEquals(1, active())
        }

    // PR 11, item 2a: removing a goal above or below the one tapped keeps the tapped one active, after a restart
    // too; the tapped one sits in the middle, so a wrong shift either way shows.
    @Test
    fun removingAGoalAboveOrBelowKeepsTheTappedOneActive() =
        runTest(dispatcher) {
            val vm = opened()
            vm.saved(whatsapp)
            vm.saved(Goal())
            vm.saved(camera)
            vm.chose(2)

            vm.removed(0)
            assertEquals(1, active())
            vm.saved(whatsapp)
            vm.removed(2)

            assertEquals(1, active())
            val restarted = restartedOnFile()
            restarted.started()
            assertEquals(cameraPhotos, restarted.round.value?.photos)
        }

    // PR 11, item 2a (page rev 8, the Reviewer's case): removing another goal, above or below, leaves the paused
    // round of the goal it belongs to paused, after a restart too; removing its own goal ends it.
    @Test
    fun removingAnotherGoalKeepsThePausedRoundPaused() =
        runTest(dispatcher) {
            val vm = opened()
            vm.saved(whatsapp)
            vm.saved(camera)
            vm.chose(1)
            vm.pausedWith(Decision.TRASH)
            vm.saved(Goal())
            vm.chose(2)
            val paused = checkNotNull(vm.paused.value)

            vm.removed(2)
            vm.removed(0)

            assertEquals(paused, vm.paused.value)
            assertEquals(listOf(camera), vm.goalList())
            val restarted = restartedOnFile()
            assertEquals(paused, restarted.paused.value)
            restarted.removed(0)
            assertNull(restarted.paused.value)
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
