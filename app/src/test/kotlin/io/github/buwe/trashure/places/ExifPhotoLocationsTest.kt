package io.github.buwe.trashure.places

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.media.ExifInterface
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowContentResolver
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.function.Supplier
import kotlin.math.withSign

/**
 * Promises of PR 13, 1a: a photo's position comes from its EXIF data, south and west included. The original is
 * requested, as Android strips the position from every other copy. A photo without position, one the app may
 * not read, or a broken one has no place; none of them ends the reading.
 *
 * Robolectric provides the content resolver; each photo is only served under the uri the test names.
 */
@RunWith(AndroidJUnit4::class)
class ExifPhotoLocationsTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val resolver = context.contentResolver
    private val uri = Uri.parse("content://media/external/images/media/1")

    private fun serve(photo: () -> InputStream) {
        shadowOf(resolver).registerInputStreamSupplier(MediaStore.setRequireOriginal(uri), Supplier(photo))
    }

    private fun locate(photo: Uri = uri): LonLat? {
        var read: LonLat? = null
        runTest { read = ExifPhotoLocations(resolver, StandardTestDispatcher(testScheduler)).location(photo) }
        return read
    }

    @Test
    fun theOriginalTellsWhereThePhotoWasTakenInEveryHemisphere() {
        for (at in listOf(LonLat(6.95, 50.93333), LonLat(-43.2, -22.9), A_CORUNA)) {
            serve { jpeg(at) }

            val read = locate()

            assertEquals(at.toString(), at.lon, read!!.lon, PRECISION)
            assertEquals(at.toString(), at.lat, read.lat, PRECISION)
        }
    }

    // The photo is read on the dispatcher given, never on the thread that asks: the gallery never freezes.
    @Test
    fun thePhotoIsReadOnTheDispatcherGivenNeverOnTheCaller() {
        var readOn: Thread? = null
        serve {
            readOn = Thread.currentThread()
            jpeg()
        }
        val io = Executors.newSingleThreadExecutor()
        val ioThread = io.submit(Callable { Thread.currentThread() }).get()

        io.asCoroutineDispatcher().use { dispatcher ->
            runBlocking { ExifPhotoLocations(resolver, dispatcher).location(uri) }
        }

        assertSame(ioThread, readOn)
    }

    @Test
    fun aPhotoWithoutPositionHasNone() {
        serve { jpeg() }

        assertNull(locate())
    }

    // Device test of 0.0.18: without a fix Uwe's camera writes GPS 0/0. Uwe: "Geo-Koordinaten EXAKT 0.00,0.00 ist wie
    // 'Keine Geo-Koordinaten' zu behandeln!": "Ohne Ortsangabe", never "Auf See", with refs or without.
    @Test
    fun gpsZeroZeroIsNoPosition() {
        // South and west turn the zero into -0.0: still no place.
        for ((at, refs) in listOf(LonLat(0.0, 0.0) to false, LonLat(0.0, 0.0) to true, LonLat(-0.0, -0.0) to true)) {
            serve { jpeg(at, refs) }

            assertNull("$at refs $refs", locate())
        }
    }

    // Without access to the photo Android throws SecurityException: that photo has no position.
    @Test
    fun aPhotoTheAppMayNotReadHasNoPosition() {
        serve { throw SecurityException("READ_MEDIA_IMAGES") }

        assertNull(locate())
    }

    // PR 14, item 1-ii: without ACCESS_MEDIA_LOCATION MediaProvider turns the original down with
    // UnsupportedOperationException. That is no photo "Ohne Ortsangabe" but no location for any photo at all.
    @Test
    fun withoutTheLocationPermissionNoPhotoIsTakenForOneWithoutPosition() {
        serve { throw UnsupportedOperationException("No location") }

        assertThrows(LocationRefused::class.java) { locate() }
    }

    // Broken while read, or gone before it could be opened (the resolver hands out no stream).
    // A photo the system does not know (deleted in between) has no place; the others are still read.
    @Test
    fun aPhotoTheSystemDoesNotKnowHasNoPosition() {
        serve { throw IllegalArgumentException("Unknown URI") }

        assertNull(locate())
    }

    @Test
    fun aBrokenOrVanishedPhotoHasNoPosition() {
        serve {
            object : InputStream() {
                override fun read(): Int = throw IOException("broken")
            }
        }
        assertNull(locate())

        // Robolectric hands out a stream of its own for every uri it serves, so only a provider can hand out none.
        // Attached like a real provider, or the resolver turns the read down before asking it.
        val noPhotos = NoPhotos().apply { attachInfo(context, ProviderInfo().apply { authority = MEDIA }) }
        ShadowContentResolver.registerProviderInternal(MEDIA, noPhotos)
        assertNull(locate(Uri.parse("content://media/external/images/media/2")))
    }

    private companion object {
        const val PRECISION = 1e-4
        const val MEDIA = MediaStore.AUTHORITY

        /** The smallest JPEG, with the position at [at] written by Android's own ExifInterface, or none. */
        fun jpeg(
            at: LonLat? = null,
            refs: Boolean = true,
        ): InputStream {
            val file = File.createTempFile("photo", ".jpg")
            file.writeBytes(listOf(0xFF, 0xD8, 0xFF, 0xD9).map(Int::toByte).toByteArray())
            if (at != null) {
                val exif = ExifInterface(file.absolutePath)
                exif.setAttribute(ExifInterface.TAG_GPS_LATITUDE, at.lat.degrees())
                exif.setAttribute(ExifInterface.TAG_GPS_LATITUDE_REF, ref(refs, at.lat, "S", "N"))
                exif.setAttribute(ExifInterface.TAG_GPS_LONGITUDE, at.lon.degrees())
                exif.setAttribute(ExifInterface.TAG_GPS_LONGITUDE_REF, ref(refs, at.lon, "W", "E"))
                exif.saveAttributes()
            }
            return ByteArrayInputStream(file.readBytes()).also { _ -> file.delete() }
        }

        /** The hemisphere as EXIF writes it, by the sign even of a zero; empty for a camera that leaves it out. */
        fun ref(
            refs: Boolean,
            degrees: Double,
            negative: String,
            positive: String,
        ) = if (!refs) "" else if (1.0.withSign(degrees) < 0) negative else positive

        /** Degrees as EXIF writes them: whole degrees, minutes and seconds in thousandths. */
        fun Double.degrees(): String {
            val seconds = Math.round(Math.abs(this) * SECONDS_PER_DEGREE * MILLI)
            return "${seconds / (SECONDS_PER_DEGREE * MILLI)}/1,0/1,${seconds % (SECONDS_PER_DEGREE * MILLI)}/$MILLI"
        }

        const val SECONDS_PER_DEGREE = 3_600
        const val MILLI = 1_000

        /** West and north: the photos of the device test of 0.0.18 that were taken there keep their place. */
        val A_CORUNA = LonLat(-8.4115, 43.3623)
    }
}

/** A media provider that has no file for any photo, as one gone before it was opened. */
private class NoPhotos : ContentProvider() {
    override fun onCreate() = true

    override fun openFile(
        uri: Uri,
        mode: String,
    ): ParcelFileDescriptor? = null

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
    ): Uri? = null

    override fun delete(
        uri: Uri,
        selection: String?,
        selectionArgs: Array<out String>?,
    ) = 0

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?,
    ) = 0
}
