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
 * today. A goal is through once nothing is open and at least one photo counts; a new photo opens it again.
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
    private fun madeFor(shown: List<Photo>) = Sorting(Round(shown, goal = camera), decided = emptyMap(), goal = camera)

    private fun Sorting.decided(vararg decisions: Decision): Sorting =
        decisions.fold(this) { sorting, decision -> sorting.decide(checkNotNull(sorting.round?.current).uri, decision) }

    @Test
    fun withoutAGoalThereIsNoProgress() {
        assertNull(Sorting.EMPTY.goalProgress(library))
    }

    // "0 von 42" right after saving: what was decided before the goal was made does not count, only what is
    // still open.
    @Test
    fun aGoalJustMadeCountsNothingOfWhatWasDecidedBefore() {
        val before = cameraPhotos.take(2).associate { it.uri to Decided(Decision.TREASURE, it.dateModified, it.size) }
        val sorting = madeFor(cameraPhotos.drop(2)).copy(decided = before)

        assertEquals(GoalProgress(done = 0, total = cameraPhotos.size - 2), sorting.goalProgress(library))
    }

    // Trash and Treasure count alike at the tap; Später leaves the photo open; a photo outside the goal never
    // counts.
    @Test
    fun trashAndTreasureOfTheGoalCountAtTheTapButLaterDoesNot() {
        val shown = cameraPhotos.take(3) + library[1]
        val sorting =
            madeFor(shown).decided(Decision.TRASH, Decision.LATER, Decision.TREASURE, Decision.TRASH)

        assertEquals(GoalProgress(done = 2, total = cameraPhotos.size), sorting.goalProgress(library))
    }

    // "Rückgängig" takes the decision out exactly once: a second undo with nothing left to take back changes
    // nothing.
    @Test
    fun undoTakesADecisionOutExactlyOnce() {
        val sorting = madeFor(cameraPhotos).decided(Decision.TRASH).undo()

        assertEquals(GoalProgress(done = 0, total = cameraPhotos.size), sorting.goalProgress(library))
        assertEquals(sorting.goalProgress(library), sorting.undo().goalProgress(library))
    }

    // On "Runde geschafft" a Trash tile turned into Später no longer counts; a second tap counts it again.
    @Test
    fun aTileTurnedIntoLaterNoLongerCounts() {
        val round = madeFor(cameraPhotos.take(2)).decided(Decision.TRASH, Decision.TRASH)
        val later = round.toggleLater(cameraPhotos[0].uri)

        assertEquals(1, later.goalProgress(library)?.done)
        assertEquals(2, later.toggleLater(cameraPhotos[0].uri).goalProgress(library)?.done)
    }

    // A binned Trash photo leaves MediaStore, yet stays counted: binning never makes progress go backwards.
    @Test
    fun aBinnedTrashPhotoStaysCounted() {
        val sorting = madeFor(cameraPhotos).decided(Decision.TRASH)
        val binned = library - cameraPhotos[0]

        assertEquals(GoalProgress(done = 1, total = cameraPhotos.size), sorting.goalProgress(binned))
    }

    // A photo edited after its decision comes back as new (DECISIONS 27.12.): open again, so not counted twice.
    @Test
    fun anEditedPhotoIsOpenAgainAndCountsOnce() {
        val sorting = madeFor(cameraPhotos).decided(Decision.TREASURE)
        val edited = library.map { if (it == cameraPhotos[0]) it.copy(dateModified = it.dateModified + 1) else it }

        assertEquals(GoalProgress(done = 0, total = cameraPhotos.size), sorting.goalProgress(edited))
    }

    // Through once nothing is open and one photo counts; a goal with nothing ever decided is not; a new photo of
    // the goal opens it again ("42 von 45").
    @Test
    fun aGoalIsThroughWhenNothingIsOpenUntilANewPhotoComes() {
        val few = cameraPhotos.take(2)
        val through = madeFor(few).decided(Decision.TRASH, Decision.TREASURE)

        assertTrue(checkNotNull(through.goalProgress(few)).finished)
        assertFalse(checkNotNull(madeFor(emptyList()).goalProgress(emptyList())).finished)
        val withNew = through.goalProgress(few + cameraPhotos[2])
        assertEquals(GoalProgress(done = 2, total = 3), withNew)
        assertFalse(checkNotNull(withNew).finished)
    }

    private companion object {
        const val LIBRARY = 12
        const val CAMERA = "Camera"
        const val WHATSAPP = "WhatsApp"
    }
}
