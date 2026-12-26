package io.github.buwe.trashure.photos

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Derives the access state from what Android reports plus [AskedStore], so after process death the
 * next [refresh] restores exactly the same state. The running [round] and every decision live in
 * [sortingStore], so they survive the app being swiped away, force-stopped or the phone restarted.
 */
class PhotoAccessViewModel(
    private val photoLibrary: PhotoLibrary,
    private val askedStore: AskedStore,
    private val ioDispatcher: CoroutineDispatcher,
    sortingStore: SortingStore,
) : ViewModel() {
    private val mutableState = MutableStateFlow<PhotoAccessState>(PhotoAccessState.Checking)
    val state: StateFlow<PhotoAccessState> = mutableState.asStateFlow()

    private val keeper = SortingKeeper(sortingStore, ioDispatcher, viewModelScope)

    /**
     * The running round, or null while the start screen is shown. Kept apart from the access state:
     * the refresh on every return to the app only reconciles it with the photos still visible.
     */
    val round: StateFlow<Round?> = keeper.round

    /** True while the last step could not be saved: it does not count until [retrySave] saves it. */
    val storageFull: StateFlow<Boolean> = keeper.storageFull

    private var loadJob: Job? = null

    fun onRequestStarted() {
        askedStore.asked = true
    }

    fun onPermissionResult(
        granted: Boolean,
        rationale: Boolean,
    ) = refresh(granted, rationale)

    /** Call whenever the app comes to the foreground: the user may have changed access meanwhile. */
    fun refresh(
        granted: Boolean,
        rationale: Boolean,
    ) {
        if (granted) {
            // A grant resets the system's denial count; a later revoke (e.g. auto-revoke)
            // starts again at "never refused", so the old rationale must not count towards "Denied".
            askedStore.sawRationale = false
            load()
            return
        }
        loadJob?.cancel()
        mutableState.value = notGranted(rationale)
    }

    /** Reads the photos again after [PhotoAccessState.LoadFailed]. */
    fun retry() = load()

    private fun load() {
        loadJob?.cancel()
        val shown = mutableState.value as? PhotoAccessState.Granted
        // A list on screen stays while reading again, so no indicator flashes over the start screen or a round.
        if (shown == null) mutableState.value = PhotoAccessState.Loading
        loadJob =
            viewModelScope.launch {
                mutableState.value =
                    try {
                        val photos = withContext(ioDispatcher) { photoLibrary.photos() }
                        // Before the list shows: a photo deleted or deselected meanwhile leaves the round.
                        keeper.change { it.copy(round = it.round?.continuedWith(photos)) }.join()
                        PhotoAccessState.Granted(photos)
                    } catch (_: SecurityException) {
                        // Revoked while loading: show the "no access" screen; the next refresh corrects it.
                        notGranted(rationale = false)
                    } catch (_: PhotoLibraryUnavailableException) {
                        // Access is still there, so a list already on screen (and its round) stays.
                        shown ?: PhotoAccessState.LoadFailed
                    }
            }
    }

    /** Starts the first round; without access or without photos there is nothing to sort. */
    fun startRound() {
        val photos = (state.value as? PhotoAccessState.Granted)?.photos.orEmpty()
        if (photos.isNotEmpty()) keeper.change { it.copy(round = firstRound(photos)) }
    }

    /** Records [decision] for the photo [shown]; without a running round there is nothing to decide. */
    fun decide(
        shown: Uri,
        decision: Decision,
    ) {
        keeper.change { it.decide(shown, decision) }
    }

    /** Back to the start screen; the decisions of the round stay. */
    fun leaveRound() {
        keeper.change { it.copy(round = null) }
    }

    /** "Nochmal versuchen": saves the step that failed. */
    fun retrySave() {
        keeper.retry()
    }

    private fun notGranted(rationale: Boolean): PhotoAccessState {
        // Without access the round's photos are gone; a new grant starts again at the start screen.
        // The decisions stay.
        keeper.change { it.copy(round = null) }
        if (rationale) askedStore.sawRationale = true
        // A dismissed dialog leaves rationale false as well, so only a rationale seen
        // earlier proves that a missing one means "refused twice".
        return when {
            rationale -> PhotoAccessState.Refused
            askedStore.sawRationale -> PhotoAccessState.Denied
            askedStore.asked -> PhotoAccessState.Refused
            else -> PhotoAccessState.NotAsked
        }
    }
}
