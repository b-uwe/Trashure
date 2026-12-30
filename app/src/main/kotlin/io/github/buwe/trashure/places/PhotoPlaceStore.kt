package io.github.buwe.trashure.places

import android.net.Uri
import android.util.AtomicFile
import androidx.core.net.toUri
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

/**
 * Keeps the [Place] of every photo already read in one private file of the app, apart from the sorting: places can
 * be read again at any time, so this file has a [VERSION] of its own, and one that is missing, damaged or of
 * another version reads as nothing known. [AtomicFile] replaces it as a whole, so an app ended while writing
 * leaves the last state.
 *
 * Format: the first line is [VERSION] and, after a tab, the number of photos; then one line per photo,
 * "uri country province city sea" separated by tabs, each empty if unknown, sea [AT_SEA] for [Place.atSea].
 * MediaStore URIs hold no tab or line break.
 */
class PhotoPlaceStore(
    file: File,
) {
    private val file = AtomicFile(file)

    fun load(): Map<Uri, Place> =
        try {
            parse(file.readFully().decodeToString().lines())
        } catch (_: IOException) {
            // No file yet, or one that cannot be read: nothing read yet.
            emptyMap()
        } catch (_: IllegalArgumentException) {
            // Damaged, cut off or of another version: not guessed at, nothing read yet.
            emptyMap()
        }

    /** Saves [places] in place of the last ones; throws [IOException] and keeps those if it cannot. */
    fun save(places: Map<Uri, Place>) {
        var stream: FileOutputStream? = null
        try {
            stream = file.startWrite()
            stream.write(format(places).encodeToByteArray())
            file.finishWrite(stream)
        } catch (e: IOException) {
            file.failWrite(stream)
            throw e
        }
    }

    companion object {
        const val VERSION = "2"
        private const val SEPARATOR = "\t"
        private const val FIELDS = 5
        private const val CITY_FIELD = 3
        private const val SEA_FIELD = 4
        private const val AT_SEA = "1"

        private fun format(places: Map<Uri, Place>): String =
            (
                listOf(listOf(VERSION, places.size).joinToString(SEPARATOR)) +
                    places.map { (uri, place) ->
                        val sea = if (place.atSea) AT_SEA else ""
                        listOf(uri, place.country.orEmpty(), place.province.orEmpty(), place.city ?: "", sea)
                            .joinToString(SEPARATOR)
                    }
            ).joinToString("\n")

        /** The places in [lines]; throws [IllegalArgumentException] unless they are a whole file of this [VERSION]. */
        private fun parse(lines: List<String>): Map<Uri, Place> {
            // The header names the number of lines after it, so a file cut off at a line break is told apart too.
            require(lines.first() == listOf(VERSION, lines.size - 1).joinToString(SEPARATOR)) { "Not a whole file" }
            return lines.drop(1).associate { line ->
                val fields = line.split(SEPARATOR)
                require(fields.size == FIELDS) { "Not a place" }
                val (uri, country, province) = fields
                val city = fields[CITY_FIELD].unknownIfEmpty()?.toLong()
                val atSea = fields[SEA_FIELD] == AT_SEA
                uri.toUri() to Place(country.unknownIfEmpty(), province.unknownIfEmpty(), city, atSea)
            }
        }

        private fun String.unknownIfEmpty(): String? = ifEmpty { null }
    }
}
