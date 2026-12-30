package io.github.buwe.trashure.ui.photos

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasProgressBarRangeInfo
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.buwe.trashure.R
import io.github.buwe.trashure.photos.AskedStore
import io.github.buwe.trashure.photos.Decision
import io.github.buwe.trashure.photos.MemorySortingStore
import io.github.buwe.trashure.photos.PhotoAccessViewModel
import io.github.buwe.trashure.photos.RecordingPhotoTrash
import io.github.buwe.trashure.photos.ThumbnailLoader
import io.github.buwe.trashure.photos.noPlaces
import io.github.buwe.trashure.photos.photo
import io.github.buwe.trashure.photos.photos
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Promises: with access the app starts small (1b) and never drops the user into an empty round;
 * the start button opens a round that begins with the newest photo; X leads back to the start;
 * photo and X are announced by TalkBack; each button records its own decision and moves on, a double
 * tap never decides an unseen photo; after the last photo the round ends without deleting anything
 * and leads back to the start.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FirstRoundTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val loader = RecordingLoader()

    private val sortingStore = MemorySortingStore()

    private lateinit var viewModel: PhotoAccessViewModel

    private fun show(
        count: Int,
        fontScale: Float = 1f,
    ) {
        val library = photos(count)
        viewModel =
            PhotoAccessViewModel(
                { library },
                NoStore(),
                Dispatchers.Unconfined,
                sortingStore,
                RecordingPhotoTrash(),
                noPlaces(),
            )
        viewModel.refresh(granted = true, rationale = false)
        rule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                PhotoAccessRoute(viewModel, appDataReset = {}, thumbnailLoader = loader)
            }
        }
        rule.waitForIdle()
    }

    // A polite live region that reads out the text, on the text itself or on a node around it.
    private fun announced(text: String) = isLiveRegion and (hasText(text) or hasAnyDescendant(hasText(text)))

    // The label is a child of its button; buttons merge their children, so look at the unmerged tree.
    private fun button(id: Int) =
        rule.onNode(hasClickAction() and hasAnyDescendant(hasText(rule.activity.getString(id))), useUnmergedTree = true)

    private fun startRound() {
        // With large text 1b needs scrolling; the user can reach the start button that way, too.
        rule
            .onNodeWithText(startButton(FEW))
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        rule.waitForIdle()
    }

    private fun startButton(count: Int) =
        rule.activity.resources.getQuantityString(R.plurals.first_start_button, count, count)

    private fun close() = rule.activity.getString(R.string.round_close)

    private fun progress(position: Int) =
        rule.activity.resources.getQuantityString(R.plurals.round_progress, FEW, position, FEW)

    private fun tap(id: Int) {
        rule.onNodeWithText(rule.activity.getString(id)).performClick()
        rule.waitForIdle()
    }

    @Test
    fun accessShowsTheStartAndNoRoundYet() {
        show(MANY)

        rule.onNodeWithText(startButton(ROUND)).assertExists()
        rule.onAllNodesWithTag(ROUND_PHOTO_TAG).assertCountEquals(0)
    }

    @Test
    fun withoutPhotosThereIsNoWayIntoARound() {
        show(0)

        rule.onAllNodes(hasClickAction()).assertCountEquals(0)
        rule.onAllNodesWithTag(ROUND_PHOTO_TAG).assertCountEquals(0)
    }

    @Test
    fun startOpensTheRoundWithTheNewestPhoto() {
        show(FEW)

        rule.onNodeWithText(startButton(FEW)).performClick()
        rule.waitForIdle()

        rule.onNodeWithTag(ROUND_PHOTO_TAG).assertExists()
        assertEquals(photo(0).uri, loader.requested.first())
    }

    @Test
    fun closeLeadsBackToTheStart() {
        show(FEW)
        rule.onNodeWithText(startButton(FEW)).performClick()
        rule.waitForIdle()

        rule.onNodeWithContentDescription(close()).performClick()
        rule.waitForIdle()

        rule.onAllNodesWithTag(ROUND_PHOTO_TAG).assertCountEquals(0)
    }

    // Promise 29: after ✕ the start offers to go on with the paused round instead of a new one and names the
    // place; going on shows that same photo.
    @Test
    fun theStartOffersToGoOnWhereTheRoundWasPaused() {
        show(FEW)
        startRound()
        tap(R.string.round_trash)

        rule.onNodeWithContentDescription(close()).performClick()
        rule.waitForIdle()

        rule.onAllNodesWithText(startButton(FEW)).assertCountEquals(0)
        val place = rule.activity.resources.getQuantityString(R.plurals.paused_position, FEW, 2, FEW)
        rule.onNodeWithText(place, substring = true).assertExists()
        rule.onNodeWithTag(RESUME_TAG).performScrollTo().performClick()
        rule.waitForIdle()

        rule.onNodeWithText(progress(2)).assertExists()
        assertEquals(photo(1), checkNotNull(viewModel.round.value).current)
    }

    // The photo to judge must actually be on screen, not just its empty frame.
    @Test
    fun theLoadedPhotoIsShown() {
        show(FEW)
        rule.onNodeWithText(startButton(FEW)).performClick()
        rule.waitForIdle()

        val shot = rule.onNodeWithTag(ROUND_PHOTO_TAG).captureToImage().toPixelMap()

        assertEquals(Color.Red, shot[shot.width / 2, shot.height / 2])
    }

    // TalkBack announces how far the round is: the first of three photos is a third of the way.
    @Test
    fun progressIsAnnounced() {
        show(FEW)
        rule.onNodeWithText(startButton(FEW)).performClick()
        rule.waitForIdle()

        rule.onNode(hasProgress).assert(hasProgressBarRangeInfo(ProgressBarRangeInfo(1f / FEW, 0f..1f)))
    }

    // The bar fills as far as "1 of 3" says: filled before the third, empty well after it.
    @Test
    fun progressBarFillsUpToThePosition() {
        show(FEW)
        rule.onNodeWithText(startButton(FEW)).performClick()
        rule.waitForIdle()

        val bar = rule.onNode(hasProgress).captureToImage().toPixelMap()
        val row = bar.height / 2

        assertNotEquals(bar[bar.width / 4, row], bar[bar.width * 2 / 3, row])
        assertEquals(bar[bar.width / 8, row], bar[bar.width / 4, row])
        assertEquals(bar[bar.width * 2 / 3, row], bar[bar.width * 7 / 8, row])
    }

    // Each button records its own decision for the photo shown; a mix-up would put a treasure in the trash.
    @Test
    fun eachButtonRecordsItsDecisionForTheShownPhoto() {
        show(FEW)
        rule.onNodeWithText(startButton(FEW)).performClick()
        rule.waitForIdle()

        tap(R.string.round_trash)
        tap(R.string.round_treasure)
        tap(R.string.round_later)

        val expected =
            mapOf(photo(0).uri to Decision.TRASH, photo(1).uri to Decision.TREASURE, photo(2).uri to Decision.LATER)
        assertEquals(expected, checkNotNull(viewModel.round.value).decisions)
    }

    // After a decision the next photo comes, and "x of n" and the bar move along.
    @Test
    fun aDecisionShowsTheNextPhotoAndCountsOn() {
        show(FEW)
        rule.onNodeWithText(startButton(FEW)).performClick()
        rule.waitForIdle()

        tap(R.string.round_trash)

        assertEquals(photo(1).uri, loader.requested.last())
        rule.onNodeWithText(progress(2)).assertExists()
        rule.onNode(hasProgress).assert(hasProgressBarRangeInfo(ProgressBarRangeInfo(2f / FEW, 0f..1f)))
    }

    // Promises 15, 17 and 28: at photo 1 "Rückgängig" is greyed out; after a decision it brings that photo back
    // and says so.
    @Test
    fun undoIsGreyedOutAtPhotoOneAndBringsTheLastPhotoBack() {
        show(FEW)
        startRound()
        rule.onNodeWithTag(UNDO_TAG).assertIsNotEnabled()
        val placesWithoutHint = labels.map { button(it).getBoundsInRoot() }

        tap(R.string.round_trash)
        rule.onNodeWithTag(UNDO_TAG).assertIsEnabled().performClick()
        rule.waitForIdle()

        assertEquals(photo(0).uri, loader.requested.last())
        rule.onNodeWithText(progress(1)).assertExists()
        rule.onNodeWithTag(UNDO_TAG).assertIsNotEnabled()
        assertTrue(checkNotNull(viewModel.round.value).decisions.isEmpty())
        // Which decision was taken back shows in the hint: the one for Trash, not another.
        rule.onNodeWithTag(HINT_TAG).assertIsDisplayed()
        rule.onNodeWithText(rule.activity.getString(R.string.undone_trash)).assertIsDisplayed()
        // The hint must not push the decisions away from under the thumb.
        assertEquals(placesWithoutHint, labels.map { button(it).getBoundsInRoot() })
        // Once run its course the hint goes and does not come back.
        rule.mainClock.advanceTimeBy(HINT_GONE_MS)
        rule.waitForIdle()
        rule.onAllNodesWithText(rule.activity.getString(R.string.undone_trash)).assertCountEquals(0)
        assertNull(viewModel.steps.undone.value)
    }

    // Promise 28: the hint names the decision taken back, Treasure and Später alike.
    @Test
    fun theHintNamesTheDecisionTakenBack() {
        show(FEW)
        startRound()

        for ((button, hint) in listOf(
            R.string.round_treasure to R.string.undone_treasure,
            R.string.round_later to R.string.undone_later,
        )) {
            tap(button)
            rule.onNodeWithTag(UNDO_TAG).performClick()
            rule.waitForIdle()
            rule.onNodeWithText(rule.activity.getString(hint)).assertIsDisplayed()
        }
    }

    // A double tap before the next photo appears decides only the photo shown; an unseen photo is never decided.
    @Test
    fun aDoubleTapDecidesOnlyTheShownPhoto() {
        show(FEW)
        rule.onNodeWithText(startButton(FEW)).performClick()
        rule.waitForIdle()

        // A click gesture moves the test clock and lets the next photo appear; the click action does not,
        // so the second tap reaches the buttons that still show the first photo, as a fast finger would.
        rule.mainClock.autoAdvance = false
        val trash = rule.onNodeWithText(rule.activity.getString(R.string.round_trash))
        trash.performSemanticsAction(SemanticsActions.OnClick)
        trash.performSemanticsAction(SemanticsActions.OnClick)
        rule.onNodeWithText(progress(1)).assertExists()
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()

        assertEquals(mapOf(photo(0).uri to Decision.TRASH), checkNotNull(viewModel.round.value).decisions)
        rule.onNodeWithText(progress(2)).assertExists()
    }

    // TalkBack users don't see the counter change: after a decision the new position is announced, once.
    // The bar must not be announced as well, neither on its own nor as part of the announced position.
    @Test
    fun theNewPositionIsAnnouncedOnceAfterADecision() {
        show(FEW)
        startRound()

        tap(R.string.round_trash)

        rule.onNode(announced(progress(2)), useUnmergedTree = true).assertExists()
        rule
            .onAllNodes(isLiveRegion and (hasProgress or hasAnyDescendant(hasProgress)), useUnmergedTree = true)
            .assertCountEquals(0)
    }

    // The end of the round is announced to TalkBack users when it appears and can be jumped to as a heading.
    // It is a new screen, not a changed text: only a pane title is announced on appearing, a live region is not.
    @Test
    fun theEndOfTheRoundIsAnnounced() {
        show(FEW)
        startRound()

        repeat(FEW) { tap(R.string.round_treasure) }

        val title = rule.activity.getString(R.string.round_done_title)
        rule.onNode(isHeading() and hasText(title)).assertExists()
        rule.onNode(SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, title)).assertExists()
        // Announced once: no live region reads the title a second time.
        rule.onAllNodes(announced(title), useUnmergedTree = true).assertCountEquals(0)
    }

    // After the last photo the round ends on its own screen, deletes nothing, and leads back to the start.
    // Später keeps the photos open, so the start offers them again.
    @Test
    fun theLastDecisionEndsTheRoundAndLeadsBackToTheStart() {
        show(FEW)
        rule.onNodeWithText(startButton(FEW)).performClick()
        rule.waitForIdle()

        repeat(FEW) { tap(R.string.round_later) }
        rule.onNode(isHeading() and hasText(rule.activity.getString(R.string.round_done_title))).assertExists()
        rule.onAllNodesWithTag(ROUND_PHOTO_TAG).assertCountEquals(0)

        tap(R.string.round_done_button)

        rule.onNodeWithText(startButton(FEW)).assertExists()
    }

    private fun assertStorageFullShown() {
        val title = rule.activity.getString(R.string.storage_full_title)
        rule.onNode(isHeading() and hasText(title)).assertIsDisplayed()
        rule.onNode(SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, title)).assertExists()
        rule.onNodeWithText(rule.activity.getString(R.string.storage_full_text)).assertIsDisplayed()
        // "Try again" is the only way on: no photo, no decision buttons, no X, no start.
        rule.onAllNodes(hasClickAction()).assertCountEquals(1)
        button(R.string.storage_full_retry).assertIsDisplayed()
        rule.onAllNodesWithTag(ROUND_PHOTO_TAG).assertCountEquals(0)
    }

    // Phone full (approved picture, rev 18): instead of the next photo the message with "Try again";
    // once saving works, the next photo follows.
    @Test
    fun aDecisionThatCannotBeSavedShowsStorageFullUntilARetryWorks() {
        show(FEW)
        startRound()
        sortingStore.full = true

        tap(R.string.round_trash)

        assertStorageFullShown()

        sortingStore.full = false
        button(R.string.storage_full_retry).performClick()
        rule.waitForIdle()

        rule.onNodeWithTag(ROUND_PHOTO_TAG).assertIsDisplayed()
        assertEquals(photo(1).uri, loader.requested.last())
        rule.onNodeWithText(progress(2)).assertExists()
    }

    // The same message when X cannot be saved: never the start screen as if the round were left.
    @Test
    fun closingARoundThatCannotBeSavedShowsStorageFull() {
        show(FEW)
        startRound()
        sortingStore.full = true

        rule.onNodeWithContentDescription(close()).performClick()
        rule.waitForIdle()

        assertStorageFullShown()
        rule.onAllNodesWithText(startButton(FEW)).assertCountEquals(0)
    }

    // The same message when losing access cannot be saved: it comes before "no photos without access".
    @Test
    fun losingAccessWhenTheRoundCannotBeDroppedShowsStorageFull() {
        show(FEW)
        startRound()
        sortingStore.full = true

        rule.runOnUiThread { viewModel.refresh(granted = false, rationale = false) }
        rule.waitForIdle()

        assertStorageFullShown()
    }

    // Every button must be hit by the finger aiming at it and say what it does: on any width and with
    // large text (accessibility setting) the buttons never overlap, each stays big enough to tap, keeps
    // its side, and each label stays whole: not cut off, not outside its button, no word broken
    // ("Treasu-re", "Spät-er"). The buttons give up the single row only when the words need it: one row
    // on a common phone, "Later" on top when it no longer fits between, a column when Trash and Treasure
    // don't fit side by side either.
    @Test
    @Config(qualifiers = "w260dp-h640dp")
    fun onAVeryNarrowScreenTheButtonsStayApartAndReadable() =
        assertButtonsApartAndReadable(fontScale = 1f, ButtonLayout.ONE_ROW)

    @Test
    @Config(qualifiers = "w260dp-h640dp")
    fun onAVeryNarrowScreenWithLargeTextTheButtonsStayApartAndReadable() =
        assertButtonsApartAndReadable(fontScale = LARGE_FONT, ButtonLayout.COLUMN)

    @Test
    @Config(qualifiers = "w300dp-h640dp")
    fun onANarrowScreenTheButtonsStayApartAndReadable() =
        assertButtonsApartAndReadable(fontScale = 1f, ButtonLayout.ONE_ROW)

    @Test
    @Config(qualifiers = "w300dp-h640dp")
    fun onANarrowScreenWithLargeTextTheButtonsStayApartAndReadable() =
        assertButtonsApartAndReadable(fontScale = LARGE_FONT, ButtonLayout.LATER_ON_TOP)

    @Test
    @Config(qualifiers = "w448dp-h891dp")
    fun onAWideScreenTheButtonsStayApartAndReadable() =
        assertButtonsApartAndReadable(fontScale = 1f, ButtonLayout.ONE_ROW, undoBetween = true)

    @Test
    @Config(qualifiers = "w448dp-h891dp")
    fun onAWideScreenWithLargeTextTheButtonsStayApartAndReadable() =
        assertButtonsApartAndReadable(fontScale = LARGE_FONT, ButtonLayout.ONE_ROW)

    private fun assertButtonsApartAndReadable(
        fontScale: Float,
        expected: ButtonLayout,
        undoBetween: Boolean = false,
    ) {
        show(FEW, fontScale)
        startRound()

        val bounds = labels.map { button(it).getBoundsInRoot() }
        bounds.forEachIndexed { index, rect ->
            assertTrue(rect.right - rect.left >= MIN_TOUCH)
            assertTrue(rect.bottom - rect.top >= MIN_TOUCH)
            bounds.drop(index + 1).forEach { other -> assertFalse("buttons overlap", rect.overlaps(other)) }
        }
        // Trash stays left of Treasure, as the swipe directions will be, with "Later" between or above them;
        // in a column the order is Later, Trash, Treasure.
        val (trash, later, treasure) = bounds
        val sideBySide = trash.right <= treasure.left
        val actual =
            when {
                sideBySide && trash.right <= later.left && later.right <= treasure.left -> ButtonLayout.ONE_ROW
                sideBySide && later.bottom <= minOf(trash.top, treasure.top) -> ButtonLayout.LATER_ON_TOP
                later.bottom <= trash.top && trash.bottom <= treasure.top -> ButtonLayout.COLUMN
                else -> null
            }
        assertEquals(expected, actual)
        assertUndoClearOf(bounds, undoBetween)
        labels.forEach { id ->
            val label = rule.onNodeWithText(rule.activity.getString(id), useUnmergedTree = true).fetchSemanticsNode()
            val layouts = mutableListOf<TextLayoutResult>()
            assertTrue(label.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts) == true)

            val text = layouts.single()
            val longestWord = text.multiParagraph.minIntrinsicWidth
            assertTrue("${text.layoutInput.text} splits a word", longestWord <= text.size.width)
            assertFalse("${text.layoutInput.text} is cut off", text.didOverflowHeight)
            val unclipped = Rect(label.positionInRoot, label.size.toSize())
            assertTrue(button(id).fetchSemanticsNode().boundsInRoot.encloses(unclipped))
        }
    }

    // "Rückgängig" is never hit by mistake: it is a full touch target clear of all three decisions; in one row
    // with room for it, it sits below "Later", between Trash and Treasure.
    private fun assertUndoClearOf(
        decisions: List<DpRect>,
        between: Boolean,
    ) {
        val undo = rule.onNodeWithTag(UNDO_TAG).getBoundsInRoot()
        assertTrue(undo.right - undo.left >= MIN_TOUCH && undo.bottom - undo.top >= MIN_TOUCH)
        decisions.forEach { rect -> assertFalse("undo overlaps a decision", rect.overlaps(undo)) }
        if (between) {
            val (trash, later, treasure) = decisions
            assertTrue(trash.right <= undo.left && undo.right <= treasure.left && later.bottom <= undo.top)
        }
    }

    // TalkBack users must hear what the photo is and find the way out; the wording is not the promise.
    @Test
    fun photoAndCloseAreAnnounced() {
        show(FEW)
        rule.onNodeWithText(startButton(FEW)).performClick()
        rule.waitForIdle()

        rule.onNodeWithTag(ROUND_PHOTO_TAG).assert(hasAnyContentDescription)
        rule.onNode(hasContentDescription(close()) and hasClickAction()).assertExists()
    }

    private companion object {
        const val FEW = 3
        const val MANY = 12
        const val ROUND = 10
        const val LARGE_FONT = 2f
        val MIN_TOUCH = 48.dp
        val labels = listOf(R.string.round_trash, R.string.round_later, R.string.round_treasure)
        val hasProgress = SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo)
        val isLiveRegion = SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite)
        val hasAnyContentDescription =
            SemanticsMatcher("has a content description") {
                it.config
                    .getOrNull(SemanticsProperties.ContentDescription)
                    .orEmpty()
                    .any(String::isNotBlank)
            }
    }
}

private enum class ButtonLayout { ONE_ROW, LATER_ON_TOP, COLUMN }

private fun DpRect.overlaps(other: DpRect) =
    left < other.right && other.left < right && top < other.bottom && other.top < bottom

private fun Rect.encloses(other: Rect) =
    left <= other.left && top <= other.top && right >= other.right && bottom >= other.bottom

private class RecordingLoader : ThumbnailLoader {
    val requested = mutableListOf<Uri>()

    override suspend fun load(
        uri: Uri,
        sizePx: Int,
    ): Bitmap? {
        requested += uri
        // Pure red: no theme colour, so the photo cannot be mistaken for the empty frame behind it.
        return Bitmap.createBitmap(PHOTO_PX, PHOTO_PX, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.Red.toArgb()) }
    }

    private companion object {
        const val PHOTO_PX = 64
    }
}

private class NoStore : AskedStore {
    override var asked = false
    override var sawRationale = false
}

/** Longer than a short snackbar stays on screen. */
private const val HINT_GONE_MS = 10_000L
