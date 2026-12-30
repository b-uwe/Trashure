package io.github.buwe.trashure.ui.photos

import android.Manifest
import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasProgressBarRangeInfo
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.core.app.ActivityOptionsCompat
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.buwe.trashure.R
import io.github.buwe.trashure.photos.AskedStore
import io.github.buwe.trashure.photos.MemorySortingStore
import io.github.buwe.trashure.photos.PhotoAccessState
import io.github.buwe.trashure.photos.PhotoAccessViewModel
import io.github.buwe.trashure.photos.PhotoLibraryUnavailableException
import io.github.buwe.trashure.photos.RecordingPhotoTrash
import io.github.buwe.trashure.photos.ThumbnailLoader
import io.github.buwe.trashure.photos.noPlaces
import io.github.buwe.trashure.photos.photoPermissions
import io.github.buwe.trashure.photos.photos
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Promises: the system dialog opens only on a button tap, exactly once per tap, never by itself;
 * "Reset" wipes the app data and never opens the dialog; loading is announced, and a failed load
 * offers a retry that leads to the photos.
 */
@RunWith(AndroidJUnit4::class)
class PhotoAccessRouteTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val registry = FakeRegistry()
    private val store = MemoryAskedStore()
    private val photos = photos(PHOTOS)
    private var unavailable = false
    private val viewModel =
        PhotoAccessViewModel(
            { if (unavailable) throw PhotoLibraryUnavailableException() else photos },
            store,
            Dispatchers.Unconfined,
            MemorySortingStore(),
            RecordingPhotoTrash(),
            noPlaces(),
        )
    private var resets = 0

    private fun show(
        granted: Boolean = false,
        rationale: Boolean = false,
    ) {
        viewModel.refresh(granted, rationale)
        rule.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides registry) {
                PhotoAccessRoute(viewModel, appDataReset = { resets++ }, thumbnailLoader = NoThumbnails)
            }
        }
        rule.waitForIdle()
    }

    private fun text(id: Int) = rule.activity.getString(id)

    // Until the first check is done nothing is shown, so a start with access never flashes a button.
    @Test
    fun checkingShowsNoButton() {
        rule.setContent {
            PhotoAccessScreen(state = PhotoAccessState.Checking, actions = noActions, granted = {})
        }

        rule.onAllNodes(hasClickAction()).assertCountEquals(0)
    }

    // While loading TalkBack hears what is going on, and there is nothing to tap by mistake.
    @Test
    fun loadingIsAnnouncedAndOffersNoButton() {
        rule.setContent {
            PhotoAccessScreen(state = PhotoAccessState.Loading, actions = noActions, granted = {})
        }

        rule.onAllNodes(hasClickAction()).assertCountEquals(0)
        rule
            .onNode(hasProgressBarRangeInfo(ProgressBarRangeInfo.Indeterminate))
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.ContentDescription))
    }

    // 1c names itself by a heading and offers exactly one way on: trying again, which shows the photos.
    @Test
    fun loadFailedRetryLeadsToThePhotos() {
        unavailable = true
        show(granted = true)
        rule.onNode(isHeading()).assertExists()
        rule.onAllNodes(hasClickAction()).assertCountEquals(1)

        unavailable = false
        rule.onNode(hasClickAction()).performClick()
        rule.waitForIdle()

        val start = rule.activity.resources.getQuantityString(R.plurals.first_start_button, PHOTOS, PHOTOS)
        rule.onNodeWithText(start).assertExists()
    }

    @Test
    fun buttonOpensTheDialogOnceWithThePhotoPermissions() {
        show()
        rule.onNodeWithText(text(R.string.access_explain_button)).performClick()
        rule.waitForIdle()

        assertEquals(listOf(photoPermissions().toList()), registry.launches)
    }

    @Test
    fun refusalShowsRefusedWithoutAskingAgain() {
        show()
        rule.onNodeWithText(text(R.string.access_explain_button)).performClick()
        registry.answer()
        rule.waitForIdle()

        rule.onNodeWithText(text(R.string.access_refused_text)).assertExists()
        assertEquals(1, registry.launches.size)
    }

    @Test
    fun refusedAsksAgainOnlyOnTap() {
        store.asked = true
        show(rationale = true)
        assertEquals(0, registry.launches.size)

        rule.onNodeWithText(text(R.string.access_refused_button)).performClick()
        rule.waitForIdle()

        assertEquals(1, registry.launches.size)
    }

    // After a grant no access screen may remain: none of the 0a/0b/0c titles or buttons.
    @Test
    fun grantInTheDialogLeavesTheAccessScreen() {
        show()
        rule.onNodeWithText(text(R.string.access_explain_button)).performClick()
        shadowOf(ApplicationProvider.getApplicationContext<Application>())
            .grantPermissions(Manifest.permission.READ_MEDIA_IMAGES)
        registry.answer()
        rule.waitForIdle()

        ACCESS_SCREEN_TEXTS.forEach { rule.onNodeWithText(text(it)).assertDoesNotExist() }
    }

    @Test
    fun resetWipesAppDataAndNeverOpensTheDialog() {
        store.asked = true
        store.sawRationale = true
        show()

        rule.onNodeWithText(text(R.string.access_denied_button)).performClick()
        rule.waitForIdle()

        assertEquals(1, resets)
        assertEquals(0, registry.launches.size)
    }

    // TalkBack users jump between headings, so every screen without access names itself by one.
    @Test
    fun everyScreenWithoutAccessHasItsOwnHeading() {
        var state: PhotoAccessState by mutableStateOf(PhotoAccessState.NotAsked)
        rule.setContent {
            PhotoAccessScreen(state = state, actions = noActions, granted = {})
        }
        val titles =
            mapOf(
                PhotoAccessState.NotAsked to R.string.access_explain_title,
                PhotoAccessState.Refused to R.string.access_refused_title,
                PhotoAccessState.Denied to R.string.access_denied_title,
            )

        titles.forEach { (screen, title) ->
            state = screen
            rule.onNode(isHeading() and hasText(text(title))).assertExists()
        }
    }

    // Largest font on a small phone: the longest screen must still let the user reach its button.
    @Config(qualifiers = "w320dp-h480dp")
    @Test
    fun largeFontStillReachesTheButton() {
        RuntimeEnvironment.setFontScale(LARGE_FONT)
        store.asked = true
        store.sawRationale = true
        show()

        rule
            .onNodeWithText(text(R.string.access_denied_button))
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        rule.waitForIdle()

        assertEquals(1, resets)
    }

    private companion object {
        const val PHOTOS = 4
        const val LARGE_FONT = 2f
        val ACCESS_SCREEN_TEXTS =
            listOf(
                R.string.access_explain_title,
                R.string.access_explain_button,
                R.string.access_refused_title,
                R.string.access_refused_button,
                R.string.access_denied_title,
                R.string.access_denied_button,
            )
    }
}

/** Records launches instead of showing the system dialog; [answer] delivers the result. */
internal class FakeRegistry :
    ActivityResultRegistry(),
    ActivityResultRegistryOwner {
    val launches = mutableListOf<List<Any?>>()
    private var lastRequestCode = 0
    private var lastSingle = false

    override val activityResultRegistry: ActivityResultRegistry get() = this

    override fun <I, O> onLaunch(
        requestCode: Int,
        contract: ActivityResultContract<I, O>,
        input: I,
        options: ActivityOptionsCompat?,
    ) {
        lastRequestCode = requestCode
        lastSingle = input !is Array<*>
        launches.add((input as? Array<*>)?.toList() ?: listOf(input))
    }

    // The route reads the real permission state; one permission alone is answered with [granted].
    fun answer(granted: Boolean = false) {
        dispatchResult(lastRequestCode, if (lastSingle) granted else emptyMap<String, Boolean>())
    }
}

private class MemoryAskedStore : AskedStore {
    override var asked = false
    override var sawRationale = false
}

private val noActions = AccessActions(request = {}, reset = {}, retry = {})

/** Screens under test do not depend on the photos' looks. */
internal object NoThumbnails : ThumbnailLoader {
    override suspend fun load(
        uri: Uri,
        sizePx: Int,
    ): Bitmap? = null
}
