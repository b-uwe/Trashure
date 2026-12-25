package io.github.buwe.trashure

import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Promise: the app requests no permission at all, INTERNET included
 * (CLAUDE.md, privacy). Checks the merged manifest, so libraries count too.
 */
@RunWith(AndroidJUnit4::class)
class PermissionGuardTest {
    @Test
    fun appRequestsNoPermission() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val requested =
            context.packageManager
                .getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
                .requestedPermissions
                .orEmpty()
                .toList()

        // androidx.core declares this app-private, signature-level permission itself.
        val appPrivate = "${context.packageName}.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION"

        assertEquals(emptyList<String>(), requested - appPrivate)
    }
}
