package io.github.buwe.trashure.places

import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import java.io.File
import java.io.IOException

/**
 * Promises of PR 13, 1a: the place of every photo read comes back after a restart, so only new photos are read
 * again; a damaged file or one of another version means "nothing read yet", never a crash or a wrong place.
 *
 * Robolectric provides android.net.Uri.
 */
@RunWith(AndroidJUnit4::class)
class PhotoPlaceStoreTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val file by lazy { File(folder.root, "places") }

    /** A fresh store on the same file, as after a restart. */
    private fun store() = PhotoPlaceStore(file)

    // Every level, "Außerhalb der Städte", at sea and no location at all, for a library of many photos.
    private val places =
        List(MANY) { id ->
            uri(id) to
                when (id % 4) {
                    0 -> Place("DE", "DEU-1572", 2_886_242L + id)
                    1 -> Place("JO", "JOR-849", null)
                    2 -> Place.AT_SEA
                    else -> Place.NONE
                }
        }.toMap()

    @Test
    fun withoutAFileNoPlaceIsKnown() {
        assertEquals(emptyMap<Uri, Place>(), store().load())
    }

    @Test
    fun thePlacesReadComeBackAfterARestart() {
        store().save(places)

        assertEquals(places, store().load())
    }

    @Test
    fun aDamagedFileOrOneOfAnotherVersionMeansNothingRead() {
        store().save(places)
        val lines = file.readLines()
        val otherVersion = (listOf(lines.first().replaceBefore("\t", "999")) + lines.drop(1)).joinToString("\n")
        val cutOff = lines.take(2).joinToString("\n") + "\n" + lines[2].take(lines[2].length / 2)
        val records = { last: String -> (lines.dropLast(1) + last).joinToString("\n") }
        val shortRecord = records("${uri(0)}\tDE")
        val cityNoNumber = records("${uri(0)}\tDE\tDEU-1572\tKöln")
        val damaged = listOf("", "garbage\n", "\u0000\u0001\u0002", otherVersion, cutOff, shortRecord, cityNoNumber)

        for (content in damaged) {
            file.writeText(content)

            assertEquals(content, emptyMap<Uri, Place>(), store().load())
        }
    }

    // Storage full: reported, and the places read before stay.
    @Test
    fun aFailedSaveIsReportedAndKeepsThePlacesReadBefore() {
        store().save(places)
        try {
            check(folder.root.setWritable(false))
            assertThrows(IOException::class.java) { store().save(emptyMap()) }
        } finally {
            folder.root.setWritable(true)
        }

        assertEquals(places, store().load())
    }

    private fun uri(id: Int) = Uri.parse("content://media/external/images/media/$id")

    private companion object {
        const val MANY = 5_000
    }
}
