package io.github.buwe.trashure.photos

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.buwe.trashure.places.Place
import io.github.buwe.trashure.places.PlaceNameLoader
import io.github.buwe.trashure.places.PlaceReader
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
    photoTrash: PhotoTrash,
    private val placeReader: PlaceReader,
) : ViewModel() {
    private val mutableState = MutableStateFlow<PhotoAccessState>(PhotoAccessState.Checking)
    val state: StateFlow<PhotoAccessState> = mutableState.asStateFlow()

    private val keeper = SortingKeeper(sortingStore, ioDispatcher, viewModelScope)

    /**
     * The running round, or null while the start screen is shown. Kept apart from the access state:
     * the refresh on every return to the app only reconciles it with the photos still visible.
     */
    val round: StateFlow<Round?> = keeper.round

    /** The round paused with ✕, or null: the start screen then offers to go on where it stopped. */
    val paused: StateFlow<Round?> = keeper.paused

    /** Every decision so far: the start screen counts the photos still open from it. */
    val decided: StateFlow<Map<Uri, Decided>> = keeper.decided

    /** "Meine Ziele" in their order, each with the photos counted for it. */
    val savedGoals: StateFlow<List<SavedGoal>> = keeper.savedGoals

    /** The index of the goal tapped last: the next round follows it while it holds photos still open. */
    val chosen: StateFlow<Int> = keeper.chosen

    /** The goal of the round started or continued last, or null: only it may be cheered with "Ziel geschafft!". */
    val roundGoal: StateFlow<Goal?> = keeper.roundGoal

    /** True while the last step could not be saved: it does not count until [retrySave] saves it. */
    val storageFull: StateFlow<Boolean> = keeper.storageFull

    /** The bin button on "Runde geschafft" and Android's answer to its dialog. */
    val trash = TrashRequests(photoLibrary, photoTrash, keeper, ioDispatcher, viewModelScope)

    /** The steps inside a round; a new round starts from the photos shown right now. */
    val steps = RoundSteps(keeper, ::shownPhotos)

    /** Making, choosing and removing goals; they count from the photos shown right now. */
    val goals = GoalSteps(keeper, ::shownPhotos)

    private var loadJob: Job? = null

    private val placeSteps = PlaceSteps(placeReader, viewModelScope, ::shownPhotos, ::load)

    /** What "Wo?" shows; the photos of [PhotoAccessState.Granted] carry every place read so far. */
    val places: StateFlow<PlaceChoice> = placeSteps.choice

    /** The names of the places, loaded once a screen shows one of them. */
    val placeNames = PlaceNameLoader(placeReader, viewModelScope)

    private fun shownPhotos(): List<Photo> = (state.value as? PhotoAccessState.Granted)?.photos.orEmpty()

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
        // Without access to the photos no place could be read: each would be taken for one without a location.
        leavePlaces()
        // Without access the round's photos are gone; a new grant starts again at the start screen.
        keeper.endRound()
        mutableState.value = askedStore.notGrantedState(rationale)
    }

    /** Reads the photos again after [PhotoAccessState.LoadFailed]. */
    fun retry() {
        load()
    }

    /** Reads the photos, each with the place read for it so far; the job ends once they are shown. */
    private fun load(): Job {
        loadJob?.cancel()
        val shown = mutableState.value as? PhotoAccessState.Granted
        // A list on screen stays while reading again, so no indicator flashes over the start screen or a round.
        if (shown == null) mutableState.value = PhotoAccessState.Loading
        return viewModelScope
            .launch {
                mutableState.value =
                    try {
                        val photos = withContext(ioDispatcher) { photoLibrary.photos().locatedBy(placeReader.known()) }
                        // Before the list shows: a photo deleted or deselected meanwhile leaves the round.
                        keeper.change { it.continuedWith(photos) }.join()
                        PhotoAccessState.Granted(photos)
                    } catch (_: SecurityException) {
                        // Revoked while loading: show the "no access" screen; the next refresh corrects it.
                        keeper.endRound()
                        askedStore.notGrantedState(rationale = false)
                    } catch (_: PhotoLibraryUnavailableException) {
                        // Access is still there, so a list already on screen (and its round) stays.
                        shown ?: PhotoAccessState.LoadFailed
                    }
            }.also { loadJob = it }
    }

    /**
     * Android's answer after "Ort wählen …": [granted] reads the places of the photos not read yet; else
     * [PlaceChoice.NoPermission] once Android shows no [rationale], so no longer asks, otherwise [PlaceChoice.Idle].
     */
    fun onLocationResult(
        granted: Boolean,
        rationale: Boolean,
    ) = placeSteps.answer(granted, rationale)

    /** "Nochmal versuchen" after [PlaceChoice.Failed]. */
    fun retryPlaces() = placeSteps.read()

    /** Leaving "Wo?", with a place or without; a reading under way stops, what it saved stays. */
    fun leavePlaces() = placeSteps.leave()

    /** "Nochmal versuchen": saves the step that failed. */
    fun retrySave() {
        keeper.retry()
    }
}

/** Every photo with its place out of [places]; null for one not read yet. */
private fun List<Photo>.locatedBy(places: Map<Uri, Place>): List<Photo> = map { it.copy(place = places[it.uri]) }

/** The screen without access, from Android's [rationale] and what this store remembers of earlier answers. */
private fun AskedStore.notGrantedState(rationale: Boolean): PhotoAccessState {
    if (rationale) sawRationale = true
    // A dismissed dialog leaves rationale false as well, so only a rationale seen
    // earlier proves that a missing one means "refused twice".
    return when {
        rationale -> PhotoAccessState.Refused
        sawRationale -> PhotoAccessState.Denied
        asked -> PhotoAccessState.Refused
        else -> PhotoAccessState.NotAsked
    }
}
