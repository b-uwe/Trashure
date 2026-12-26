package io.github.buwe.trashure.photos

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import androidx.activity.ComponentActivity
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf

/**
 * Promises: the app asks only for permissions it declares (an
 * undeclared one never shows a dialog and looks like a refusal), and partial access counts as access.
 */
@RunWith(AndroidJUnit4::class)
class PhotoPermissionsTest {
    private val application = ApplicationProvider.getApplicationContext<Application>()

    private fun assertRequestsOnlyDeclared() {
        val declared =
            application.packageManager
                .getPackageInfo(application.packageName, PackageManager.GET_PERMISSIONS)
                .requestedPermissions
                .orEmpty()
                .toSet()
        assertTrue(photoPermissions().isNotEmpty())
        assertTrue(declared.containsAll(photoPermissions().toList()))
    }

    @Test
    fun asksOnlyDeclaredPermissions() = assertRequestsOnlyDeclared()

    @Test
    fun noGrantMeansNoAccess() {
        assertEquals(false, application.hasPhotoAccess())
    }

    @Test
    fun selectedPhotosOnlyCountAsAccess() {
        shadowOf(application).grantPermissions(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)

        assertEquals(true, application.hasPhotoAccess())
    }

    @Test
    fun rationaleIsReadFromTheImagePermission() {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        shadowOf(application.packageManager)
            .setShouldShowRequestPermissionRationale(Manifest.permission.READ_MEDIA_IMAGES, true)

        assertEquals(true, activity.showsPhotoRationale())
    }
}
