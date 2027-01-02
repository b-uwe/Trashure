package io.github.buwe.trashure.photos

import android.net.Uri
import android.util.AtomicFile
import androidx.core.net.toUri
import io.github.buwe.trashure.places.PlaceKey
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

/**
 * Keeps the [Sorting] in one private file of the app; allowBackup="false" and the data extraction rules keep it
 * on the device. [AtomicFile] replaces the file as a whole, so an app ended while writing leaves the last state.
 *
 * Format: the first line is [Sorting.chosen]. Each goal follows in its order as a
 * [GOAL] line: after a tab the name of its [GoalSize], then its years joined by
 * [LIST_SEPARATOR], empty for "Egal", then the [PlaceKey.text] of its places joined by [LIST_SEPARATOR], empty
 * for "Egal", then per place with places taken out of it its text, [OWNER_SEPARATOR] and theirs joined by
 * [LIST_SEPARATOR], these joined by [ENTRY_SEPARATOR], then one field per folder, none for "Alle", each
 * name percent-encoded so
 * any name, even an empty one, keeps its tabs and line breaks; below it one "[GOAL_DONE] uri" line per photo
 * counted for it. The goal of the last round, if any, follows as a line of the same form led by [ROUND_GOAL]. A
 * [ROUND] line ([PAUSED] once paused) follows if a round is in progress, then the goal it was started for, if any,
 * as a [GOAL] line, then one [PHOTO] record per photo of the round ([TAKEN_BACK] for one taken back on
 * "Runde geschafft"), one
 * [CARRIED] record per Trash photo carried over from earlier rounds ([CARRIED_TAKEN_BACK] once taken back), one
 * [ASKED] record per photo of an open bin dialog and one [DECIDED] record per decision, each
 * "kind uri decision date size", separated by tabs; an [ASKED] record holds placeholders for decision, date and
 * size, read back as none. A photo of the round adds its year ([NO_YEAR] if unknown) and, unless it lies in none,
 * its folder percent-encoded as a goal's.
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
            // Damaged or cut off: not guessed at, nothing sorted.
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
        const val GOAL = "goal"
        const val LIST_SEPARATOR = ","
        const val OWNER_SEPARATOR = ">"
        const val ENTRY_SEPARATOR = ";"
        const val GOAL_MIN_FIELDS = 5
        const val GOAL_PLACE_FIELD = 3
        const val GOAL_WITHOUT_FIELD = 4
        const val GOAL_DONE_FIELDS = 2
        const val ROUND_GOAL = "round-goal"
        const val ROUND = "round"
        const val PAUSED = "paused-round"
        const val PHOTO = "photo"
        const val TAKEN_BACK = "taken-back"
        const val CARRIED = "carried"
        const val CARRIED_TAKEN_BACK = "carried-taken-back"
        const val DECIDED = "decided"
        const val ASKED = "asked"
        const val GOAL_DONE = "goal-done"
        const val UNDECIDED = "-"
        const val NO_YEAR = "-"
        const val SEPARATOR = "\t"
        const val FIELDS = 5
        const val KIND_FIELD = 0
        const val URI_FIELD = 1
        const val DECISION_FIELD = 2
        const val DATE_FIELD = 3
        const val SIZE_FIELD = 4
        const val YEAR_FIELD = 5
        const val FOLDER_FIELD = 6

        /** Each kind of record of a photo of the round: whether it was taken back, whether it was carried. */
        val IN_ROUND =
            mapOf(
                PHOTO to (false to false),
                TAKEN_BACK to (true to false),
                CARRIED to (false to true),
                CARRIED_TAKEN_BACK to (true to true),
            )

        fun format(sorting: Sorting): String =
            buildList {
                add(sorting.chosen.toString())
                sorting.goals.forEach { saved ->
                    add(saved.goal.toLine())
                    saved.done.forEach { add(listOf(GOAL_DONE, it).joinToString(SEPARATOR)) }
                }
                sorting.roundGoal?.let { add(it.toLine(ROUND_GOAL)) }
                sorting.round?.let { round ->
                    add(if (sorting.paused) PAUSED else ROUND)
                    round.goal?.let { add(it.toLine()) }
                    round.carried.forEach {
                        val kind = if (it.uri in round.takenBack) CARRIED_TAKEN_BACK else CARRIED
                        add(roundRecord(kind, it, round.decisions[it.uri]))
                    }
                    round.photos.forEach {
                        val kind = if (it.uri in round.takenBack) TAKEN_BACK else PHOTO
                        add(roundRecord(kind, it, round.decisions[it.uri]))
                    }
                }
                sorting.asked.forEach { add(record(ASKED, Photo(it, 0, 0), null)) }
                sorting.decided.forEach { (uri, decided) ->
                    add(record(DECIDED, Photo(uri, decided.dateModified, decided.size), decided.decision))
                }
            }.joinToString("\n")

        /** The line [toGoal] reads back as this goal, led by [kind]. */
        fun Goal.toLine(kind: String = GOAL): String =
            (
                listOf(
                    kind,
                    size.name,
                    years.joinToString(LIST_SEPARATOR),
                    places.joinToString(LIST_SEPARATOR, transform = PlaceKey::text),
                    without.entries.joinToString(ENTRY_SEPARATOR) { (place, out) ->
                        place.text + OWNER_SEPARATOR + out.joinToString(LIST_SEPARATOR, transform = PlaceKey::text)
                    },
                ) + folders.map(Uri::encode)
            )
                .joinToString(SEPARATOR)

        /** A photo of the round: its [record], then its year and folder, so a goal still knows it after a restart. */
        fun roundRecord(
            kind: String,
            photo: Photo,
            decision: Decision?,
        ): String {
            val year = if (photo.year == null) NO_YEAR else photo.year.toString()
            val folder = if (photo.folder == null) emptyList() else listOf(Uri.encode(photo.folder))
            return (listOf(record(kind, photo, decision), year) + folder).joinToString(SEPARATOR)
        }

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

        /** The sorting in [lines]; throws [IllegalArgumentException] unless they are a whole file of this format. */
        fun parse(lines: List<String>): Sorting {
            val chosen = lines.first().toInt()
            val (goals, afterGoals) = takeGoals(lines.drop(1))
            // A damaged file must not choose a goal it does not hold: it counts as nothing sorted.
            require(chosen in 0 until maxOf(goals.size, 1)) { "No goal chosen" }
            val lastRoundGoal = afterGoals.firstOrNull()?.toGoal(ROUND_GOAL)
            val body = afterGoals.drop(if (lastRoundGoal == null) 0 else 1)
            val paused = body.firstOrNull() == PAUSED
            val hasRound = paused || body.firstOrNull() == ROUND
            val afterRound = body.drop(if (hasRound) 1 else 0)
            // Only a round's goal can stand here: the goals for the next rounds came before the round.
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
            val decided = records.filterIsInstance<Record.Kept>().associate { it.uri to it.decided }
            // A damaged file must not count a photo it holds no decision for: it counts as nothing sorted.
            require(goals.all { decided.keys.containsAll(it.done) }) { "Counted photo not kept" }
            return Sorting(
                round = round.takeIf { hasRound },
                decided = decided,
                // A file from before the bin dialog was kept has no such record: nothing asked.
                asked = records.filterIsInstance<Record.Asked>().map { it.uri },
                paused = paused,
                goals = goals,
                chosen = chosen,
                roundGoal = lastRoundGoal,
            )
        }

        /** The goals leading [lines], each with the photos counted for it, and the lines after them. */
        fun takeGoals(lines: List<String>): Pair<List<SavedGoal>, List<String>> {
            val goals = mutableListOf<SavedGoal>()
            var rest = lines
            while (true) {
                if (rest.firstOrNull()?.substringBefore(SEPARATOR) != GOAL) break
                val done = rest.drop(1).takeWhile { it.substringBefore(SEPARATOR) == GOAL_DONE }
                val goal = rest.first().split(SEPARATOR).toGoal()
                goals += SavedGoal(goal, done.mapTo(HashSet()) { it.toGoalDone() })
                rest = rest.drop(1 + done.size)
            }
            return goals to rest
        }

        /** The photo of a "[GOAL_DONE] uri" line. */
        fun String.toGoalDone(): Uri {
            val fields = split(SEPARATOR)
            require(fields.size == GOAL_DONE_FIELDS) { "Not a counted photo" }
            return fields[URI_FIELD].toUri()
        }

        /** The goal this line led by [kind] holds, or null if it holds none. */
        fun String.toGoal(kind: String = GOAL): Goal? {
            val fields = split(SEPARATOR)
            return if (fields.first() == kind) fields.toGoal() else null
        }

        /** The goal these fields of a goal line hold, its kind first. */
        fun List<String>.toGoal(): Goal {
            require(size >= GOAL_MIN_FIELDS) { "Not a goal" }

            // The items of a list field toLine joins; none in an empty one.
            fun String.items(separator: String = LIST_SEPARATOR): List<String> =
                if (isEmpty()) emptyList() else split(separator)
            val entries = this[GOAL_WITHOUT_FIELD].items(ENTRY_SEPARATOR)
            val without =
                entries.associate { entry ->
                    // toLine writes a place only with places taken out of it, and each place once.
                    val (place, out) = entry.split(OWNER_SEPARATOR).also { require(it.size == 2) { "Not a place" } }
                    require(out.isNotEmpty()) { "Nothing taken out" }
                    PlaceKey.of(place) to out.items().mapTo(LinkedHashSet(), PlaceKey::of)
                }
            require(without.size == entries.size) { "Place twice" }
            return Goal(
                folders = drop(GOAL_MIN_FIELDS).mapTo(LinkedHashSet(), Uri::decode),
                years = this[2].items().mapTo(LinkedHashSet(), String::toInt),
                size = GoalSize.valueOf(this[1]),
                places = this[GOAL_PLACE_FIELD].items().mapTo(LinkedHashSet(), PlaceKey::of),
                without = without,
            )
        }

        /** One record; throws [IllegalArgumentException] if it is not one this store writes. */
        fun String.toRecord(): Record {
            val fields = split(SEPARATOR)
            val inRound = IN_ROUND[fields[KIND_FIELD]]
            // A photo of the round adds its year and maybe a folder; every other record has exactly FIELDS.
            val sizes = if (inRound == null) FIELDS..FIELDS else YEAR_FIELD + 1..FOLDER_FIELD + 1
            require(fields.size in sizes) { "Not a record" }
            // A photo of the round may still be undecided.
            val decision = fields[DECISION_FIELD].takeUnless { it == UNDECIDED }?.let(Decision::valueOf)
            val photo = Photo(fields[URI_FIELD].toUri(), fields[DATE_FIELD].toLong(), fields[SIZE_FIELD].toLong())
            if (inRound != null) {
                val (takenBack, carried) = inRound
                val placed =
                    photo.copy(
                        folder = fields.getOrNull(FOLDER_FIELD)?.let(Uri::decode),
                        year = fields[YEAR_FIELD].takeUnless { it == NO_YEAR }?.toInt(),
                    )
                return Record.InRound(placed, decision, takenBack, carried)
            }
            return when (fields[KIND_FIELD]) {
                ASKED -> Record.Asked(photo.uri)
                DECIDED -> Record.Kept(photo.uri, Decided(requireNotNull(decision), photo.dateModified, photo.size))
                else -> throw IllegalArgumentException("Unknown record")
            }
        }
    }
}
