package io.github.buwe.trashure.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Promise: Trashure stays dark even when the phone is in light mode. */
@RunWith(AndroidJUnit4::class)
class TrashureThemeTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    @Config(qualifiers = "notnight")
    fun lightSystemModeKeepsDarkBackground() {
        var background = Color.Unspecified
        composeRule.setContent { TrashureTheme { background = MaterialTheme.colorScheme.background } }
        composeRule.waitForIdle()

        assertTrue("Background is light: $background", background.luminance() < DARK_LUMINANCE_LIMIT)
    }

    private companion object {
        const val DARK_LUMINANCE_LIMIT = 0.5f
    }
}
