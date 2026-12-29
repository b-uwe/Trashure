package io.github.buwe.trashure.photos

import android.net.Uri
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException

/**
 * Applies every change of the [Sorting] one after the other, saves it to [store] first and only then shows it:
 * every [round] on screen is already on the device, and a step that could not be saved never looks done.
 * Changes run in [scope], apart from any caller's job, so cancelling a caller never cuts a change short.
 */
internal class SortingKeeper(
    private val store: SortingStore,
    private val ioDispatcher: CoroutineDispatcher,
    private val scope: CoroutineScope,
) {
    private val mutableRound = MutableStateFlow<Round?>(null)

    /** The round as last saved, or null between rounds and while it is paused. */
    val round: StateFlow<Round?> = mutableRound.asStateFlow()

    private val mutablePaused = MutableStateFlow<Round?>(null)

    /** The round paused with ✕ as last saved, or null while none is paused. */
    val paused: StateFlow<Round?> = mutablePaused.asStateFlow()

    private val mutableDecided = MutableStateFlow<Map<Uri, Decided>>(emptyMap())

    /** Every decision as last saved, empty until the store is read: what the next round leaves out. */
    val decided: StateFlow<Map<Uri, Decided>> = mutableDecided.asStateFlow()

    private val mutableGoal = MutableStateFlow<Goal?>(null)

    /** The goal as last saved, or null while there is none. */
    val goal: StateFlow<Goal?> = mutableGoal.asStateFlow()

    private val mutableGoalDone = MutableStateFlow<Set<Uri>>(emptySet())

    /** The goal's photos decided since it was saved, as [Sorting.goalDone]. */
    val goalDone: StateFlow<Set<Uri>> = mutableGoalDone.asStateFlow()

    private val mutableGoalCheered = MutableStateFlow(false)

    /** Whether "Ziel geschafft!" had its turn, as [Sorting.goalCheered]. */
    val goalCheered: StateFlow<Boolean> = mutableGoalCheered.asStateFlow()

    private val mutableStorageFull = MutableStateFlow(false)

    /** True while the last change could not be saved: it does not count until [retry] saves it. */
    val storageFull: StateFlow<Boolean> = mutableStorageFull.asStateFlow()

    /** Serializes the changes, so a double tap waits and the latest state is the saved one. */
    private val lock = Mutex()

    /** What [store] holds, or null until the first change reads it. Only touched under [lock]. */
    private var sorting: Sorting? = null

    /** The change that could not be saved; the identity while there is none. Only touched under [lock]. */
    private var failedChange: (Sorting) -> Sorting = { it }

    /**
     * Applies [change] on top of a change that could not be saved yet, so nothing clears "storage full"
     * before the failed step itself is saved.
     */
    fun change(change: (Sorting) -> Sorting): Job =
        scope.launch {
            applyLocked {
                val pending = failedChange
                ({ sorting -> change(pending(sorting)) })
            }
        }

    /**
     * The round once every change asked for so far is saved, or null if one could not be saved: what is on
     * screen then is not what the user chose, so nothing may act on it.
     */
    suspend fun settledRound(): Round? = lock.withLock { mutableRound.value.takeUnless { mutableStorageFull.value } }

    /** Back to the start screen; every decision of the round stays. */
    fun endRound(): Job = change { it.copy(round = null) }

    /**
     * Keeps the photos of Android's bin dialog before it opens, so its answer finds them after any process death.
     * False if they could not be saved: then "storage full" shows, and the dialog must not open.
     */
    suspend fun ask(uris: List<Uri>): Boolean {
        change { it.copy(asked = uris) }.join()
        return !mutableStorageFull.value
    }

    /**
     * Android's answer to the bin dialog: [allowed] ends the round, a refusal leaves it. Either way the photos
     * asked for are forgotten, so no later answer counts them again; returns them as they were.
     */
    suspend fun answer(allowed: Boolean): List<Uri> {
        var asked = emptyList<Uri>()
        change { sorting ->
            asked = sorting.asked
            sorting.copy(round = sorting.round.takeUnless { allowed }, asked = emptyList())
        }.join()
        return asked
    }

    /** "Nochmal versuchen": saves the change that failed, as it stands when its turn comes. */
    fun retry(): Job = scope.launch { applyLocked { failedChange } }

    private suspend fun applyLocked(pick: () -> (Sorting) -> Sorting) =
        lock.withLock {
            val change = pick()
            // The first change reads the store; a finished round comes back as "Runde geschafft".
            val before = sorting ?: withContext(ioDispatcher) { store.load() }
            sorting = before
            // Only a round can be paused: however a change ends the round, the pause ends with it.
            val after = change(before).let { if (it.round == null) it.copy(paused = false) else it }
            try {
                if (after != before) withContext(ioDispatcher) { store.save(after) }
            } catch (_: IOException) {
                // Not saved, so not shown: the user sees "storage full" instead of the next step.
                failedChange = change
                mutableStorageFull.value = true
                return@withLock
            }
            failedChange = { it }
            mutableStorageFull.value = false
            sorting = after
            mutableRound.value = after.shown
            mutablePaused.value = after.round.takeIf { after.paused }
            mutableDecided.value = after.decided
            mutableGoal.value = after.goal
            mutableGoalDone.value = after.goalDone
            mutableGoalCheered.value = after.goalCheered
        }
}
