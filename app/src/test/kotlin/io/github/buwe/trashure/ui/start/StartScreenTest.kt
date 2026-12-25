package io.github.buwe.trashure.ui.start

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.buwe.trashure.MainActivity
import io.github.buwe.trashure.R
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Promise: opening the app shows the title, and TalkBack finds it as a heading. */
@RunWith(AndroidJUnit4::class)
class StartScreenTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun launchShowsTitleAsHeading() {
        val title = composeRule.activity.getString(R.string.app_name)

        composeRule.onNode(hasText(title) and isHeading()).assertIsDisplayed()
    }
}
