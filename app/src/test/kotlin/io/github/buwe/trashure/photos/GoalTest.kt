package io.github.buwe.trashure.photos

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Promises of PR 9, part 1 (page rev 13): a goal is made of Was (a folder on the phone), "Egal" leaves the
 * question open (promise 2). A goal's round takes every photo of the goal not decided yet (promise 3); a goal
 * with nothing left to decide brings back ten photos in order (B). "Neues Ziel" counts the photos not decided
 * yet (promise 2).
 *
 * Robolectric only provides android.net.Uri here.
 */
@RunWith(AndroidJUnit4::class)
class GoalTest {
    // Ids 0..5: Camera, Camera, WhatsApp, WhatsApp, no folder, Camera; taken 2024, 2023, 2024, 2021, 2024 and
    // the last one in no year the phone could tell.
    private val library =
        listOf(CAMERA, CAMERA, WHATSAPP, WHATSAPP, null, CAMERA)
            .zip(listOf(Y2024, Y2023, Y2024, Y2021, Y2024, null))
            .mapIndexed { id, (folder, year) -> shot(id, folder, year) }

    private fun shot(
        id: Int,
        folder: String?,
        year: Int? = null,
    ) = photo(id).copy(folder = folder, year = year)

    private fun decided(vararg decisions: Pair<Int, Decision>) =
        decisions.associate { (id, decision) ->
            library[id].uri to Decided(decision, library[id].dateModified, library[id].size)
        }

    private fun ids(photos: List<Photo>) = photos.map { library.indexOf(it) }

    // Promise 2: a folder narrows to its photos, "Egal" keeps everything; a photo in no folder only fits "Egal".
    @Test
    fun aGoalTakesThePhotosOfItsFolder() {
        assertEquals(listOf(0, 1, 5), ids(library.filter(Goal(folders = setOf(CAMERA))::matches)))
        assertEquals(library, library.filter(Goal()::matches))
    }

    // PR 10, item 2: several folders together make one goal, its round takes their photos in the library's
    // order, never a photo of a folder not chosen; no folder chosen ("Alle") keeps everything.
    @Test
    fun aGoalOfSeveralFoldersTakesThePhotosOfEach() {
        val chosen = Goal(folders = setOf(WHATSAPP, CAMERA))

        assertEquals(listOf(0, 1, 2, 3, 5), ids(library.filter(chosen::matches)))
        val sorted = decided(0 to Decision.TRASH, 2 to Decision.TREASURE)
        assertEquals(listOf(1, 3, 5), ids(nextRound(library, sorted, chosen).photos))
        assertEquals(listOf(4), ids(library.filterNot(chosen::matches)))
        assertEquals(library, library.filter(Goal(folders = emptySet())::matches))
    }

    // PR 10, item 2: the folder with the most photos still open comes first; a folder all decided goes last but
    // stays to choose; a photo in no folder is no folder of its own.
    @Test
    fun foldersComeInTheOrderOfTheirOpenPhotos() {
        val cameraDone = decided(0 to Decision.TRASH, 1 to Decision.TREASURE, 5 to Decision.TREASURE)

        assertEquals(listOf(CAMERA, WHATSAPP), foldersByOpen(library, emptyMap()))
        assertEquals(listOf(WHATSAPP, CAMERA), foldersByOpen(library, cameraDone))
    }

    // PR 10, item 3: years narrow the goal to photos taken in any of them, together with the folders chosen;
    // no year chosen ("Egal") keeps every year, a photo without a year only fits "Egal".
    @Test
    fun aGoalOfYearsTakesThePhotosOfThoseYearsInItsFolders() {
        assertEquals(listOf(0, 2, 3, 4), ids(library.filter(Goal(years = setOf(Y2024, Y2021))::matches)))
        assertEquals(listOf(0), ids(library.filter(Goal(setOf(CAMERA), setOf(Y2024, Y2021))::matches)))
        assertEquals(listOf(0, 1, 5), ids(library.filter(Goal(folders = setOf(CAMERA), years = emptySet())::matches)))

        val sorted = decided(0 to Decision.TREASURE)
        assertEquals(listOf(2, 4), ids(nextRound(library, sorted, Goal(years = setOf(Y2024))).photos))
    }

    // PR 10, item 3: only years with photos still open stand to choose, newest first, whatever folders are
    // chosen; a year all decided is gone.
    @Test
    fun yearsToChooseAreTheOnesWithOpenPhotosNewestFirst() {
        assertEquals(listOf(Y2024, Y2023, Y2021), yearsByOpen(library, emptyMap()))
        assertEquals(listOf(Y2024, Y2021), yearsByOpen(library, decided(1 to Decision.TRASH)))
    }

    // PR 10, item 3: the years in a goal's name run upward, years without a gap as one run ("2022–2023"), a gap
    // splits them ("2019, 2021–2023"); a year alone is a run of one.
    @Test
    fun yearsMakeRunsUpward() {
        assertEquals(listOf(Y2023..Y2023), yearRuns(setOf(Y2023)))
        assertEquals(listOf(Y2023..Y2024), yearRuns(setOf(Y2024, Y2023)))
        assertEquals(listOf(Y2021..Y2021, Y2023..Y2023), yearRuns(setOf(Y2023, Y2021)))
        assertEquals(listOf(2019..2019, Y2021..Y2024), yearRuns(setOf(Y2024, 2019, Y2021, Y2023, 2022)))
    }

    // Promises 2 and 3: only photos still to decide count; Später is still to decide, an edited Trash photo too.
    @Test
    fun aGoalHoldsOnlyItsPhotosStillToDecide() {
        val edited = library.map { if (it == library[5]) it.copy(size = it.size + 1) else it }
        val sorted = decided(0 to Decision.TRASH, 1 to Decision.LATER, 5 to Decision.TREASURE)

        assertEquals(listOf(edited[1], edited[5]), Goal(folders = setOf(CAMERA)).open(edited, sorted))
    }

    // Promise 3, with many data: the round takes the whole goal, not ten, in the library's order, and
    // Trash of earlier rounds still waits on "Runde geschafft".
    @Test
    fun aGoalsRoundTakesAllItsOpenPhotos() {
        val many = List(MANY) { shot(it, if (it % 2 == 0) CAMERA else WHATSAPP) }
        val trash = mapOf(many[0].uri to Decided(Decision.TRASH, many[0].dateModified, many[0].size))

        val round = nextRound(many, trash, Goal(folders = setOf(CAMERA)))

        assertEquals(many.filterIndexed { i, _ -> i % 2 == 0 }.drop(1), round.photos)
        assertEquals(listOf(many[0]), round.carried)
    }

    // B: a goal done (or a goal without photos) gives way to the ten newest open photos, as without a goal.
    @Test
    fun aGoalWithNothingLeftBringsBackTenInOrder() {
        val many = List(MANY) { shot(it, if (it < 2) CAMERA else WHATSAPP) }
        val done = many.take(2).associate { it.uri to Decided(Decision.TREASURE, it.dateModified, it.size) }

        assertEquals(nextRound(many, done), nextRound(many, done, Goal(folders = setOf(CAMERA))))
        assertEquals(many.drop(2).take(TEN), nextRound(many, done, Goal(folders = setOf(CAMERA))).photos)
    }

    // PR 12, item 2 (UX FINAL): "ab 5 MB" and "ab 10 MB" take a photo of at least 5,000,000 or 10,000,000 bytes,
    // as Android shows sizes; a photo of unknown size (0) fits no size, "Egal" keeps every size.
    @Test
    fun aSizeTakesThePhotosOfAtLeastItsBytes() {
        val sizes = listOf(0L, FIVE_MB - 1, FIVE_MB, TEN_MB - 1, TEN_MB)
        val sized = sizes.mapIndexed { id, size -> photo(id).copy(size = size) }

        assertEquals(sizes.drop(2), sized.filter(Goal(size = GoalSize.FROM_5_MB)::matches).map { it.size })
        assertEquals(sizes.drop(4), sized.filter(Goal(size = GoalSize.FROM_10_MB)::matches).map { it.size })
        assertEquals(sizes, sized.filter(Goal(size = GoalSize.ANY)::matches).map { it.size })
    }

    // PR 12, item 2: a size narrows the folders and years chosen, as the years narrow the folders.
    @Test
    fun aSizeNarrowsTheFoldersAndYearsChosen() {
        val big = setOf(1, 2, 5)
        val sized = library.mapIndexed { id, shot -> shot.copy(size = if (id in big) TEN_MB else TEN_MB - 1) }
        val camera = Goal(folders = setOf(CAMERA), size = GoalSize.FROM_10_MB)

        assertEquals(listOf(1, 5), sized.indices.filter { camera.matches(sized[it]) })
        assertEquals(listOf(1), sized.indices.filter { camera.copy(years = setOf(Y2023)).matches(sized[it]) })
        assertEquals(listOf(2), sized.indices.filter { camera.copy(folders = setOf(WHATSAPP)).matches(sized[it]) })
    }

    private companion object {
        const val FIVE_MB = 5_000_000L
        const val TEN_MB = 10_000_000L
        const val CAMERA = "Camera"
        const val WHATSAPP = "WhatsApp Images"
        const val MANY = 1000
        const val TEN = 10
        const val Y2021 = 2021
        const val Y2023 = 2023
        const val Y2024 = 2024
    }
}
