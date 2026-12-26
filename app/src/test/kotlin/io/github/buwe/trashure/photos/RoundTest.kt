package io.github.buwe.trashure.photos

import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Promise: the first round holds the newest photos, at most ten, in the library's order (newest first).
 *
 * Robolectric only provides android.net.Uri here.
 */
@RunWith(AndroidJUnit4::class)
class RoundTest {
    private fun photos(count: Int) = List(count) { Uri.parse("content://media/external/images/media/$it") }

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

    private companion object {
        const val FEW = 3
        const val MANY = 12
        const val ROUND = 10
    }
}
