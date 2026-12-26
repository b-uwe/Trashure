package io.github.buwe.trashure.photos

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Promise: a tap only ever decides the photo on screen. Without a round, after its end, or for a photo no
 * longer shown, nothing is recorded, so no photo is ever decided unseen.
 *
 * Robolectric only provides android.net.Uri here.
 */
@RunWith(AndroidJUnit4::class)
class SortingTest {
    private val kept = mapOf(photo(7).uri to Decided(Decision.TREASURE, photo(7).dateModified, photo(7).size))

    @Test
    fun aTapThatDoesNotMeetThePhotoShownChangesNothing() {
        val unchanged =
            listOf(
                Sorting(round = null, decided = kept),
                Sorting(Round(listOf(photo(0)), mapOf(photo(0).uri to Decision.TRASH)), kept),
                Sorting(Round(photos(2)), kept),
            )
        for (sorting in unchanged) {
            assertEquals(sorting, sorting.decide(photo(1).uri, Decision.TRASH))
        }
    }
}
