package io.github.buwe.trashure.ui.photos

import android.app.Activity
import android.graphics.Bitmap
import android.net.Uri
import android.text.format.Formatter
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.core.app.ActivityOptionsCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.buwe.trashure.R
import io.github.buwe.trashure.photos.AskedStore
import io.github.buwe.trashure.photos.Decided
import io.github.buwe.trashure.photos.Decision
import io.github.buwe.trashure.photos.MemorySortingStore
import io.github.buwe.trashure.photos.Photo
import io.github.buwe.trashure.photos.PhotoAccessViewModel
import io.github.buwe.trashure.photos.RecordingPhotoTrash
import io.github.buwe.trashure.photos.Round
import io.github.buwe.trashure.photos.Sorting
import io.github.buwe.trashure.photos.ThumbnailLoader
import io.github.buwe.trashure.photos.noPlaces
import io.github.buwe.trashure.photos.photo
import io.github.buwe.trashure.photos.photos
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Promises ("Board 3 nach Slice 2", rev 20): after the last photo the round shows its numbers and every Trash
 * photo as a tile. A tapped tile stays, is marked Später and counts as Später at once, also in the MB in the
 * bin; a second tap makes it Trash again. Without a Trash photo there are no tiles and no hint. TalkBack reads
 * each number with its meaning and each tile with its state.
 *
 * Promises of the bin (PR-6 page, rev 13): the button names the Trash photos that would go right now, a
 * tapped tile leaves the count at once and a second tap brings it back; without Trash there is no button.
 * The button only asks Android: "Zulassen" leads back to the start, "Ablehnen" keeps "Runde geschafft"
 * and the user can confirm again. Android's own dialog is replaced here by an immediate answer.
 */
@RunWith(AndroidJUnit4::class)
class RoundDoneTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val photoTrash = RecordingPhotoTrash()

    /** Shows the screen; can drop and restore its state, as turning the phone does. */
    private val restoration by lazy { StateRestorationTester(rule) }

    /** What MediaStore lists right now; null until [finish] fills it. */
    private var library: List<Photo>? = null
    private lateinit var viewModel: PhotoAccessViewModel

    /** How the user answers Android's dialog. */
    private var answer = Activity.RESULT_OK

    /** What Android really moves to the bin on "Zulassen"; it leaves [library] before the answer. */
    private var binnedByAndroid: List<Photo> = emptyList()

    /** Stands in for Android's dialog: every launch is answered at once with [answer]. */
    private val dialog =
        object : ActivityResultRegistryOwner {
            override val activityResultRegistry =
                object : ActivityResultRegistry() {
                    override fun <I, O> onLaunch(
                        requestCode: Int,
                        contract: ActivityResultContract<I, O>,
                        input: I,
                        options: ActivityOptionsCompat?,
                    ) {
                        library = library?.minus(binnedByAndroid.toSet())
                        dispatchResult(requestCode, answer, null)
                    }
                }
        }

    /** Opens a round of as many photos as [decisions], sorts them in order and waits on "Runde geschafft". */
    private fun finish(vararg decisions: Decision) {
        show(photos(decisions.size))
        rule.onNodeWithText(count(R.plurals.first_start_button, decisions.size)).performClick()
        rule.waitForIdle()
        for (decision in decisions) {
            rule.onNodeWithText(text(buttonOf(decision))).performClick()
            rule.waitForIdle()
        }
    }

    /** Shows the app on [photos] with what [store] saved, its thumbnails coming from [loader]. */
    private fun show(
        photos: List<Photo>,
        store: MemorySortingStore = MemorySortingStore(),
        loader: ThumbnailLoader = BlankLoader,
    ) {
        library = photos
        viewModel =
            PhotoAccessViewModel(
                { checkNotNull(library) },
                NeverAsked(),
                Dispatchers.Unconfined,
                store,
                photoTrash,
                noPlaces(),
            )
        viewModel.refresh(granted = true, rationale = false)
        restoration.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides dialog) {
                PhotoAccessRoute(viewModel, appDataReset = {}, thumbnailLoader = loader)
            }
        }
        rule.waitForIdle()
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

    /** The tiles start below the title and "Rückgängig"; on a small screen the user scrolls down to them. */
    private fun scrollToTiles() {
        rule.onNode(hasScrollToNodeAction()).performScrollToNode(hasTestTag(DONE_TILE_TAG))
        rule.waitForIdle()
    }

    /** The bin button, showing [n] photos. */
    private fun assertBinButton(n: Int) {
        rule
            .onNode(hasTestTag(DONE_TRASH_TAG) and hasText(count(R.plurals.done_trash_button, n)) and hasClickAction())
            .assertIsDisplayed()
    }

    private fun tapBin() {
        rule.onNodeWithTag(DONE_TRASH_TAG).performClick()
        rule.waitForIdle()
    }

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

    // Every Trash photo and nothing else has a tile, marked as Trash and read out by TalkBack by its place
    // among the tiles, not in the round: the Treasure photo between them does not count.
    @Test
    fun eachTrashPhotoHasATile() {
        finish(Decision.TRASH, Decision.TREASURE, Decision.TRASH, Decision.LATER)

        rule.onNodeWithText(text(R.string.done_hint)).assertIsDisplayed()
        scrollToTiles()
        tiles().assertCountEquals(2)
        for (i in 0 until 2) {
            val tile = tiles()[i]
            tile.assertIsDisplayed().assertIsOn()
            val description = tile.fetchSemanticsNode().config.getOrNull(SemanticsProperties.ContentDescription)
            val place = rule.activity.resources.getQuantityString(R.plurals.round_photo_description, 2, i + 1, 2)
            assertEquals(listOf(place), description)
        }
        badges().assertCountEquals(0)
        assertBinButton(2)
        rule.onNodeWithText(text(R.string.done_trash_note)).assertIsDisplayed()
        // The tiles, the bin button, "Zurück zum Start" and "Rückgängig".
        rule.onAllNodes(hasClickAction()).assertCountEquals(5)
        rule.onNode(hasClickAction() and hasText(text(R.string.round_done_button))).assertIsDisplayed()
    }

    // A tap keeps the photo: the tile stays, says Später, and the numbers and MB follow at once.
    // A second tap makes it Trash again.
    @Test
    fun aTappedTileBecomesLaterAndASecondTapMakesItTrashAgain() {
        finish(Decision.TRASH, Decision.TREASURE, Decision.TRASH, Decision.LATER)

        scrollToTiles()
        tiles()[0].performClick()
        rule.waitForIdle()

        tiles().assertCountEquals(2)
        tiles()[0].assertIsOff()
        tiles()[1].assertIsOn()
        badges().assertCountEquals(1)
        assertNumbers(trash = 1, treasure = 1, later = 2, 2)
        assertBinButton(1)

        tiles()[0].performClick()
        rule.waitForIdle()

        tiles()[0].assertIsOn()
        badges().assertCountEquals(0)
        assertNumbers(trash = 2, treasure = 1, later = 1, 0, 2)
        assertBinButton(2)
    }

    // Nothing to throw away: no hint, no tiles, no bin button, only the way back to the start.
    @Test
    fun withoutTrashThereAreNoTilesAndNoHint() {
        finish(Decision.TREASURE, Decision.LATER, Decision.TREASURE)

        tiles().assertCountEquals(0)
        rule.onAllNodesWithText(text(R.string.done_hint)).assertCountEquals(0)
        assertNumbers(trash = 0, treasure = 2, later = 1)
        rule.onAllNodesWithTag(DONE_TRASH_TAG).assertCountEquals(0)
        rule.onAllNodes(hasClickAction() and !hasTestTag(DONE_UNDO_TAG)).assertCountEquals(1)
    }

    // Promise 7: deleted in another app meanwhile: its tile goes, and button, number and MB follow at once.
    @Test
    fun aPhotoDeletedElsewhereLeavesTileButtonAndCard() {
        finish(Decision.TRASH, Decision.TREASURE, Decision.TRASH)

        library = listOf(photo(1), photo(2))
        viewModel.refresh(granted = true, rationale = false)
        rule.waitForIdle()

        scrollToTiles()
        tiles().assertCountEquals(1)
        assertBinButton(1)
        assertNumbers(trash = 1, treasure = 1, later = 0, 2)
    }

    // Promise 7: Treasure and Later photos deleted elsewhere leave the card's numbers too.
    @Test
    fun treasureAndLaterDeletedElsewhereLeaveTheCard() {
        finish(Decision.TRASH, Decision.TREASURE, Decision.LATER, Decision.TREASURE)

        library = listOf(photo(0), photo(3))
        viewModel.refresh(granted = true, rationale = false)
        rule.waitForIdle()

        assertNumbers(trash = 1, treasure = 1, later = 0, 0)
    }

    // "Zulassen": Android was asked for exactly the Trash photos, then the start offers the Später photo.
    @Test
    fun allowingTheBinLeadsBackToTheStart() {
        finish(Decision.TRASH, Decision.TREASURE, Decision.TRASH, Decision.LATER)

        tapBin()

        assertEquals(listOf(listOf(photo(0).uri, photo(2).uri)), photoTrash.requests)
        tiles().assertCountEquals(0)
        rule.onNodeWithText(count(R.plurals.first_start_button, 1)).assertIsDisplayed()
    }

    // Promise 12: back on the start, the hint names the photos really gone to the bin.
    @Test
    fun allowingShowsTheHintWithThePhotosReallyGone() {
        finish(Decision.TRASH, Decision.TREASURE, Decision.TRASH)
        binnedByAndroid = listOf(photo(0))

        tapBin()

        rule.onNodeWithText(count(R.plurals.start_binned_hint, 1)).assertIsDisplayed()
    }

    // Promises 24 and 25: all sorted, back on the start: the chest instead of a round to sort, the Trash
    // left is named, and its button leads to "Runde geschafft" with exactly those tiles.
    @Test
    fun allSortedTheStartLeadsToTheTrashLeft() {
        finish(Decision.TRASH, Decision.TREASURE, Decision.TRASH)
        rule.onNodeWithText(text(R.string.round_done_button)).performClick()
        rule.waitForIdle()

        rule.onNodeWithText(text(R.string.all_sorted_title)).assertIsDisplayed()
        rule.onNodeWithText(count(R.plurals.all_sorted_trash_text, 2)).assertIsDisplayed()
        // The only way on is the Trash button: no "n Fotos sortieren".
        rule.onAllNodes(hasClickAction()).assertCountEquals(1)
        rule.onNode(hasClickAction() and hasText(count(R.plurals.all_sorted_trash_button, 2))).performClick()
        rule.waitForIdle()

        scrollToTiles()
        tiles().assertCountEquals(2)
        assertBinButton(2)
    }

    // Promise 24: all sorted and no Trash left: the chest, and nothing to tap.
    @Test
    fun allSortedWithoutTrashTheStartHasNoButton() {
        finish(Decision.TREASURE, Decision.TREASURE)
        rule.onNodeWithText(text(R.string.round_done_button)).performClick()
        rule.waitForIdle()

        rule.onNodeWithText(text(R.string.all_sorted_title)).assertIsDisplayed()
        rule.onAllNodes(hasClickAction()).assertCountEquals(0)
    }

    // Promise 12: turning the phone while the hint shows keeps it; it must not vanish unread.
    @Test
    fun theHintSurvivesTurningThePhone() {
        finish(Decision.TRASH, Decision.TREASURE, Decision.TRASH)
        binnedByAndroid = listOf(photo(0), photo(2))
        tapBin()
        rule.onNodeWithText(count(R.plurals.start_binned_hint, 2)).assertIsDisplayed()

        restoration.emulateSavedInstanceStateRestore()

        rule.onNodeWithText(count(R.plurals.start_binned_hint, 2)).assertIsDisplayed()
    }

    // Promise 12: a hint shown to its end is done; turning the phone afterwards does not bring it back.
    @Test
    fun aHintThatRanOutStaysGoneAfterTurningThePhone() {
        finish(Decision.TRASH, Decision.TREASURE, Decision.TRASH)
        binnedByAndroid = listOf(photo(0))
        tapBin()
        rule.onNodeWithText(count(R.plurals.start_binned_hint, 1)).assertIsDisplayed()

        rule.mainClock.advanceTimeBy(HINT_RAN_OUT_MILLIS)
        rule.waitForIdle()
        restoration.emulateSavedInstanceStateRestore()

        rule.onAllNodesWithText(count(R.plurals.start_binned_hint, 1)).assertCountEquals(0)
    }

    // "Ablehnen": "Runde geschafft" stays as it was, and the button asks Android again.
    @Test
    fun refusingTheBinKeepsTheBoardAndAllowsAnotherTry() {
        finish(Decision.TRASH, Decision.TREASURE, Decision.TRASH)
        answer = Activity.RESULT_CANCELED

        tapBin()

        scrollToTiles()
        tiles().assertCountEquals(2)
        assertBinButton(2)
        tapBin()
        assertEquals(2, photoTrash.requests.size)
    }

    // Trash carried over many rounds: the screen loads only the thumbnails it shows, the rest when scrolled
    // to, and the bin still takes every Trash photo.
    @Test
    fun manyTrashPhotosLoadOnlyWhatShowsButTheBinTakesAll() {
        val all = photos(MANY)
        val loader = CountingLoader()

        showManyDone(all, loader)

        assertTrue(loader.loaded.size < MANY)
        assertBinButton(MANY)
        scrollToLastTile()
        assertTrue(all.last().uri in loader.loaded)
        tapBin()
        // Android gets every Trash photo once; the order is not the user's concern.
        assertEquals(1, photoTrash.requests.size)
        assertEquals(all.map { it.uri }.toSet(), photoTrash.requests.single().toSet())
        assertEquals(MANY, photoTrash.requests.single().size)
    }

    // Promise 20: "Rückgängig" on "Runde geschafft" leads back to the last photo of the round, open again,
    // and asks Android nothing.
    @Test
    fun undoOnTheFinishedRoundLeadsBackToTheLastPhoto() {
        finish(Decision.TRASH, Decision.TREASURE, Decision.TRASH)

        rule.onNodeWithTag(DONE_UNDO_TAG).performClick()
        rule.waitForIdle()

        tiles().assertCountEquals(0)
        rule.onNodeWithText(text(R.string.round_trash)).assertIsDisplayed()
        assertEquals(photo(2), checkNotNull(viewModel.round.value).current)
        assertTrue(photoTrash.requests.isEmpty())
    }

    // Turning the phone keeps the place in a long list and a Später tap made down there.
    @Test
    fun turningThePhoneKeepsThePlaceAndTheLaterTap() {
        showManyDone(photos(MANY))
        scrollToLastTile()
        lastTile().performClick()
        rule.waitForIdle()

        restoration.emulateSavedInstanceStateRestore()
        rule.waitForIdle()

        lastTile().assertIsDisplayed()
        badges().assertCountEquals(1)
        assertBinButton(MANY - 1)
    }

    /** "Runde geschafft" with all of [all] as Trash: the first [ROUND_SIZE] sorted in this round, the rest carried. */
    private fun showManyDone(
        all: List<Photo>,
        loader: ThumbnailLoader = BlankLoader,
    ) {
        val store = MemorySortingStore()
        store.sorting =
            Sorting(
                round =
                    Round(
                        all.take(ROUND_SIZE),
                        all.associate { it.uri to Decision.TRASH },
                        carried = all.drop(ROUND_SIZE),
                    ),
                decided = all.associate { it.uri to Decided(Decision.TRASH, it.dateModified, it.size) },
            )
        show(all, store, loader)
    }

    private val lastTileMatcher
        get() =
            hasTestTag(DONE_TILE_TAG) and
                hasContentDescription(
                    rule.activity.resources.getQuantityString(R.plurals.round_photo_description, MANY, MANY, MANY),
                )

    private fun lastTile() = rule.onNode(lastTileMatcher)

    private fun scrollToLastTile() {
        rule.onNode(hasScrollToNodeAction()).performScrollToNode(lastTileMatcher)
        rule.waitForIdle()
    }
}

/** Hands out blank thumbnails and notes which photos were asked for. */
private class CountingLoader : ThumbnailLoader {
    val loaded = mutableSetOf<Uri>()

    override suspend fun load(
        uri: Uri,
        sizePx: Int,
    ): Bitmap? {
        loaded += uri
        return BlankLoader.load(uri, sizePx)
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

/** Far more Trash photos than one screen shows, as after many rounds. */
private const val MANY = 300

/** Photos of the round itself; the rest came over from earlier rounds. */
private const val ROUND_SIZE = 10

/** Longer than a short Snackbar shows (4 s), with room for an accessibility stretch. */
private const val HINT_RAN_OUT_MILLIS = 10_000L
