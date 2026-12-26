package io.github.buwe.trashure.photos

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.net.Uri
import androidx.test.core.app.ApplicationProvider

/** Remembers every bin request instead of asking Android; nothing is ever deleted. */
internal class RecordingPhotoTrash : PhotoTrash {
    val requests = mutableListOf<List<Uri>>()

    override fun request(uris: List<Uri>): IntentSender {
        requests += uris
        val context = ApplicationProvider.getApplicationContext<Context>()
        return PendingIntent.getActivity(context, requests.size, Intent(), PendingIntent.FLAG_IMMUTABLE).intentSender
    }
}
