package io.github.buwe.trashure.photos

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Promises of PR 11, item 1 (page rev 5, UX FINAL of 29.12.): a goal shows "12 von 42". 12 counts the goal's
 * photos decided as Trash or Treasure since it was made, at the tap; Später does not count, "Rückgängig" takes a
 * decision out again, and a binned Trash photo stays counted. 42 is those plus the goal's photos still open
 * today. A goal is through once nothing is open; a new photo opens it again. Item 2a (page rev 8): a decision
 * counts only for the goal of its round; the goal tapped is active while open, then the topmost open one.
 *
 * Robolectric only provides android.net.Uri here.
 */
@RunWith(AndroidJUnit4::class)
class GoalProgressTest {
    // Even ids in Camera, odd ids in WhatsApp.
    private val library = List(LIBRARY) { photo(it).copy(folder = if (it % 2 == 0) CAMERA else WHATSAPP) }
    private val camera = Goal(folders = setOf(CAMERA))
    private val cameraPhotos = library.filter { it.folder == CAMERA }

    /** A goal just made for Camera, its round over [shown], nothing decided since. */
    private fun madeFor(shown: List<Photo>) =
        Sorting(
            Round(shown, goal = camera),
            decided = emptyMap(),
            goals = listOf(SavedGoal(camera)),
            roundGoal = camera,
        )

    /** The progress of the one goal there is. */
    private fun Sorting.progressOf(photos: List<Photo>): GoalProgress = goalProgress(photos).single()

    private fun Sorting.progressOf(
        photos: List<Photo>,
        index: Int,
    ): GoalProgress = goalProgress(photos)[index]

    private fun Sorting.decided(vararg decisions: Decision): Sorting =
        decisions.fold(this) { sorting, decision -> sorting.decide(checkNotNull(sorting.round?.current).uri, decision) }

    @Test
    fun withoutAGoalThereIsNoProgress() {
        assertEquals(emptyList<GoalProgress>(), Sorting.EMPTY.goalProgress(library))
    }

    // "0 von 42" right after saving: what was decided before the goal was made does not count, only what is
    // still open.
    @Test
    fun aGoalJustMadeCountsNothingOfWhatWasDecidedBefore() {
        val before = cameraPhotos.take(2).associate { it.uri to Decided(Decision.TREASURE, it.dateModified, it.size) }
        val sorting = madeFor(cameraPhotos.drop(2)).copy(decided = before)

        assertEquals(GoalProgress(done = 0, total = cameraPhotos.size - 2), sorting.progressOf(library))
    }

    // Trash and Treasure count alike at the tap; Später leaves the photo open; a photo outside the goal never
    // counts.
    @Test
    fun trashAndTreasureOfTheGoalCountAtTheTapButLaterDoesNot() {
        val shown = cameraPhotos.take(3) + library[1]
        val sorting =
            madeFor(shown).decided(Decision.TRASH, Decision.LATER, Decision.TREASURE, Decision.TRASH)

        assertEquals(GoalProgress(done = 2, total = cameraPhotos.size), sorting.progressOf(library))
    }

    // "Rückgängig" takes the decision out exactly once: a second undo with nothing left to take back changes
    // nothing.
    @Test
    fun undoTakesADecisionOutExactlyOnce() {
        val sorting = madeFor(cameraPhotos).decided(Decision.TRASH).undo()

        assertEquals(GoalProgress(done = 0, total = cameraPhotos.size), sorting.progressOf(library))
        assertEquals(sorting.progressOf(library), sorting.undo().progressOf(library))
    }

    // On "Runde geschafft" a Trash tile turned into Später no longer counts; a second tap counts it again.
    @Test
    fun aTileTurnedIntoLaterNoLongerCounts() {
        val round = madeFor(cameraPhotos.take(2)).decided(Decision.TRASH, Decision.TRASH)
        val later = round.toggleLater(cameraPhotos[0].uri)

        assertEquals(1, later.progressOf(library).done)
        assertEquals(2, later.toggleLater(cameraPhotos[0].uri).progressOf(library).done)
    }

    // PR 11, slice D (reviewer finding Goal.kt:32): a photo of the goal put back to Später on "Runde geschafft" and
    // then deleted in the gallery was never sorted: it does not count as done.
    @Test
    fun aPhotoPutToLaterAndThenDeletedDoesNotCountAsDone() {
        val shown = cameraPhotos.take(2)
        val putToLater = madeFor(shown).decided(Decision.TRASH, Decision.TREASURE).toggleLater(shown[0].uri)
        val gone = library - shown[0]

        assertEquals(GoalProgress(done = 1, total = cameraPhotos.size - 1), putToLater.progressOf(gone))
    }

    // A binned Trash photo leaves MediaStore, yet stays counted: binning never makes progress go backwards.
    @Test
    fun aBinnedTrashPhotoStaysCounted() {
        val sorting = madeFor(cameraPhotos).decided(Decision.TRASH)
        val binned = library - cameraPhotos[0]

        assertEquals(GoalProgress(done = 1, total = cameraPhotos.size), sorting.progressOf(binned))
    }

    // A photo edited after its decision comes back as new (DECISIONS 27.12.): open again, so not counted twice.
    @Test
    fun anEditedPhotoIsOpenAgainAndCountsOnce() {
        val sorting = madeFor(cameraPhotos).decided(Decision.TREASURE)
        val edited = library.map { if (it == cameraPhotos[0]) it.copy(dateModified = it.dateModified + 1) else it }

        assertEquals(GoalProgress(done = 0, total = cameraPhotos.size), sorting.progressOf(edited))
    }

    // Through once nothing is open, "0 von 0" too (page rev 8, 2a: another goal may have taken its photos); a new
    // photo of the goal opens it again ("42 von 45").
    @Test
    fun aGoalIsThroughWhenNothingIsOpenUntilANewPhotoComes() {
        val few = cameraPhotos.take(2)
        val through = madeFor(few).decided(Decision.TRASH, Decision.TREASURE)

        assertTrue(through.progressOf(few).finished)
        assertTrue(madeFor(emptyList()).progressOf(emptyList()).finished)
        val withNew = through.progressOf(few + cameraPhotos[2])
        assertEquals(GoalProgress(done = 2, total = 3), withNew)
        assertFalse(withNew.finished)
    }

    // Item 2a (Uwe: „Nur beim aktiven Ziel“): a decision counts only for the goal of its round; for another goal
    // the photo belongs to it is no longer open, so that goal's second number shrinks.
    @Test
    fun aDecisionCountsOnlyForTheGoalOfItsRound() {
        val goals = listOf(SavedGoal(Goal()), SavedGoal(camera))
        val sorting = madeFor(cameraPhotos).copy(goals = goals).decided(Decision.TRASH)

        val expected = listOf(GoalProgress(done = 0, total = LIBRARY - 1), GoalProgress(1, cameraPhotos.size))
        assertEquals(expected, sorting.goalProgress(library))
    }

    // Item 2a, the Reviewer's case: undo takes the photo back from the goal that counted it, though another goal
    // was tapped in between; decided again for that other goal, the first one never counts it.
    @Test
    fun undoTakesThePhotoBackFromTheGoalThatCountedIt() {
        val goals = listOf(SavedGoal(camera), SavedGoal(Goal(folders = setOf(WHATSAPP))))
        val decided = Sorting(Round(library.take(2)), decided = emptyMap(), goals = goals).decided(Decision.TRASH)
        assertEquals(1, decided.progressOf(library, 0).done)

        val again = decided.copy(chosen = 1).undo().decided(Decision.TRASH)

        assertEquals(0, again.progressOf(library, 0).done)
    }

    // PR 11, fix (page rev 9, Uwe: „Nein, nur der Haken“): "Ziel geschafft!" only for a goal its own round
    // finished; one whose last open photo leaves the gallery after the round gets its tick without the card.
    @Test
    fun aGoalThroughOnlyBecauseItsLastPhotoWentIsNotCheered() {
        val shown = cameraPhotos.take(2)
        val finishedByRound = madeFor(shown).decided(Decision.TRASH, Decision.TREASURE)
        val leftOpen = madeFor(shown).decided(Decision.TRASH, Decision.LATER)

        assertEquals(0, finishedByRound.cheer(shown))
        val gone = shown.take(1)
        assertTrue(leftOpen.progressOf(gone).finished)
        assertNull(leftOpen.cheer(gone))
    }

    private fun decidedIn(vararg folders: String) =
        library
            .filter { it.folder in folders }
            .associate { it.uri to Decided(Decision.TREASURE, it.dateModified, it.size) }

    // Item 2a: the goal tapped stays active while it is open; once through, the topmost open goal takes over;
    // with every goal through none is active.
    @Test
    fun theTappedGoalIsActiveUntilThroughThenTheTopmostOpenOne() {
        val whatsapp = Goal(folders = setOf(WHATSAPP))
        val tapped = madeFor(emptyList()).copy(goals = listOf(SavedGoal(whatsapp), SavedGoal(camera)), chosen = 1)

        assertEquals(1, tapped.activeGoal(library))
        assertEquals(0, tapped.copy(decided = decidedIn(CAMERA)).activeGoal(library))
        assertEquals(1, tapped.copy(decided = decidedIn(WHATSAPP)).activeGoal(library))
        assertNull(tapped.copy(decided = decidedIn(CAMERA, WHATSAPP)).activeGoal(library))
    }

    private companion object {
        const val LIBRARY = 12
        const val CAMERA = "Camera"
        const val WHATSAPP = "WhatsApp"
    }
}
