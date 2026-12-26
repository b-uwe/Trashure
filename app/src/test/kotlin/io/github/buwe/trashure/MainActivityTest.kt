package io.github.buwe.trashure

import android.Manifest
import android.app.Application
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf

/**
 * Promises at app level: a fresh start explains and never opens the system dialog by itself,
 * not even after a rotation; access granted in the background replaces the first-ask screen.
 */
@RunWith(AndroidJUnit4::class)
class MainActivityTest {
    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    @Test
    fun freshStartExplainsAndNeverAsksByItself() {
        rule.onNodeWithText(rule.activity.getString(R.string.access_explain_text)).assertExists()
        rule.activityRule.scenario.recreate()
        rule.waitForIdle()

        rule.activityRule.scenario.onActivity { assertNull(shadowOf(it).lastRequestedPermission) }
    }

    @Test
    fun accessGrantedInBackgroundLeavesTheAccessScreen() {
        shadowOf(ApplicationProvider.getApplicationContext<Application>())
            .grantPermissions(Manifest.permission.READ_MEDIA_IMAGES)
        // Access granted while the app was in the background: picked up in onResume.
        rule.activityRule.scenario.recreate()
        rule.waitForIdle()

        val ask = rule.activity.getString(R.string.access_explain_button)
        // Loading runs on Dispatchers.IO, outside the test clock.
        rule.waitUntil(LOAD_TIMEOUT_MS) {
            rule.onAllNodesWithText(ask).fetchSemanticsNodes().isEmpty()
        }
        rule.onNodeWithText(ask).assertDoesNotExist()
    }

    private companion object {
        const val LOAD_TIMEOUT_MS = 5_000L
    }
}
