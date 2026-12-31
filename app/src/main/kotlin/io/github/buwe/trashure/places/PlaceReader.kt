package io.github.buwe.trashure.places

import android.net.Uri
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException

/**
 * Reads where photos were taken, each only once: what [store] knows is never read again. The place lists come from
 * [lists] once, on [dispatcher], as does every read and every save; never on the caller's thread. Every [BATCH]
 * photos the places so far are saved, so after process death only the photos not saved yet are read again. A
 * place that cannot be saved stays known until the app ends and the reading goes on.
 */
class PlaceReader(
    private val locations: PhotoLocations,
    private val store: PhotoPlaceStore,
    lists: () -> PlaceIndex,
    private val dispatcher: CoroutineDispatcher,
) {
    // Kept until loaded once; lists that cannot be read are tried again on the next read.
    private val index by lazy(lists)

    private val mutex = Mutex()
    private val known = HashMap<Uri, Place>()
    private var loaded = false

    /** The places read so far, from [store]. */
    suspend fun known(): Map<Uri, Place> = withContext(dispatcher) { withKnown { HashMap(it) } }

    /**
     * Reads the photos of [uris] not known yet: [PlaceProgress.Reading] "done von total" of those after each
     * photo, from 0, saved after each [BATCH]; then [PlaceProgress.Read] with the places of every one of [uris]; or
     * [PlaceProgress.Failed] if the place lists cannot be read, [PlaceProgress.Refused] if the app may not read
     * locations.
     */
    fun read(uris: List<Uri>): Flow<PlaceProgress> =
        flow {
            val missing = withKnown { places -> uris.filterNot(places::containsKey) }
            var done = 0
            if (missing.isNotEmpty()) emit(PlaceProgress.Reading(done, missing.size))
            for (batch in missing.chunked(BATCH)) {
                val index = indexOrNull() ?: return@flow emit(PlaceProgress.Failed)
                val read =
                    try {
                        batch.associateWith { uri ->
                            placeOf(uri, index).also { emit(PlaceProgress.Reading(++done, missing.size)) }
                        }
                    } catch (_: LocationRefused) {
                        return@flow emit(PlaceProgress.Refused)
                    }
                withKnown { places ->
                    places += read
                    saveQuietly(places)
                }
            }
            emit(PlaceProgress.Read(withKnown { places -> uris.associateWith(places::getValue) }))
        }.flowOn(dispatcher)

    /** Runs [block] on the places known, loaded from [store] the first time, one caller at a time. */
    private suspend fun <T> withKnown(block: (MutableMap<Uri, Place>) -> T): T =
        mutex.withLock {
            if (!loaded) {
                known += store.load()
                loaded = true
            }
            block(known)
        }

    /** Where the photo at [uri] was taken; [Place.NONE] without a location. */
    private suspend fun placeOf(
        uri: Uri,
        index: PlaceIndex,
    ): Place {
        val at = locations.location(uri)
        return if (at == null) Place.NONE else index.placeAt(at)
    }

    /** The names of the place lists, loaded on [dispatcher]; null if the lists cannot be read. */
    suspend fun names(): PlaceNames? = withContext(dispatcher) { indexOrNull() }

    private fun indexOrNull(): PlaceIndex? =
        try {
            index
        } catch (_: IOException) {
            null
        } catch (_: IllegalArgumentException) {
            // Damaged lists.
            null
        }

    private fun saveQuietly(places: Map<Uri, Place>) {
        try {
            store.save(places)
        } catch (_: IOException) {
            // Storage full: the places stay known until the app ends, read again after that.
        }
    }

    companion object {
        const val BATCH = 100
    }
}

/** How far [PlaceReader.read] is. */
sealed interface PlaceProgress {
    data class Reading(
        val done: Int,
        val total: Int,
    ) : PlaceProgress

    data class Read(
        val places: Map<Uri, Place>,
    ) : PlaceProgress

    data object Failed : PlaceProgress

    /** The app may no longer read locations: the places of the batch being read are dropped, earlier ones kept. */
    data object Refused : PlaceProgress
}
