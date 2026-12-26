package io.github.buwe.trashure.ui.photos

import android.graphics.Bitmap
import android.net.Uri
import android.text.format.Formatter
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.buwe.trashure.R
import io.github.buwe.trashure.photos.AskedStore
import io.github.buwe.trashure.photos.Decision
import io.github.buwe.trashure.photos.MemorySortingStore
import io.github.buwe.trashure.photos.PhotoAccessViewModel
import io.github.buwe.trashure.photos.ThumbnailLoader
import io.github.buwe.trashure.photos.photo
import io.github.buwe.trashure.photos.photos
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Promises ("Board 3 nach Slice 2", rev 20): after the last photo the round shows its numbers and every Trash
 * photo as a tile. A tapped tile stays, is marked Später and counts as Später at once, also in the MB in the
 * bin; a second tap makes it Trash again. Without a Trash photo there are no tiles and no hint. TalkBack reads
 * each number with its meaning and each tile with its state.
 */
@RunWith(AndroidJUnit4::class)
class RoundDoneTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    /** Opens a round of as many photos as [decisions], sorts them in order and waits on "Runde geschafft". */
    private fun finish(vararg decisions: Decision) {
        val library = photos(decisions.size)
        val viewModel =
            PhotoAccessViewModel({ library }, NeverAsked(), Dispatchers.Unconfined, MemorySortingStore())
        viewModel.refresh(granted = true, rationale = false)
        rule.setContent { PhotoAccessRoute(viewModel, appDataReset = {}, thumbnailLoader = BlankLoader) }
        rule.waitForIdle()
        rule.onNodeWithText(count(R.plurals.first_start_button, decisions.size)).performClick()
        rule.waitForIdle()
        for (decision in decisions) {
            rule.onNodeWithText(text(buttonOf(decision))).performClick()
            rule.waitForIdle()
        }
    }

    private fun buttonOf(decision: Decision) =
        when (decision) {
            Decision.TRASH -> R.string.round_trash
            Decision.TREASURE -> R.string.round_treasure
            Decision.LATER -> R.string.round_later
        }

    private fun text(id: Int) = rule.activity.getString(id)

    private fun count(
        id: Int,
        n: Int,
    ) = rule.activity.resources.getQuantityString(id, n, n)

    /** What TalkBack reads for the MB in the bin: the sizes of the photos [ids]. */
    private fun trashSize(vararg ids: Int) =
        rule.activity.getString(
            R.string.done_trash_size,
            Formatter.formatShortFileSize(rule.activity, ids.sumOf { photo(it).size }),
        )

    private fun assertNumbers(
        trash: Int,
        treasure: Int,
        later: Int,
        vararg trashIds: Int,
    ) {
        rule.onNodeWithContentDescription(count(R.plurals.done_trash, trash)).assertIsDisplayed()
        rule.onNodeWithContentDescription(count(R.plurals.done_treasure, treasure)).assertIsDisplayed()
        rule.onNodeWithContentDescription(count(R.plurals.done_later, later)).assertIsDisplayed()
        rule.onNodeWithContentDescription(trashSize(*trashIds)).assertIsDisplayed()
    }

    private fun tiles() = rule.onAllNodesWithTag(DONE_TILE_TAG)

    // Only the badge on a tile: the "Später" under its number in the head must not count.
    private fun badges() =
        rule.onAllNodes(
            hasText(text(R.string.done_later_badge)) and hasAnyAncestor(hasTestTag(DONE_TILE_TAG)),
            useUnmergedTree = true,
        )

    // The round's own numbers: 2 Trash, 1 Treasure, 1 Später, and the MB of the two Trash photos.
    @Test
    fun theNumbersOfTheRoundAreShown() {
        finish(Decision.TRASH, Decision.TREASURE, Decision.TRASH, Decision.LATER)

        assertNumbers(trash = 2, treasure = 1, later = 1, 0, 2)
    }

    // Every Trash photo and nothing else has a tile, marked as Trash and read out by TalkBack.
    @Test
    fun eachTrashPhotoHasATile() {
        finish(Decision.TRASH, Decision.TREASURE, Decision.TRASH, Decision.LATER)

        rule.onNodeWithText(text(R.string.done_hint)).assertIsDisplayed()
        tiles().assertCountEquals(2)
        for (i in 0 until 2) {
            val tile = tiles()[i]
            tile.assertIsDisplayed().assertIsOn()
            val description = tile.fetchSemanticsNode().config.getOrNull(SemanticsProperties.ContentDescription)
            assertTrue(description.orEmpty().any(String::isNotBlank))
        }
        badges().assertCountEquals(0)
        // The tiles and "Zurück zum Start"; no bin button before slice 3.
        rule.onAllNodes(hasClickAction()).assertCountEquals(3)
        rule.onNode(hasClickAction() and hasText(text(R.string.round_done_button))).assertIsDisplayed()
    }

    // A tap keeps the photo: the tile stays, says Später, and the numbers and MB follow at once.
    // A second tap makes it Trash again.
    @Test
    fun aTappedTileBecomesLaterAndASecondTapMakesItTrashAgain() {
        finish(Decision.TRASH, Decision.TREASURE, Decision.TRASH, Decision.LATER)

        tiles()[0].performClick()
        rule.waitForIdle()

        tiles().assertCountEquals(2)
        tiles()[0].assertIsOff()
        tiles()[1].assertIsOn()
        badges().assertCountEquals(1)
        assertNumbers(trash = 1, treasure = 1, later = 2, 2)

        tiles()[0].performClick()
        rule.waitForIdle()

        tiles()[0].assertIsOn()
        badges().assertCountEquals(0)
        assertNumbers(trash = 2, treasure = 1, later = 1, 0, 2)
    }

    // Nothing to throw away: no hint, no tiles, only the way back to the start.
    @Test
    fun withoutTrashThereAreNoTilesAndNoHint() {
        finish(Decision.TREASURE, Decision.LATER, Decision.TREASURE)

        tiles().assertCountEquals(0)
        rule.onAllNodesWithText(text(R.string.done_hint)).assertCountEquals(0)
        assertNumbers(trash = 0, treasure = 2, later = 1)
        rule.onAllNodes(hasClickAction()).assertCountEquals(1)
    }
}

private object BlankLoader : ThumbnailLoader {
    override suspend fun load(
        uri: Uri,
        sizePx: Int,
    ): Bitmap? = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
}

private class NeverAsked : AskedStore {
    override var asked = false
    override var sawRationale = false
}
