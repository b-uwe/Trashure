package io.github.buwe.trashure.photos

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
 * Derives the access state from what Android reports plus [AskedStore]. Nothing else is kept,
 * so after process death the next [refresh] restores exactly the same state.
 */
class PhotoAccessViewModel(
    private val photoCountSource: PhotoCountSource,
    private val askedStore: AskedStore,
    private val ioDispatcher: CoroutineDispatcher,
) : ViewModel() {
    private val mutableState = MutableStateFlow<PhotoAccessState>(PhotoAccessState.Checking)
    val state: StateFlow<PhotoAccessState> = mutableState.asStateFlow()

    private var countJob: Job? = null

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
        countJob?.cancel()
        if (granted) {
            // A grant resets the system's denial count; a later revoke (e.g. auto-revoke)
            // starts again at "never refused", so the old rationale must not count towards "Denied".
            askedStore.sawRationale = false
            countJob =
                viewModelScope.launch {
                    val count = withContext(ioDispatcher) { photoCountSource.count() }
                    mutableState.value = PhotoAccessState.Granted(count)
                }
            return
        }
        if (rationale) askedStore.sawRationale = true
        // A dismissed dialog leaves rationale false as well, so only a rationale seen
        // earlier proves that a missing one means "refused twice".
        mutableState.value =
            when {
                rationale -> PhotoAccessState.Refused
                askedStore.sawRationale -> PhotoAccessState.Denied
                askedStore.asked -> PhotoAccessState.Refused
                else -> PhotoAccessState.NotAsked
            }
    }
}
