package io.github.buwe.trashure.photos

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build

/** The permissions to request; the first one is the one whose rationale Android reports. */
fun photoPermissions(): Array<String> =
    when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> {
            arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
        }

        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> {
            arrayOf(Manifest.permission.READ_MEDIA_IMAGES)
        }

        else -> {
            arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
    }

/** Access to all photos or, from Android 14 on, to the photos the user selected. */
fun Context.hasPhotoAccess(): Boolean =
    photoPermissions().any { checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

fun Activity.showsPhotoRationale(): Boolean = shouldShowRequestPermissionRationale(photoPermissions().first())
