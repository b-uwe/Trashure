package io.github.buwe.trashure.photos

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Promises of the next round (PR-7 page, rev 4): no photo already decided as Trash or Treasure comes again,
 * a Später photo comes back in every new round, and "Runde geschafft" shows every Trash photo not yet in
 * the bin, also those of earlier rounds, and the button counts them all. A Trash photo edited since was not
 * the one judged (promise 6), so it is open again, a Treasure photo too (promise 13, rev 7).
 *
 * Robolectric only provides android.net.Uri here.
 */
@RunWith(AndroidJUnit4::class)
class NextRoundTest {
    private val all = photos(MANY)

    private fun decided(vararg decisions: Pair<Int, Decision>) =
        decisions.associate { (id, decision) ->
            photo(id).uri to Decided(decision, photo(id).dateModified, photo(id).size)
        }

    // Promise 13: Trash and Treasure never come again; the ten newest open photos fill the round.
    @Test
    fun aNewRoundSkipsPhotosDecidedTrashOrTreasure() {
        val round = nextRound(all, decided(0 to Decision.TRASH, 1 to Decision.TREASURE))

        assertEquals(all.drop(2), round.photos)
        assertEquals(photo(2), round.current)
    }

    // Promise 25: nothing open, but Trash not yet in the bin: a round of only that Trash, already on
    // "Runde geschafft", so the user still gets to the bin.
    @Test
    fun withNothingOpenTheRoundHoldsOnlyTheTrashLeft() {
        val sorted = photos(FEW)
        val round = nextRound(sorted, decided(0 to Decision.TRASH, 1 to Decision.TREASURE, 2 to Decision.TRASH))

        assertEquals(emptyList<Photo>(), round.photos)
        assertEquals(listOf(photo(0), photo(2)), round.carried)
        assertNull(round.current)
        assertEquals(listOf(photo(0), photo(2)), round.trashable(sorted))
    }

    // Promise 24: everything sorted and no Trash left: nothing for a round at all.
    @Test
    fun withNothingOpenAndNoTrashLeftTheRoundIsEmpty() {
        val round = nextRound(photos(2), decided(0 to Decision.TREASURE, 1 to Decision.TREASURE))

        assertEquals(emptyList<Photo>(), round.photos)
        assertEquals(emptyList<Photo>(), round.carried)
    }

    // Promise 14: Später comes back, in its place among the newest.
    @Test
    fun aLaterPhotoComesBackInTheNextRound() {
        val round = nextRound(all, decided(0 to Decision.LATER, 1 to Decision.TREASURE))

        assertEquals(listOf(photo(0)) + all.drop(2).take(ROUND - 1), round.photos)
    }

    // Promises 6 and 13 (rev 7): a photo edited since it was decided counts as new, Trash and Treasure alike.
    @Test
    fun anEditedDecidedPhotoIsOpenAgain() {
        val edited =
            all.map {
                when (it) {
                    photo(0) -> it.copy(dateModified = it.dateModified + 1)
                    photo(1) -> it.copy(size = it.size + 1)
                    else -> it
                }
            }

        val round = nextRound(edited, decided(0 to Decision.TRASH, 1 to Decision.TREASURE))

        assertEquals(edited.take(ROUND), round.photos)
        assertEquals(emptyList<Photo>(), round.carried)
    }

    // Promise 23: Trash of earlier rounds waits on "Runde geschafft" as a tile and in the button's count,
    // a tile tap takes it back like any other, and it is never decided again.
    @Test
    fun trashFromEarlierRoundsIsOnTheBoardAndInTheCount() {
        val few = photos(FEW + 1)
        val round =
            nextRound(few, decided(0 to Decision.TRASH))
                .decide(photo(1).uri, Decision.TRASH)
                .decide(photo(2).uri, Decision.TREASURE)
                .decide(photo(3).uri, Decision.LATER)

        assertEquals(listOf(photo(1), photo(2), photo(3)), round.photos)
        assertEquals(listOf(photo(0)), round.carried)
        assertEquals(setOf(photo(0), photo(1)), round.trashable(few).toSet())
        assertEquals(setOf(photo(0), photo(1)), round.tilesIn(few).toSet())
        assertEquals(photo(0).size + photo(1).size, round.trashSizeIn(few))
        assertEquals(2, round.countIn(Decision.TRASH, few))
        assertEquals(listOf(photo(1)), round.toggleLater(photo(0).uri).trashable(few))
    }

    private companion object {
        const val FEW = 3
        const val MANY = 12
        const val ROUND = 10
    }
}
