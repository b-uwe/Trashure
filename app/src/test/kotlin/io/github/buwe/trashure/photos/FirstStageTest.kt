package io.github.buwe.trashure.photos

import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * PR 12, item 1 (page of 29.12., Uwe: „ich würde die Grenze bei 300 ziehen und 200 davon abtrennen“): "Erst mal
 * 200" is a round of the first 200 open photos of a large goal; it counts for the goal, the rest waits for the
 * next start, and a restart keeps the stage at 200.
 *
 * Robolectric only provides android.net.Uri here.
 */
@RunWith(AndroidJUnit4::class)
class FirstStageTest {
    // A large goal, Camera, newest first; a few Screenshots beside it that no stage may take.
    private val library = List(LARGE + OTHERS) { photo(it).copy(folder = if (it < LARGE) CAMERA else SCREENSHOTS) }
    private val camera = Goal(folders = setOf(CAMERA))
    private val cameraPhotos = library.take(LARGE)

    @get:Rule
    internal val app = AppOnStores { library }

    private fun onApp(body: suspend AppOnStores.() -> Unit) = runTest(app.dispatcher) { app.body() }

    // Only open photos make up the stage: one decided before is left out, the stage still holds 200.
    @Test
    fun aStageTakesTheFirst200OpenPhotosOfItsGoal() =
        onApp {
            val first = cameraPhotos[0]
            sortingStore.sorting =
                Sorting.EMPTY.copy(
                    decided = mapOf(first.uri to Decided(Decision.TREASURE, first.dateModified, first.size)),
                )
            val vm = opened()
            vm.saved(camera)

            vm.stageStarted()

            assertEquals(cameraPhotos.drop(1).take(STAGE_SIZE), vm.round.value?.photos)
        }

    @Test
    fun aStageCountsForItsGoalAndLeavesTheRestForTheNextStart() =
        onApp {
            val vm = opened()
            vm.saved(camera)
            vm.stageStarted()
            cameraPhotos.take(STAGE_SIZE).forEach { vm.decided(it, Decision.TREASURE) }
            vm.steps.leaveRound()
            settle()

            assertEquals(GoalProgress(done = STAGE_SIZE, total = LARGE), progress(0))
            vm.started()
            assertEquals(cameraPhotos.drop(STAGE_SIZE), vm.round.value?.photos)
        }

    // The 200 live in the saved round, not in the app: ended amid the stage, it goes on with the same 200.
    @Test
    fun aStageGoesOnWithItsPhotosAfterARestart() =
        onApp {
            val vm = opened()
            vm.saved(camera)
            vm.stageStarted()
            vm.decided(cameraPhotos[0], Decision.TRASH)

            val restarted = opened()

            assertEquals(cameraPhotos.take(STAGE_SIZE), restarted.round.value?.photos)
            assertEquals(cameraPhotos[1], restarted.round.value?.current)
        }

    private companion object {
        const val LARGE = 480
        const val OTHERS = 20
        const val CAMERA = "Camera"
        const val SCREENSHOTS = "Screenshots"
    }
}
