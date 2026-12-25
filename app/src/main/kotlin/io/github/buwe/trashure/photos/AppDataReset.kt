package io.github.buwe.trashure.photos

import android.app.ActivityManager

/** Wipes the app's own data. Android also forgets the photo permission refusals and ends the app. */
fun interface AppDataReset {
    fun reset()
}

class ActivityManagerAppDataReset(
    private val activityManager: ActivityManager,
) : AppDataReset {
    override fun reset() {
        activityManager.clearApplicationUserData()
    }
}
