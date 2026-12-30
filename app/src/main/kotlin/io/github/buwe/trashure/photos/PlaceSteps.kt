package io.github.buwe.trashure.photos

import io.github.buwe.trashure.places.PlaceProgress
import io.github.buwe.trashure.places.PlaceReader
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * "Wo?": reads with [reader] the places of the photos [shown], in [scope]. Once read, [reload] shows the photos
 * again with their places, and only when its job ends the places can be chosen.
 */
class PlaceSteps(
    private val reader: PlaceReader,
    private val scope: CoroutineScope,
    private val shown: () -> List<Photo>,
    private val reload: () -> Job,
) {
    private val mutableChoice = MutableStateFlow<PlaceChoice>(PlaceChoice.Idle)

    /** What "Wo?" shows. */
    val choice: StateFlow<PlaceChoice> = mutableChoice.asStateFlow()

    private var job: Job? = null

    /**
     * Android's answer after "Ort wählen …": [granted] reads the places of the photos not read yet; else
     * [PlaceChoice.NoPermission] once Android shows no [rationale], so no longer asks, otherwise [PlaceChoice.Idle].
     */
    fun answer(
        granted: Boolean,
        rationale: Boolean,
    ) {
        when {
            granted -> read()
            rationale -> mutableChoice.value = PlaceChoice.Idle
            else -> mutableChoice.value = PlaceChoice.NoPermission
        }
    }

    /**
     * Reads the places of the photos shown. Without the permission "Wo?" is back where it was: the next tap asks
     * again.
     */
    fun read() {
        job?.cancel()
        val uris = shown().map { it.uri }
        job =
            scope.launch {
                reader.read(uris).collect { progress ->
                    mutableChoice.value =
                        when (progress) {
                            is PlaceProgress.Reading -> PlaceChoice.Reading(progress.done, progress.total)
                            is PlaceProgress.Read -> {
                                reload().join()
                                PlaceChoice.Ready
                            }
                            is PlaceProgress.Failed -> PlaceChoice.Failed
                            // PlaceProgress.Refused. An else, since an exhaustive when leaves a compiler branch
                            // no test can reach, and Kover is only spared that in Composables.
                            else -> PlaceChoice.Idle
                        }
                }
            }
    }

    /** Leaving "Wo?", with a place or without; a reading under way stops, what it saved stays. */
    fun leave() {
        job?.cancel()
        mutableChoice.value = PlaceChoice.Idle
    }
}
