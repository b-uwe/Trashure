package io.github.buwe.trashure.photos

import android.net.Uri

/** Test photo [id]: its own uri, modification date and size, so every field can be told apart. */
internal fun photo(id: Int) =
    Photo(
        uri = Uri.parse("content://media/external/images/media/$id"),
        dateModified = MODIFIED_BASE + id,
        size = SIZE_BASE + id,
    )

/** [count] test photos, newest first as the library delivers them. */
internal fun photos(count: Int) = List(count) { photo(it) }

private const val MODIFIED_BASE = 1_700_000_000L
private const val SIZE_BASE = 2_000_000L
