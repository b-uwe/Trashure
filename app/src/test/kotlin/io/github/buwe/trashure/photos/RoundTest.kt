package io.github.buwe.trashure.photos

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Promises: the first round holds the newest photos, at most ten, newest first; each decision belongs
 * to the photo shown and moves on to the next; "x of n" never leaves 1..n; photos no longer visible
 * leave the round together with their decisions, the others keep theirs, repeatedly without change.
 *
 * Robolectric only provides android.net.Uri here.
 */
@RunWith(AndroidJUnit4::class)
class RoundTest {
    @Test
    fun fewPhotosAllGoIntoTheRoundInOrder() {
        val photos = photos(FEW)

        assertEquals(photos, firstRound(photos).photos)
    }

    @Test
    fun manyPhotosOnlyTheTenNewestGoIntoTheRound() {
        val photos = photos(MANY)

        assertEquals(photos.take(ROUND), firstRound(photos).photos)
    }

    @Test
    fun aNewRoundShowsTheFirstPhotoAsOneOfN() {
        val round = firstRound(photos(FEW))

        assertEquals(photo(0), round.current)
        assertEquals(1, round.position)
    }

    // Each decision lands on the photo that was shown, then the next photo follows.
    @Test
    fun aDecisionBelongsToTheShownPhotoAndMovesOn() {
        val round =
            firstRound(photos(FEW))
                .decide(photo(0).uri, Decision.TRASH)
                .decide(photo(1).uri, Decision.TREASURE)

        assertEquals(mapOf(photo(0).uri to Decision.TRASH, photo(1).uri to Decision.TREASURE), round.decisions)
        assertEquals(photo(2), round.current)
        assertEquals(FEW, round.position)
    }

    // A second tap still meant for the photo before (double tap) or for one not shown yet changes nothing:
    // an unseen photo is never decided.
    @Test
    fun aDecisionForAPhotoNotShownChangesNothing() {
        val round = firstRound(photos(FEW)).decide(photo(0).uri, Decision.TRASH)

        assertEquals(round, round.decide(photo(0).uri, Decision.TREASURE))
        assertEquals(round, round.decide(photo(2).uri, Decision.TRASH))
    }

    // "Later" is a decision as well: the photo is done for this round.
    @Test
    fun laterMovesOnAndIsRemembered() {
        val round = firstRound(photos(FEW)).decide(photo(0).uri, Decision.LATER)

        assertEquals(Decision.LATER, round.decisions[photo(0).uri])
        assertEquals(photo(1), round.current)
    }

    // After the last photo there is nothing left to decide; "x of n" stays at n, a stray tap changes nothing.
    @Test
    fun aFinishedRoundStaysAtNOfNAndIgnoresFurtherDecisions() {
        val done =
            (0 until FEW).fold(firstRound(photos(FEW))) { round, i -> round.decide(photo(i).uri, Decision.TREASURE) }

        assertNull(done.current)
        assertEquals(FEW, done.position)
        assertEquals(done, done.decide(photo(FEW - 1).uri, Decision.TRASH))
    }

    // Deleted elsewhere (C) or no longer selected (B): the photo and its decision leave, the rest stays.
    @Test
    fun aVanishedPhotoLeavesWithItsDecision() {
        val round =
            firstRound(photos(FEW))
                .decide(photo(0).uri, Decision.TRASH)
                .decide(photo(1).uri, Decision.TREASURE)

        val reconciled = round.reconciledWith(listOf(photo(1), photo(2)))

        assertEquals(listOf(photo(1), photo(2)), reconciled.photos)
        assertEquals(mapOf(photo(1).uri to Decision.TREASURE), reconciled.decisions)
        assertEquals(photo(2), reconciled.current)
        assertEquals(2, reconciled.position)
    }

    // The round keeps the photo as it was sorted; later checks compare against exactly that (promise H).
    @Test
    fun reconcilingKeepsThePhotoAsSorted() {
        val round = firstRound(photos(FEW))
        val changed = photos(FEW).map { it.copy(dateModified = it.dateModified + 1, size = it.size + 1) }

        assertEquals(round.photos, round.reconciledWith(changed).photos)
    }

    // Photos that became visible meanwhile do not slip into a running round.
    @Test
    fun reconcilingAddsNoNewPhotos() {
        val round = firstRound(photos(FEW))

        assertEquals(round, round.reconciledWith(photos(MANY)))
    }

    // Every return to the app reconciles; doing it twice must not change anything.
    @Test
    fun reconcilingTwiceChangesNothingMore() {
        val once =
            firstRound(photos(FEW))
                .decide(photo(0).uri, Decision.TRASH)
                .reconciledWith(listOf(photo(0), photo(2)))

        assertEquals(once, once.reconciledWith(listOf(photo(0), photo(2))))
    }

    // On "Runde geschafft" a photo taken back as Später was deleted meanwhile: its tile goes, the other
    // tiles keep their state, and the round stays finished.
    @Test
    fun aDeletedTakenBackPhotoLosesItsTileAndTheRestStays() {
        val done =
            firstRound(photos(FEW))
                .decide(photo(0).uri, Decision.TRASH)
                .decide(photo(1).uri, Decision.TRASH)
                .decide(photo(2).uri, Decision.TREASURE)
                .toggleLater(photo(0).uri)
                .toggleLater(photo(1).uri)

        val reconciled = requireNotNull(done.continuedWith(listOf(photo(1), photo(2))))

        assertEquals(listOf(photo(1)), reconciled.tiles)
        assertEquals(setOf(photo(1).uri), reconciled.takenBack)
        assertNull(reconciled.current)
        assertEquals(reconciled, reconciled.toggleLater(photo(0).uri))
    }

    // All photos gone: no crash and nothing left to decide.
    @Test
    fun aRoundWithoutVisiblePhotosHasNothingToDecide() {
        val empty =
            firstRound(photos(FEW))
                .decide(photo(0).uri, Decision.TRASH)
                .reconciledWith(emptyList())

        assertNull(empty.current)
        assertEquals(0, empty.position)
        assertEquals(emptyMap<Any, Decision>(), empty.decisions)
    }

    private companion object {
        const val FEW = 3
        const val MANY = 12
        const val ROUND = 10
    }
}
