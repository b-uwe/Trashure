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
    // Ids 0..5: Camera, Camera, WhatsApp, WhatsApp, no folder, Camera.
    private val library = listOf(CAMERA, CAMERA, WHATSAPP, WHATSAPP, null, CAMERA).mapIndexed(::shot)

    private fun shot(
        id: Int,
        folder: String?,
    ) = photo(id).copy(folder = folder)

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

    private companion object {
        const val CAMERA = "Camera"
        const val WHATSAPP = "WhatsApp Images"
        const val MANY = 1000
        const val TEN = 10
    }
}
