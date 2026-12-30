package io.github.buwe.trashure.photos

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.rules.TestWatcher
import org.junit.runner.Description

/**
 * The app on stores that outlive it, as the files on the device do: each [opened] is the app started anew on
 * what was saved. Main runs on [dispatcher]; [settle] lets every step finish.
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal class AppOnStores(
    private val library: () -> List<Photo>,
) : TestWatcher() {
    val dispatcher = StandardTestDispatcher()
    val sortingStore = MemorySortingStore()
    val photoTrash = RecordingPhotoTrash()

    override fun starting(description: Description) = Dispatchers.setMain(dispatcher)

    override fun finished(description: Description) = Dispatchers.resetMain()

    fun settle() = dispatcher.scheduler.advanceUntilIdle()

    /** The app opened with access granted on what was saved, as after a restart. */
    fun opened(): PhotoAccessViewModel {
        val vm = PhotoAccessViewModel(library, NeverAskedStore(), dispatcher, sortingStore, photoTrash, noPlaces())
        vm.refresh(granted = true, rationale = false)
        settle()
        return vm
    }

    // The steps tests take, each let finish; a test reaches them with AppOnStores as its receiver.

    /** [goal] saved on "Neues Ziel". */
    fun PhotoAccessViewModel.saved(goal: Goal) {
        goals.save(goal)
        settle()
    }

    /** The start button tapped. */
    fun PhotoAccessViewModel.started() {
        steps.startRound()
        settle()
    }

    /** "Erst mal 200" tapped. */
    fun PhotoAccessViewModel.stageStarted() {
        steps.startStage()
        settle()
    }

    fun PhotoAccessViewModel.decided(
        photo: Photo,
        decision: Decision,
    ) {
        steps.decide(photo.uri, decision)
        settle()
    }

    /** "x von y" of the goal in row [index] of "Meine Ziele". */
    fun progress(index: Int) = sortingStore.sorting.goalProgress(library())[index]
}

/** Access was never asked for, so nothing about earlier answers is known. */
internal class NeverAskedStore : AskedStore {
    override var asked = false
    override var sawRationale = false
}
