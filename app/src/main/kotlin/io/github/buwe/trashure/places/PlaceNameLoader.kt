package io.github.buwe.trashure.places

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * The names of the place lists, loaded with [reader] in [scope] only once a screen [need]s them: the lists are big,
 * and most starts of the app show no place they name.
 */
class PlaceNameLoader(
    private val reader: PlaceReader,
    private val scope: CoroutineScope,
) {
    private val mutableNames = MutableStateFlow(PlaceNames { null })

    /** The names once loaded; none before, or while the lists cannot be read. */
    val names: StateFlow<PlaceNames> = mutableNames.asStateFlow()

    private var loading: Job? = null

    /** Loads the names unless loaded or loading; if the lists cannot be read, the next call tries again. */
    fun need() {
        if (loading != null) return
        // Held before it starts, so a failed load that ends at once still clears it for the next call.
        val job =
            scope.launch(start = CoroutineStart.LAZY) {
                val loaded = reader.names()
                if (loaded != null) mutableNames.value = loaded else loading = null
            }
        loading = job
        job.start()
    }
}
