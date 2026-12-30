package io.github.buwe.trashure.places

import android.annotation.SuppressLint
import android.content.ContentResolver
import android.net.Uri
import android.provider.MediaStore
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.IOException

/**
 * Where a photo was taken, from its own metadata; null if it tells none or cannot be read. Throws
 * [LocationRefused] if the app may not read locations at all.
 */
fun interface PhotoLocations {
    suspend fun location(uri: Uri): LonLat?
}

/** The app may not read where photos were taken (ACCESS_MEDIA_LOCATION missing or taken back). */
class LocationRefused(
    cause: Throwable? = null,
) : Exception(cause)

/**
 * Reads the GPS position from the photo's EXIF data on [dispatcher], never on the caller's thread. The original is
 * requested, as Android strips the position from every other copy; without ACCESS_MEDIA_LOCATION MediaProvider
 * refuses it with an UnsupportedOperationException, thrown on as [LocationRefused]. The answer is null for a photo
 * that is gone, broken, or not one of MediaStore's: those are what ContentResolver and ExifInterface throw for a
 * single photo, and for exactly 0/0, which cameras write without a fix. The position is handed on once and never
 * kept or logged.
 */
class ExifPhotoLocations(
    private val resolver: ContentResolver,
    private val dispatcher: CoroutineDispatcher,
) : PhotoLocations {
    // The lint rule is about bugs of the framework class before API 25; minSdk is 34, no extra library.
    @SuppressLint("ExifInterface")
    override suspend fun location(uri: Uri): LonLat? =
        withContext(dispatcher) {
            try {
                val original = MediaStore.setRequireOriginal(uri)
                val photo = resolver.openInputStream(original) ?: throw IOException("No photo")
                val latLon = FloatArray(2)
                val known = photo.use { android.media.ExifInterface(it).getLatLong(latLon) }
                val (lat, lon) = latLon
                // Exactly 0/0 is a camera without a fix, not a place in the sea: no place either. Compared as numbers,
                // so -0 (0 with an S or W ref) is 0 as well.
                if (known && latLon.any { it != 0f }) LonLat(lon.toDouble(), lat.toDouble()) else null
            } catch (refused: UnsupportedOperationException) {
                // No ACCESS_MEDIA_LOCATION: MediaProvider refuses the original of every photo, so none is read.
                throw LocationRefused(refused)
            } catch (_: SecurityException) {
                // Any other refusal of the photo: no place either.
                null
            } catch (_: IOException) {
                // Gone or broken: no place either.
                null
            } catch (_: IllegalArgumentException) {
                // A uri MediaStore does not know: no place, the others are still read.
                null
            }
        }
}
