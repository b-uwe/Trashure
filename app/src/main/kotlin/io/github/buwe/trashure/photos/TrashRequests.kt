package io.github.buwe.trashure.photos

import android.content.IntentSender
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The bin button on "Runde geschafft". Right before Android's dialog the photos are read again, so only Trash
 * photos still shared and unchanged since sorting are asked for. "Zulassen" ends the round, every decision stays.
 */
class TrashRequests internal constructor(
    private val photoLibrary: PhotoLibrary,
    private val photoTrash: PhotoTrash,
    private val keeper: SortingKeeper,
    private val ioDispatcher: CoroutineDispatcher,
    private val scope: CoroutineScope,
) {
    // Buffered, so a dialog asked for while the screen is rotating is shown once it is back, and only once.
    private val pending = Channel<IntentSender>(Channel.BUFFERED)

    /** Android's dialogs to launch, each exactly once. */
    val dialogs: Flow<IntentSender> = pending.receiveAsFlow()

    private val binnedCount = MutableStateFlow<Int?>(null)

    /**
     * After "Zulassen": how many of the photos asked for really left the library, never 0; null once [binnedShown].
     * A state, not an event, so a hint cut off by turning the phone is shown again.
     */
    val binned: StateFlow<Int?> = binnedCount.asStateFlow()

    private var requestJob: Job? = null

    /**
     * The bin button: asks Android for the photos that would go now; with none left no dialog opens. The round
     * is read only after the fresh list, so every tile tap saved by then counts. A tap in the short time
     * between building the request and Android's dialog showing can no longer change what it asks for.
     */
    fun request() {
        // A second tap before the dialog shows must not open it twice.
        if (requestJob?.isActive == true) return
        requestJob =
            scope.launch {
                val visible = withContext(ioDispatcher) { freshPhotos() }.orEmpty()
                // Waits for a tile tap still being saved; nothing at all while one could not be saved.
                val round = keeper.settledRound()?.takeIf { it.current == null }
                val uris = round?.trashable(visible).orEmpty().map { it.uri }
                if (uris.isEmpty()) return@launch
                // Saved before the dialog opens, as Android may end the app while it is open; not saved, not asked.
                if (!keeper.ask(uris)) return@launch
                pending.send(withContext(ioDispatcher) { photoTrash.request(uris) })
            }
    }

    /** What MediaStore lists right now, or null without a fresh list: then nothing counts as checked. */
    private fun freshPhotos(): List<Photo>? =
        try {
            photoLibrary.photos()
        } catch (_: SecurityException) {
            // Access lost: the next refresh shows "no access".
            null
        } catch (_: PhotoLibraryUnavailableException) {
            null
        }

    /** The hint for [binned] has run its course, timed out or swiped away: it is not shown again. */
    fun binnedShown() {
        binnedCount.value = null
    }

    /**
     * Android's answer, also after the app was ended while the dialog was open: [allowed] ends the round and
     * counts the photos really gone, a refusal leaves "Runde geschafft" as it was. Only an answer counts, never
     * loading; without a fresh list nothing is counted, so no hint claims too much.
     */
    fun result(allowed: Boolean) {
        scope.launch {
            val gone = keeper.answer(allowed)
            if (!allowed) return@launch
            val visible = withContext(ioDispatcher) { freshPhotos() } ?: return@launch
            val stillThere = visible.mapTo(HashSet()) { it.uri }
            val count = gone.count { it !in stillThere }
            if (count > 0) binnedCount.value = count
        }
    }
}
