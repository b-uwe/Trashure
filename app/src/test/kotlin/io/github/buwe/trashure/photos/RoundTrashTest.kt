package io.github.buwe.trashure.photos

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Promises of the bin on "Runde geschafft" (PR-6 page, rev 13): only photos the user marked as Trash go
 * to the bin, never Treasure or Später, not even a tile tapped to Später. A photo edited, deleted or no
 * longer shared since sorting stays out of the bin and loses its tile; one no longer shared stays Trash
 * and is back once shared again. The button counts exactly the photos that would go.
 *
 * Robolectric only provides android.net.Uri here.
 */
@RunWith(AndroidJUnit4::class)
class RoundTrashTest {
    private val all = photos(FEW)

    /** Photo 0 and 1 Trash, photo 2 Treasure: the round is through. */
    private val done =
        nextRound(all, emptyMap())
            .decide(photo(0).uri, Decision.TRASH)
            .decide(photo(1).uri, Decision.TRASH)
            .decide(photo(2).uri, Decision.TREASURE)

    // Promises 2 and 3: Trash goes, Treasure never.
    @Test
    fun onlyTrashPhotosGoToTheBin() {
        assertEquals(listOf(photo(0), photo(1)), done.trashable(all))
        assertEquals(listOf(photo(0), photo(1)), done.tilesIn(all))
    }

    // Promise 4: a photo decided as Später never goes.
    @Test
    fun aLaterPhotoNeverGoesToTheBin() {
        val round =
            nextRound(all, emptyMap())
                .decide(photo(0).uri, Decision.LATER)
                .decide(photo(1).uri, Decision.TRASH)
                .decide(photo(2).uri, Decision.LATER)

        assertEquals(listOf(photo(1)), round.trashable(all))
    }

    // Promises 4 and 5: a tapped tile stays, but leaves the bin at once; a second tap puts it back.
    @Test
    fun aTappedTileLeavesTheBinAndASecondTapPutsItBack() {
        val tapped = done.toggleLater(photo(0).uri)

        assertEquals(listOf(photo(1)), tapped.trashable(all))
        assertEquals(listOf(photo(0), photo(1)), tapped.tilesIn(all))
        assertEquals(listOf(photo(0), photo(1)), tapped.toggleLater(photo(0).uri).trashable(all))
    }

    // Promise 6: changed since sorting, by date or by size: not in the bin, no tile.
    @Test
    fun anEditedPhotoStaysOutOfTheBinAndLosesItsTile() {
        val redated = all.map { if (it == photo(0)) it.copy(dateModified = it.dateModified + 1) else it }
        val resized = all.map { if (it == photo(1)) it.copy(size = it.size + 1) else it }

        assertEquals(listOf(photo(1)), done.trashable(redated))
        assertEquals(listOf(photo(1)), done.tilesIn(redated))
        assertEquals(listOf(photo(0)), done.trashable(resized))
        assertEquals(listOf(photo(0)), done.tilesIn(resized))
    }

    // Promise 7: deleted elsewhere, also after a tile tap: tile and count go, the rest stays as it was.
    @Test
    fun aDeletedPhotoLosesItsTileAndItsCount() {
        val tapped = done.toggleLater(photo(0).uri).toggleLater(photo(1).uri)
        val left = listOf(photo(1), photo(2))

        assertEquals(listOf(photo(1)), done.trashable(left))
        assertEquals(listOf(photo(1)), done.tilesIn(left))
        assertEquals(emptyList<Photo>(), tapped.trashable(left))
        assertEquals(listOf(photo(1)), tapped.tilesIn(left))
    }

    // Promise 8: no longer shared: out of the bin and without tile, but still Trash and back once shared.
    @Test
    fun aPhotoNoLongerSharedComesBackOnceSharedAgain() {
        val shared = listOf(photo(1), photo(2))
        val reopened = requireNotNull(done.continuedWith(shared))

        assertEquals(listOf(photo(1)), reopened.trashable(shared))
        assertEquals(listOf(photo(1)), reopened.tilesIn(shared))
        assertEquals(listOf(photo(0), photo(1)), reopened.trashable(all))
        assertEquals(listOf(photo(0), photo(1)), reopened.tilesIn(all))
    }

    // Promise 7 (rev 19): the card's size adds up what the button would send to the bin.
    @Test
    fun theTrashSizeAddsUpExactlyThePhotosThatWouldGo() {
        val left = listOf(photo(1), photo(2))

        assertEquals(photo(1).size, done.trashSizeIn(left))
        assertEquals(0L, done.toggleLater(photo(1).uri).trashSizeIn(left))
    }

    private companion object {
        const val FEW = 3
    }
}
