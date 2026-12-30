package io.github.buwe.trashure.photos

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager

/** The permissions to request; the first one is the one whose rationale Android reports. */
fun photoPermissions(): Array<String> =
    arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)

/** Access to all photos or to the photos the user selected. */
fun Context.hasPhotoAccess(): Boolean =
    photoPermissions().any { checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

fun Activity.showsPhotoRationale(): Boolean = shouldShowRequestPermissionRationale(photoPermissions().first())

/** The location in photos, asked for only when "Ort wählen …" is tapped. */
fun locationPermission(): String = Manifest.permission.ACCESS_MEDIA_LOCATION
