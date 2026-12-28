package io.github.buwe.trashure.photos

import android.net.Uri
import android.util.AtomicFile
import androidx.core.net.toUri
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

/**
 * Keeps the [Sorting] in one private file of the app; allowBackup="false" and the data extraction rules keep it
 * on the device. [AtomicFile] replaces the file as a whole, so an app ended while writing leaves the last state.
 *
 * Format: the first line is [VERSION]. A goal follows as a [GOAL] line: after a tab its years joined by
 * [LIST_SEPARATOR], empty for "Egal", then one field per folder, none for "Alle", each name percent-encoded so
 * any name, even an empty one, keeps its tabs and line breaks. A [ROUND] line
 * ([PAUSED] once paused) follows if a round is in progress, then the goal it was started for, if any, as a
 * line of the same form, then one [PHOTO] record per photo of the round ([TAKEN_BACK] for one taken back on
 * "Runde geschafft"), one
 * [CARRIED] record per Trash photo carried over from earlier rounds ([CARRIED_TAKEN_BACK] once taken back), one
 * [ASKED] record per photo of an open bin dialog and one [DECIDED] record per decision, each
 * "kind uri decision date size", separated by tabs; an [ASKED] record holds placeholders for decision, date and
 * size, read back as none.
 * MediaStore URIs hold no tab or line break.
 */
class FileSortingStore(
    file: File,
) : SortingStore {
    private val file = AtomicFile(file)

    override fun load(): Sorting =
        try {
            parse(file.readFully().decodeToString().lines())
        } catch (_: IOException) {
            // No file yet, or one that cannot be read: nothing sorted.
            Sorting.EMPTY
        } catch (_: IllegalArgumentException) {
            // Damaged or of another version: not guessed at, nothing sorted.
            Sorting.EMPTY
        }

    override fun save(sorting: Sorting) {
        var stream: FileOutputStream? = null
        try {
            stream = file.startWrite()
            stream.write(format(sorting).encodeToByteArray())
            file.finishWrite(stream)
        } catch (e: IOException) {
            // The last saved state stays; the caller tells the user instead of acting as if it were saved.
            file.failWrite(stream)
            throw e
        }
    }

    /** One line after the header: a photo of the round, or a decision. */
    private sealed interface Record {
        class InRound(
            val photo: Photo,
            val decision: Decision?,
            val takenBack: Boolean,
            val carried: Boolean,
        ) : Record

        class Kept(
            val uri: Uri,
            val decided: Decided,
        ) : Record

        class Asked(
            val uri: Uri,
        ) : Record
    }

    private companion object {
        /** A file of another version is not guessed at: it counts as nothing sorted. */
        const val VERSION = "2"
        const val GOAL = "goal"
        const val LIST_SEPARATOR = ","
        const val GOAL_MIN_FIELDS = 2
        const val ROUND = "round"
        const val PAUSED = "paused-round"
        const val PHOTO = "photo"
        const val TAKEN_BACK = "taken-back"
        const val CARRIED = "carried"
        const val CARRIED_TAKEN_BACK = "carried-taken-back"
        const val DECIDED = "decided"
        const val ASKED = "asked"
        const val UNDECIDED = "-"
        const val SEPARATOR = "\t"
        const val FIELDS = 5
        const val KIND_FIELD = 0
        const val URI_FIELD = 1
        const val DECISION_FIELD = 2
        const val DATE_FIELD = 3
        const val SIZE_FIELD = 4

        fun format(sorting: Sorting): String =
            buildList {
                add(VERSION)
                sorting.goal?.let { add(it.toLine()) }
                sorting.round?.let { round ->
                    add(if (sorting.paused) PAUSED else ROUND)
                    round.goal?.let { add(it.toLine()) }
                    round.carried.forEach {
                        val kind = if (it.uri in round.takenBack) CARRIED_TAKEN_BACK else CARRIED
                        add(record(kind, it, round.decisions[it.uri]))
                    }
                    round.photos.forEach {
                        val kind = if (it.uri in round.takenBack) TAKEN_BACK else PHOTO
                        add(record(kind, it, round.decisions[it.uri]))
                    }
                }
                sorting.asked.forEach { add(record(ASKED, Photo(it, 0, 0), null)) }
                sorting.decided.forEach { (uri, decided) ->
                    add(record(DECIDED, Photo(uri, decided.dateModified, decided.size), decided.decision))
                }
            }.joinToString("\n")

        /** The line [toGoal] reads back as this goal. */
        fun Goal.toLine(): String =
            (listOf(GOAL, years.joinToString(LIST_SEPARATOR)) + folders.map(Uri::encode)).joinToString(SEPARATOR)

        fun record(
            kind: String,
            photo: Photo,
            decision: Decision?,
        ): String {
            // Not "decision?.name ?: UNDECIDED": a name is never null, so Kover counts a branch no input reaches.
            val decisionName = if (decision == null) UNDECIDED else decision.name
            return listOf(kind, photo.uri.toString(), decisionName, photo.dateModified, photo.size)
                .joinToString(SEPARATOR)
        }

        /** The sorting in [lines]; throws [IllegalArgumentException] unless they are a file of this [VERSION]. */
        fun parse(lines: List<String>): Sorting {
            require(lines.first() == VERSION) { "Not a file of version $VERSION" }
            val goal = lines.getOrNull(1)?.toGoal()
            val body = lines.drop(if (goal == null) 1 else 2)
            val paused = body.firstOrNull() == PAUSED
            val hasRound = paused || body.firstOrNull() == ROUND
            val afterRound = body.drop(if (hasRound) 1 else 0)
            // Only a round's goal can stand here: the goal for the next rounds came before the round.
            val roundGoal = afterRound.firstOrNull()?.toGoal()
            val records = afterRound.drop(if (roundGoal == null) 0 else 1).map { it.toRecord() }
            val inRound = records.filterIsInstance<Record.InRound>()
            val round =
                Round(
                    photos = inRound.filterNot { it.carried }.map { it.photo },
                    decisions =
                        inRound
                            .mapNotNull { record ->
                                record.decision?.let { record.photo.uri to it }
                            }.toMap(),
                    takenBack = inRound.filter { it.takenBack }.mapTo(HashSet()) { it.photo.uri },
                    carried = inRound.filter { it.carried }.map { it.photo },
                    goal = roundGoal,
                )
            return Sorting(
                round = round.takeIf { hasRound },
                decided = records.filterIsInstance<Record.Kept>().associate { it.uri to it.decided },
                // A file from before the bin dialog was kept has no such record: nothing asked.
                asked = records.filterIsInstance<Record.Asked>().map { it.uri },
                paused = paused,
                goal = goal,
            )
        }

        /** The goal this line holds, or null if it holds none. */
        fun String.toGoal(): Goal? {
            val fields = split(SEPARATOR)
            if (fields.first() != GOAL) return null
            require(fields.size >= GOAL_MIN_FIELDS) { "Not a goal" }
            val years = fields[1].takeIf { it.isNotEmpty() }?.split(LIST_SEPARATOR).orEmpty()
            return Goal(
                folders = fields.drop(GOAL_MIN_FIELDS).mapTo(LinkedHashSet(), Uri::decode),
                years = years.mapTo(LinkedHashSet(), String::toInt),
            )
        }

        /** One record; throws [IllegalArgumentException] if it is not one this [VERSION] writes. */
        fun String.toRecord(): Record {
            val fields = split(SEPARATOR)
            require(fields.size == FIELDS) { "Not a record" }
            // A photo of the round may still be undecided.
            val decision = fields[DECISION_FIELD].takeUnless { it == UNDECIDED }?.let(Decision::valueOf)
            val photo = Photo(fields[URI_FIELD].toUri(), fields[DATE_FIELD].toLong(), fields[SIZE_FIELD].toLong())
            return when (fields[KIND_FIELD]) {
                PHOTO -> Record.InRound(photo, decision, takenBack = false, carried = false)
                TAKEN_BACK -> Record.InRound(photo, decision, takenBack = true, carried = false)
                CARRIED -> Record.InRound(photo, decision, takenBack = false, carried = true)
                CARRIED_TAKEN_BACK -> Record.InRound(photo, decision, takenBack = true, carried = true)
                ASKED -> Record.Asked(photo.uri)
                DECIDED -> Record.Kept(photo.uri, Decided(requireNotNull(decision), photo.dateModified, photo.size))
                else -> throw IllegalArgumentException("Unknown record")
            }
        }
    }
}
