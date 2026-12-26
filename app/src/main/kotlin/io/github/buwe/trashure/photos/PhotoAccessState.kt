package io.github.buwe.trashure.photos

import android.net.Uri

/** What the app knows about its access to the user's photos. */
sealed interface PhotoAccessState {
    /** Not known yet: the first check after start is still running. */
    data object Checking : PhotoAccessState

    /** Never asked: the app explains why it needs access. */
    data object NotAsked : PhotoAccessState

    /** Refused once (or the dialog was dismissed): the app may ask again. */
    data object Refused : PhotoAccessState

    /** Refused twice: Android shows no dialog anymore until the app data is reset. */
    data object Denied : PhotoAccessState

    /** Access is granted and the photos are being read for the first time or again after a failure. */
    data object Loading : PhotoAccessState

    /** Access is granted, but the photos could not be read. */
    data object LoadFailed : PhotoAccessState

    /** Access to all or to selected photos, newest capture first. */
    data class Granted(
        val photos: List<Uri>,
    ) : PhotoAccessState
}
