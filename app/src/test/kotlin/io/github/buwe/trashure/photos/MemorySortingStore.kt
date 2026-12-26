package io.github.buwe.trashure.photos

import java.io.IOException

/** Keeps the sorting in memory; a new ViewModel on the same store is a restarted app. */
internal class MemorySortingStore : SortingStore {
    var sorting: Sorting = Sorting.EMPTY

    /** While true every save fails, as on a full phone; what was saved before stays. */
    var full = false

    override fun load(): Sorting = sorting

    override fun save(sorting: Sorting) {
        if (full) throw IOException("No space left on device")
        this.sorting = sorting
    }
}
