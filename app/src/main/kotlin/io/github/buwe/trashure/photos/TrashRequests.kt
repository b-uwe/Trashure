package io.github.buwe.trashure.photos

import android.content.IntentSender
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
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
                val visible = withContext(ioDispatcher) { freshPhotos() }
                // Waits for a tile tap still being saved; nothing at all while one could not be saved.
                val round = keeper.settledRound()?.takeIf { it.current == null }
                val uris = round?.trashable(visible).orEmpty().map { it.uri }
                if (uris.isNotEmpty()) pending.send(withContext(ioDispatcher) { photoTrash.request(uris) })
            }
    }

    /** What MediaStore lists right now; without a fresh list nothing counts as checked, so nothing is asked for. */
    private fun freshPhotos(): List<Photo> =
        try {
            photoLibrary.photos()
        } catch (_: SecurityException) {
            // Access lost: the next refresh shows "no access".
            emptyList()
        } catch (_: PhotoLibraryUnavailableException) {
            emptyList()
        }

    /** Android's answer: [allowed] ends the round, a refusal leaves "Runde geschafft" as it was. */
    fun result(allowed: Boolean) {
        if (allowed) keeper.endRound()
    }
}
