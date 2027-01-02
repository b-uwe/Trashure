package io.github.buwe.trashure.photos

import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.buwe.trashure.places.PlaceKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import java.io.File
import java.io.IOException

/**
 * Promises: what was saved comes back exactly after the app was ended or the phone restarted, Treasure
 * included; an unreadable file means "nothing sorted yet", never a crash.
 *
 * Robolectric provides android.net.Uri and AtomicFile.
 */
@RunWith(AndroidJUnit4::class)
class FileSortingStoreTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val file by lazy { File(folder.root, "sorting") }

    /** A fresh store on the same file, as after a restart. */
    private fun store() = FileSortingStore(file)

    private val sorting =
        Sorting(
            round = Round(photos(3), mapOf(photo(0).uri to Decision.TRASH, photo(1).uri to Decision.TREASURE)),
            decided =
                mapOf(
                    photo(0).uri to decided(0, Decision.TRASH),
                    photo(1).uri to decided(1, Decision.TREASURE),
                    photo(7).uri to decided(7, Decision.LATER),
                ),
        )

    @Test
    fun withoutAFileNothingIsSorted() {
        assertEquals(Sorting.EMPTY, store().load())
    }

    @Test
    fun whatWasSavedComesBackAfterARestart() {
        store().save(sorting)

        assertEquals(sorting, store().load())
    }

    // Between rounds there is no round, after the last tap a finished one: both must come back as they were.
    @Test
    fun noRoundAndAFinishedRoundComeBackAsTheyWere() {
        val between = sorting.copy(round = null)
        store().save(between)
        assertEquals(between, store().load())

        val finished = sorting.copy(round = Round(listOf(photo(0)), mapOf(photo(0).uri to Decision.TRASH)))
        store().save(finished)
        assertEquals(finished, store().load())
    }

    // Promise 19 and the class "many data": a round paused with ✕ stays paused after a restart, with its
    // place and all the Trash carried over from earlier rounds, however much that is.
    @Test
    fun aPausedRoundComesBackPausedAfterARestart() {
        val carried = photos(MANY_CARRIED).drop(PAUSED_ROUND)
        val own = photos(PAUSED_ROUND)
        val paused =
            sorting.copy(
                round =
                    Round(
                        photos = own,
                        decisions =
                            carried.associate { it.uri to Decision.TRASH } +
                                mapOf(own[0].uri to Decision.TRASH, own[1].uri to Decision.TREASURE),
                        carried = carried,
                    ),
                paused = true,
            )
        store().save(paused)

        assertEquals(paused, store().load())
    }

    // PR 9, promises 5 and 3: the goal and its round of the whole goal come back after the app was ended,
    // also with many photos; a folder's name comes back exactly as the phone names it, whatever it contains.
    @Test
    fun aGoalAndItsRoundComeBackAfterARestart() {
        val whole = photos(GOAL_ROUND)
        // PR 10, item 3: Wann alone, and Wann together with Was, comes back just as well. A folder the phone
        // names "" is still one folder, never "Alle".
        val goals =
            listOf(
                Goal(setOf(ODD_FOLDER)),
                Goal(),
                Goal(years = YEARS),
                Goal(setOf(ODD_FOLDER), YEARS),
                Goal(setOf(UNNAMED_FOLDER)),
                Goal(setOf(UNNAMED_FOLDER), YEARS),
                // PR 14, item 1: Wo, at every level, alone and together with Was and Wann.
                Goal(places = setOf(PlaceKey.Country("DE"))),
                Goal(setOf(ODD_FOLDER), YEARS, places = setOf(PlaceKey.Province("DEU-1572"))),
                Goal(places = setOf(PlaceKey.City(2_886_242L))),
                Goal(places = setOf(PlaceKey.Sea(1L))),
                Goal(places = setOf(PlaceKey.NoLocation)),
                // PR 16, item 2 (page rev 1798851256-0da2), 9: several places, of every kind.
                SEVERAL_PLACES,
                // Item 2, 11: an area with the places taken out of it, alone and among other places, each
                // area with its own.
                Goal(
                    places = setOf(PlaceKey.Country("DE")),
                    without = mapOf(PlaceKey.Country("DE") to setOf(PlaceKey.City(2_886_242L))),
                ),
                SEVERAL_PLACES.copy(
                    without =
                        mapOf(
                            PlaceKey.Country("DE") to setOf(PlaceKey.OutsideCities("DEU-1599"), PlaceKey.City(1L)),
                            PlaceKey.Province("DEU-1572") to setOf(PlaceKey.City(2_946_447L)),
                        ),
                ),
            )
        goals.forEach { goal ->
            val saved =
                sorting.copy(
                    round = Round(photos = whole, decisions = mapOf(whole[0].uri to Decision.TRASH), goal = goal),
                    goals = listOf(SavedGoal(goal)),
                    roundGoal = goal,
                    paused = true,
                )
            store().save(saved)

            assertEquals(goal.toString(), saved, store().load())
        }
        // The first place chosen names the goal ("Hamburg und 3 weitere Orte"), so the order comes back too.
        assertEquals(SEVERAL_PLACES.places.toList(), store().load().roundGoal?.places?.toList())
    }

    // PR 10, items 2 and 3 with many data: a goal of many folders, each named as the phone names it, tabs and
    // line breaks included, and of every year since the first digital camera, comes back the same after a
    // restart, for the start and for the paused round.
    @Test
    fun aGoalOfManyFoldersComesBackAfterARestart() {
        val goal =
            Goal(
                folders = setOf(ODD_FOLDER, TAB_FOLDER) + List(MANY_FOLDERS) { "Ordner $it" },
                years = (FIRST_YEAR..LAST_YEAR).reversed().toSet(),
            )
        val whole = photos(PAUSED_ROUND)
        val saved =
            sorting.copy(
                round = Round(photos = whole, decisions = mapOf(whole[0].uri to Decision.TRASH), goal = goal),
                goals = listOf(SavedGoal(goal)),
                roundGoal = goal,
                paused = true,
            )
        store().save(saved)

        assertEquals(saved, store().load())
    }

    // PR 12, item 2: goals of the same folder told apart only by their size come back after a restart, each with
    // its size, the round's goal too; a size lost in the file would leave them the same goal.
    @Test
    fun goalsToldApartByTheirSizeComeBackAfterARestart() {
        val any = Goal(folders = setOf(ODD_FOLDER))
        val big = any.copy(size = GoalSize.FROM_10_MB)
        val saved =
            sorting.copy(
                round = Round(photos = photos(3), decisions = emptyMap(), goal = big),
                goals = listOf(any, any.copy(size = GoalSize.FROM_5_MB), big).map(::SavedGoal),
                roundGoal = big,
            )
        store().save(saved)

        assertEquals(saved, store().load())
    }

    // D before anything was sorted: a goal saved and removed again stays removed after a restart.
    @Test
    fun aGoalRemovedBeforeAnySortingStaysRemovedAfterARestart() {
        store().save(Sorting.EMPTY.copy(goals = listOf(SavedGoal(Goal(folders = setOf(ODD_FOLDER))))))
        store().save(Sorting.EMPTY)

        assertEquals(Sorting.EMPTY, store().load())
    }

    // Process death with photos in a folder: Trash decided before the app was ended still shows on
    // "Runde geschafft" and goes into the delete request afterwards, for the library lists them with their folder.
    @Test
    fun trashInAFolderIsStillBinnedAfterARestart() {
        val inCamera = photos(2).map { it.copy(folder = ODD_FOLDER) }
        val round = Round(photos = inCamera, decisions = mapOf(inCamera[0].uri to Decision.TRASH))
        store().save(sorting.copy(round = round))

        val restored = store().load().round
        assertEquals(listOf(inCamera[0].uri), restored?.trashable(inCamera)?.map { it.uri })
        assertEquals(listOf(inCamera[0].uri), restored?.tilesIn(inCamera)?.map { it.uri })
    }

    // Ended on "Runde geschafft" after a tile tap: the same tiles come back, the tapped one still Später.
    @Test
    fun aTakenBackTileComesBackAfterARestart() {
        val done =
            Round(
                photos = photos(2),
                decisions = mapOf(photo(0).uri to Decision.LATER, photo(1).uri to Decision.TRASH),
                takenBack = setOf(photo(0).uri),
            )
        val tapped = sorting.copy(round = done)
        store().save(tapped)

        assertEquals(tapped, store().load())
    }

    // Promises 10 and 23: Trash of earlier rounds waits on the board; after a restart the same tiles, a
    // carried one taken back still Später.
    @Test
    fun trashOfEarlierRoundsComesBackOnTheBoardAfterARestart() {
        val done =
            Round(
                photos = listOf(photo(2)),
                decisions =
                    mapOf(
                        photo(0).uri to Decision.TRASH,
                        photo(1).uri to Decision.LATER,
                        photo(2).uri to Decision.TRASH,
                    ),
                takenBack = setOf(photo(1).uri),
                carried = listOf(photo(0), photo(1)),
            )
        val withCarried = sorting.copy(round = done)
        store().save(withCarried)

        assertEquals(withCarried, store().load())
    }

    // Promise 12: the photos Android was asked for outlive a restart, so the hint can still count them.
    @Test
    fun thePhotosAskedForComeBackAfterARestart() {
        val asking = sorting.copy(asked = listOf(photo(0).uri, photo(2).uri))
        store().save(asking)

        assertEquals(asking, store().load())
    }

    // Nothing of an earlier state may linger: a photo no longer listed must not come back as decided.
    @Test
    fun aLaterSaveReplacesTheEarlierOne() {
        val later = Sorting(round = null, decided = mapOf(photo(2).uri to decided(2, Decision.LATER)))
        store().save(sorting)
        store().save(later)

        assertEquals(later, store().load())
    }

    @Test
    fun anUnreadableFileMeansNothingSortedNeverACrash() {
        for (content in listOf("", "garbage\n", "\u0000\u0001\u0002")) {
            file.writeText(content)

            assertEquals(content, Sorting.EMPTY, store().load())
        }
    }

    // A file damaged in any one record is not half trusted: a lost Treasure must never pass as "undecided".
    @Test
    fun aDamagedRecordMeansNothingSorted() {
        store().save(sorting)
        val valid = file.readLines()
        val uri = photo(4).uri
        val damaged =
            listOf(
                "decided\t$uri\tTRASH\t1",
                "decided\t$uri\t-\t1\t2",
                "decided\t$uri\tMAYBE\t1\t2",
                "decided\t$uri\tTRASH\tsoon\t2",
                "kept\t$uri\tTRASH\t1\t2",
                "goal-done\t$uri",
                "photo\t$uri\t-\t1\t2\t20x3\tCamera",
                "photo\t$uri\t-\t1\t2\t2023\tCamera\tmore",
            )
        for (line in damaged) {
            file.writeText((valid + line).joinToString("\n"))

            assertEquals(line, Sorting.EMPTY, store().load())
        }
    }

    // PR 10, item 3: a damaged goal line is not half trusted either: a lost year must never widen the goal.
    @Test
    fun aDamagedGoalMeansNothingSorted() {
        store().save(sorting.copy(goals = listOf(SavedGoal(Goal(setOf(ODD_FOLDER), YEARS)))))
        val valid = file.readLines()
        val goalLine = valid.indexOfFirst { it.startsWith("goal\t") }
        // No field for the years at all, a year that is none, a year list with a gap: each is damage, not "Egal".
        for (line in listOf("goal", "goal\t20x3\tCamera", "goal\t2023,\tCamera")) {
            file.writeText(valid.toMutableList().apply { set(goalLine, line) }.joinToString("\n"))

            assertEquals(line, Sorting.EMPTY, store().load())
        }
    }

    // PR 16, item 2 (page rev 1798851256-0da2), 17: damaged places taken out of a goal are not half trusted either:
    // one lost must never widen the goal to photos of a place taken out.
    @Test
    fun aDamagedPlaceTakenOutMeansNothingSorted() {
        val germany = PlaceKey.Country("DE")
        val goal = Goal(places = setOf(germany), without = mapOf(germany to setOf(PlaceKey.City(1L))))
        store().save(sorting.copy(goals = listOf(SavedGoal(goal))))
        val valid = file.readLines()
        val goalLine = valid.indexOfFirst { it.startsWith("goal\t") }
        for (field in listOf("C:DE>", "C:DE", "x>S:1", ">S:1", "C:DE>S:1,", ";;", "C:DE>S:1;C:DE>S:2")) {
            val line = valid[goalLine].split("\t").toMutableList().apply { set(4, field) }.joinToString("\t")
            file.writeText(valid.toMutableList().apply { set(goalLine, line) }.joinToString("\n"))

            assertEquals(field, Sorting.EMPTY, store().load())
        }
    }

    // PR 11, item 2a: a damaged count of a goal is not half trusted either: it is no "0 von …".
    @Test
    fun aDamagedGoalCountMeansNothingSorted() {
        store().save(sorting.copy(goals = listOf(SavedGoal(Goal(setOf(ODD_FOLDER)), setOf(photo(0).uri)))))
        val valid = file.readLines()
        val doneLine = valid.indexOfFirst { it.startsWith("goal-done\t") }
        file.writeText(valid.toMutableList().apply { set(doneLine, valid[doneLine] + "\tx") }.joinToString("\n"))

        assertEquals(Sorting.EMPTY, store().load())
    }

    // PR 11, item 2a: a damaged goal tapped in the head is not trusted: none at -1 or beyond the one goal there is
    // (only without any goal 0 is the start), no crash at the start.
    @Test
    fun aDamagedChosenGoalMeansNothingSorted() {
        store().save(sorting.copy(goals = listOf(SavedGoal(Goal(setOf(ODD_FOLDER))))))
        val body = file.readLines().drop(1)
        for (head in listOf("-1", "x", "1")) {
            file.writeText((listOf(head) + body).joinToString("\n"))

            assertEquals(head, Sorting.EMPTY, store().load())
        }
    }

    // PR 11, slice D: a counted photo without a decision of its own can only come from a damaged file: it is not
    // trusted, nothing sorted instead of a crash wherever the goal shows its progress.
    @Test
    fun aCountedPhotoWithoutADecisionMeansNothingSorted() {
        store().save(sorting.copy(goals = listOf(SavedGoal(Goal(setOf(ODD_FOLDER)), done = setOf(photo(9).uri)))))

        assertEquals(Sorting.EMPTY, store().load())
    }

    // PR 11, items 1 and 2a after a process death: every goal comes back in its place with its own count, the
    // goal tapped and the goal of the last round too (it decides whether "Ziel geschafft!" shows); a counted
    // photo the bin already took (no longer in the round, no longer listed) stays counted.
    @Test
    fun theGoalsAndTheirProgressComeBackAfterARestart() {
        val counted = setOf(photo(0).uri, photo(BINNED).uri)
        val odd = Goal(setOf(ODD_FOLDER), YEARS)
        val tab = Goal(setOf(TAB_FOLDER, UNNAMED_FOLDER))
        val goals =
            listOf(SavedGoal(odd, counted), SavedGoal(Goal()), SavedGoal(tab, setOf(photo(1).uri)))
        val binned = sorting.decided + (photo(BINNED).uri to decided(BINNED, Decision.TRASH))
        for (chosen in goals.indices) {
            val saved = sorting.copy(decided = binned, goals = goals, chosen = chosen, roundGoal = goals[chosen].goal)
            store().save(saved)

            assertEquals(saved, store().load())
        }
        val all = photos(MANY_CARRIED).associate { it.uri to Decided(Decision.TREASURE, it.dateModified, it.size) }
        val many = sorting.copy(decided = all, goals = listOf(SavedGoal(Goal(), all.keys)))
        store().save(many)
        assertEquals(many, store().load())
    }

    // PR 11, item 1: a round's photos come back with their folder and year, so a decision after a restart still
    // counts for the goal; no folder, an unnamed one, any odd name and no year each stay what they were.
    @Test
    fun aRoundsPhotosComeBackWithTheirFolderAndYear() {
        val folders = listOf(null, UNNAMED_FOLDER, TAB_FOLDER, ODD_FOLDER)
        val shown = folders.mapIndexed { i, folder -> photo(i).copy(folder = folder, year = YEARS.first()) }
        val round = Round(shown + photo(folders.size), mapOf(photo(0).uri to Decision.TRASH))
        val saved = sorting.copy(round = round)
        store().save(saved)

        assertEquals(saved, store().load())
    }

    // A save that cannot be written (e.g. storage full) must not crash the app, nor damage the last saved state.
    @Test
    fun aFailedSaveIsReportedAndKeepsTheLastSavedState() {
        store().save(sorting)
        try {
            check(folder.root.setWritable(false))
            // Reported, so the app can say "storage full" instead of acting as if it were saved.
            assertThrows(IOException::class.java) { store().save(Sorting.EMPTY) }
        } finally {
            folder.root.setWritable(true)
        }

        assertEquals(sorting, store().load())
    }

    private companion object {
        /** Several places, in the order chosen: neither sorted nor grouped by kind. */
        val SEVERAL_PLACES =
            Goal(
                places =
                    linkedSetOf(
                        PlaceKey.City(2_886_242L),
                        PlaceKey.Sea(1L),
                        PlaceKey.Country("DE"),
                        PlaceKey.NoLocation,
                        PlaceKey.OutsideCities("DEU-1572"),
                        PlaceKey.Province("DEU-1572"),
                    ),
            )

        /** Far more Trash carried over than one round holds. */
        const val MANY_CARRIED = 310
        const val PAUSED_ROUND = 10
        const val GOAL_ROUND = 1000
        const val ODD_FOLDER = "Urlaub, Rom; 50% \"best\"\n2. Teil | ü"
        const val TAB_FOLDER = "Reise\tFotos"
        const val UNNAMED_FOLDER = ""
        const val MANY_FOLDERS = 40
        const val FIRST_YEAR = 1975
        const val LAST_YEAR = 2026
        const val BINNED = 99
        val YEARS = setOf(2023, 2019)
    }

    private fun decided(
        id: Int,
        decision: Decision,
    ) = Decided(decision, photo(id).dateModified, photo(id).size)
}
