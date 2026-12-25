package io.github.buwe.trashure.ui.photos

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.buwe.trashure.R
import io.github.buwe.trashure.photos.ThumbnailLoader
import kotlinx.coroutines.awaitCancellation
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Promises: every photo keeps its tile and its place, even if it cannot be loaded; a broken
 * tile looks different from one still loading; no photos shows the empty state, not an empty grid.
 */
@RunWith(AndroidJUnit4::class)
class PhotoGridTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val photos = List(3) { Uri.parse("content://media/external/images/media/$it") }

    private fun show(
        photos: List<Uri>,
        loader: ThumbnailLoader,
    ) {
        rule.setContent { PhotoGrid(photos, loader) }
        rule.waitForIdle()
    }

    private fun tile(index: Int): SemanticsNodeInteraction =
        rule.onAllNodesWithTag(PHOTO_TILE_TAG, useUnmergedTree = true)[index]

    private fun shows(tag: String) = hasAnyDescendant(hasTestTag(tag))

    @Test
    fun brokenPhotoKeepsItsTileAndPlace() {
        val broken = photos[1]
        show(photos, Loader { if (it == broken) null else Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888) })

        rule.onAllNodesWithTag(PHOTO_TILE_TAG, useUnmergedTree = true).assertCountEquals(photos.size)
        tile(0).assert(shows(PHOTO_IMAGE_TAG))
        tile(1).assert(shows(BROKEN_IMAGE_TAG))
        tile(2).assert(shows(PHOTO_IMAGE_TAG))
    }

    // A tile still loading shows neither the photo nor the broken symbol.
    @Test
    fun loadingTileIsNotShownAsBroken() {
        show(photos.take(1), Loader { awaitCancellation() })

        tile(0).assert(!shows(PHOTO_IMAGE_TAG) and !shows(BROKEN_IMAGE_TAG))
    }

    @Test
    fun noPhotosShowsTheEmptyState() {
        show(emptyList(), Loader { null })

        rule.onNodeWithText(rule.activity.getString(R.string.grid_empty)).assertExists()
        rule.onAllNodesWithTag(PHOTO_TILE_TAG, useUnmergedTree = true).assertCountEquals(0)
    }
}

private class Loader(
    private val answer: suspend (Uri) -> Bitmap?,
) : ThumbnailLoader {
    override suspend fun load(
        uri: Uri,
        sizePx: Int,
    ): Bitmap? = answer(uri)
}
