package io.github.buwe.trashure.photos

import android.app.ActivityManager
import android.app.Application
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf

/** Promise: "Reset" really asks Android to wipe the app data (Robolectric only records it). */
@RunWith(AndroidJUnit4::class)
class ActivityManagerAppDataResetTest {
    @Test
    fun resetClearsAppData() {
        val activityManager =
            ApplicationProvider.getApplicationContext<Application>().getSystemService(ActivityManager::class.java)

        ActivityManagerAppDataReset(activityManager).reset()

        assertTrue(shadowOf(activityManager).isApplicationUserDataCleared)
    }
}
