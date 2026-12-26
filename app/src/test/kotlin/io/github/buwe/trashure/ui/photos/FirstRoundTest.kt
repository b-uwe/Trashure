package io.github.buwe.trashure.ui.photos

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasProgressBarRangeInfo
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.buwe.trashure.R
import io.github.buwe.trashure.photos.AskedStore
import io.github.buwe.trashure.photos.PhotoAccessViewModel
import io.github.buwe.trashure.photos.ThumbnailLoader
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode

/**
 * Promises: with access the app starts small (1b) and never drops the user into an empty round;
 * the start button opens a round that begins with the newest photo; X leads back to the start;
 * photo and X are announced by TalkBack.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FirstRoundTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val loader = RecordingLoader()

    private fun show(count: Int) {
        val photos = List(count) { Uri.parse("content://media/external/images/media/$it") }
        val viewModel = PhotoAccessViewModel({ photos }, NoStore(), Dispatchers.Unconfined)
        viewModel.refresh(granted = true, rationale = false)
        rule.setContent { PhotoAccessRoute(viewModel, appDataReset = {}, thumbnailLoader = loader) }
        rule.waitForIdle()
    }

    private fun startButton(count: Int) =
        rule.activity.resources.getQuantityString(R.plurals.first_start_button, count, count)

    private fun close() = rule.activity.getString(R.string.round_close)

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
        assertEquals(Uri.parse("content://media/external/images/media/0"), loader.requested.first())
    }

    @Test
    fun closeLeadsBackToTheStart() {
        show(FEW)
        rule.onNodeWithText(startButton(FEW)).performClick()
        rule.waitForIdle()

        rule.onNodeWithContentDescription(close()).performClick()
        rule.waitForIdle()

        rule.onAllNodesWithTag(ROUND_PHOTO_TAG).assertCountEquals(0)
        rule.onNodeWithText(startButton(FEW)).assertExists()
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
        val hasProgress = SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo)
        val hasAnyContentDescription =
            SemanticsMatcher("has a content description") {
                it.config
                    .getOrNull(SemanticsProperties.ContentDescription)
                    .orEmpty()
                    .any(String::isNotBlank)
            }
    }
}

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
