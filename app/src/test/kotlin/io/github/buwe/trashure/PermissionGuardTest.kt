package io.github.buwe.trashure

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Promise: the app requests nothing but read access to images, never INTERNET
 * (CLAUDE.md, privacy). Checks the merged manifest, so libraries count too.
 */
@RunWith(AndroidJUnit4::class)
class PermissionGuardTest {
    @Test
    fun requestsOnlyImageReadAccess() {
        assertEquals(
            setOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED),
            requestedPermissions(),
        )
    }

    private fun requestedPermissions(): Set<String> {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val requested =
            context.packageManager
                .getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
                .requestedPermissions
                .orEmpty()
                .toSet()

        // androidx.core declares this app-private, signature-level permission itself.
        val appPrivate = "${context.packageName}.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION"
        return requested - appPrivate
    }
}
