package io.github.buwe.trashure.photos

import android.app.PendingIntent
import android.content.ClipData
import android.content.ContentProvider
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.provider.MediaStore.AUTHORITY
import android.provider.MediaStore.Images.Media
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.shadows.ShadowContentResolver

/**
 * Promise 1 (PR-6 page, rev 13): the app never deletes on its own. It only asks Android to move exactly
 * the given photos to the bin, where they can be restored for 30 days; Android shows its own dialog
 * and does the work only after "Zulassen". The app neither deletes nor changes a photo itself.
 */
@RunWith(AndroidJUnit4::class)
class MediaStorePhotoTrashTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val media = FakeMedia(PendingIntent.getActivity(context, 0, Intent(), PendingIntent.FLAG_IMMUTABLE))

    private fun uris(vararg ids: Long) = ids.map { ContentUris.withAppendedId(Media.EXTERNAL_CONTENT_URI, it) }

    private fun request(uris: List<Uri>): IntentSender {
        media.attachInfo(context, ProviderInfo().apply { authority = AUTHORITY })
        ShadowContentResolver.registerProviderInternal(AUTHORITY, media)
        return MediaStorePhotoTrash(context.contentResolver).request(uris)
    }

    @Test
    fun theAppOnlyAsksAndroidToMoveExactlyThesePhotosToTheBin() {
        val sender = request(uris(7, 3))

        assertEquals(TRASH_REQUEST, media.method)
        assertEquals(uris(7, 3), media.uris)
        assertEquals(1, media.trashed)
        assertEquals(media.answer.intentSender, sender)
        assertEquals(0, media.writes)
    }

    /** MediaStore as far as a bin request reaches it; any direct delete, update or insert is counted. */
    private class FakeMedia(
        val answer: PendingIntent,
    ) : ContentProvider() {
        var method: String? = null
        var uris: List<Uri> = emptyList()
        var trashed: Int? = null
        var writes = 0

        override fun call(
            method: String,
            arg: String?,
            extras: Bundle?,
        ): Bundle {
            this.method = method
            val clip = requireNotNull(extras?.getParcelable(CLIP_DATA, ClipData::class.java))
            uris = List(clip.itemCount) { clip.getItemAt(it).uri }
            trashed =
                extras
                    .getParcelable(CONTENT_VALUES, ContentValues::class.java)
                    ?.getAsInteger(MediaStore.MediaColumns.IS_TRASHED)
            return Bundle().apply { putParcelable(RESULT, answer) }
        }

        override fun onCreate() = true

        override fun query(
            uri: Uri,
            projection: Array<out String>?,
            selection: String?,
            selectionArgs: Array<out String>?,
            sortOrder: String?,
        ): Cursor? = null

        override fun getType(uri: Uri): String? = null

        override fun insert(
            uri: Uri,
            values: ContentValues?,
        ): Uri? = null.also { writes++ }

        override fun delete(
            uri: Uri,
            selection: String?,
            selectionArgs: Array<out String>?,
        ) = 0.also { writes++ }

        override fun update(
            uri: Uri,
            values: ContentValues?,
            selection: String?,
            selectionArgs: Array<out String>?,
        ) = 0.also { writes++ }
    }

    // MediaStore's own keys for a bin request; hidden in the SDK, so spelled out here.
    private companion object {
        const val TRASH_REQUEST = "create_trash_request"
        const val CLIP_DATA = "clip_data"
        const val CONTENT_VALUES = "content_values"
        const val RESULT = "result"
    }
}
