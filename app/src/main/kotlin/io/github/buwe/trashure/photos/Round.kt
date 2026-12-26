package io.github.buwe.trashure.photos

import android.net.Uri

/** What the user decided for one photo of a round. */
enum class Decision { TRASH, TREASURE, LATER }

/**
 * The photos of one sorting round, in the order they are shown, and the decisions made so far.
 * Photos are decided in order, so [decisions] always covers a leading part of [photos].
 * [takenBack] holds the Trash photos turned into Später on "Runde geschafft": they keep their tile.
 */
data class Round(
    val photos: List<Photo>,
    val decisions: Map<Uri, Decision> = emptyMap(),
    val takenBack: Set<Uri> = emptySet(),
) {
    /** The photo to decide next, or null once the round is through. */
    val current: Photo?
        get() = photos.firstOrNull { it.uri !in decisions }

    /** "x" of "x of n": the photo shown, n once the round is through, 0 for a round without photos. */
    val position: Int
        get() = minOf(decisions.size + 1, photos.size)

    /**
     * Records [decision] for [current] and moves on, but only if [shown] is still that photo: a second tap
     * on a photo already decided must not decide the next one unseen. A finished round stays as it is.
     */
    fun decide(
        shown: Uri,
        decision: Decision,
    ): Round {
        val photo = current?.takeIf { it.uri == shown } ?: return this
        return copy(decisions = decisions + (photo.uri to decision))
    }

    /**
     * The tiles of "Runde geschafft": every photo sorted as Trash, including those taken back since, that is
     * still [visible] exactly as it was sorted. A photo edited, deleted or no longer shared loses its tile.
     */
    fun tilesIn(visible: List<Photo>): List<Photo> {
        val unchanged = visible.toHashSet()
        return photos.filter { (decisions[it.uri] == Decision.TRASH || it.uri in takenBack) && it in unchanged }
    }

    /**
     * What the bin button sends to Android: the photos decided as Trash right now that are still [visible]
     * exactly as they were sorted. A photo edited since, by date or by size, was not the one judged.
     */
    fun trashable(visible: List<Photo>): List<Photo> {
        val unchanged = visible.toHashSet()
        return photos.filter { decisions[it.uri] == Decision.TRASH && it in unchanged }
    }

    /** Bytes the [trashable] photos take up: what the bin would free. */
    fun trashSizeIn(visible: List<Photo>): Long = trashable(visible).sumOf { it.size }

    /** How many photos of the round still [visible] are decided this way right now. */
    fun countIn(
        decision: Decision,
        visible: List<Photo>,
    ): Int {
        val visibleUris = visible.mapTo(HashSet()) { it.uri }
        return decisions.count { (uri, decided) -> decided == decision && uri in visibleUris }
    }

    /**
     * A tile tapped on "Runde geschafft": a Trash photo becomes Später, a photo taken back becomes Trash
     * again. Anything but a tile of a finished round stays as it is.
     */
    fun toggleLater(tile: Uri): Round =
        when {
            current != null -> {
                this
            }

            tile in takenBack -> {
                copy(decisions = decisions + (tile to Decision.TRASH), takenBack = takenBack - tile)
            }

            decisions[tile] == Decision.TRASH -> {
                copy(decisions = decisions + (tile to Decision.LATER), takenBack = takenBack + tile)
            }

            else -> {
                this
            }
        }

    /**
     * The round as it goes on with only the photos still [visible], or null if their vanishing alone would
     * end it: "Runde geschafft" only follows the user's own last decision, never photos gone meanwhile.
     * A finished round stays whole: a photo no longer shared keeps its Trash and is back once shared again;
     * [tilesIn] and [trashable] leave out what is not visible.
     */
    fun continuedWith(visible: List<Photo>): Round? {
        if (current == null) return this
        return reconciledWith(visible).takeUnless { it.current == null }
    }

    /**
     * Keeps only the photos still [visible], each with its decision. New photos do not join a running
     * round, and the kept photos stay as they were sorted, so a change made meanwhile stays detectable.
     */
    fun reconciledWith(visible: List<Photo>): Round {
        val visibleUris = visible.mapTo(HashSet()) { it.uri }
        return Round(
            photos = photos.filter { it.uri in visibleUris },
            decisions = decisions.filterKeys { it in visibleUris },
            takenBack = takenBack.filterTo(HashSet()) { it in visibleUris },
        )
    }
}

/** How many photos the first round holds: few enough to learn the gestures without fatigue. */
const val FIRST_ROUND_SIZE = 10

/** The first round starts with the newest photos, as the library already delivers them newest first. */
fun firstRound(photos: List<Photo>): Round = Round(photos.take(FIRST_ROUND_SIZE))
