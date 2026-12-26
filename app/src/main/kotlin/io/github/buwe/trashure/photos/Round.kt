package io.github.buwe.trashure.photos

import android.net.Uri
import android.os.Parcelable
import kotlinx.parcelize.Parcelize

/** What the user decided for one photo of a round. */
enum class Decision { TRASH, TREASURE, LATER }

/**
 * The photos of one sorting round, in the order they are shown, and the decisions made so far.
 * Photos are decided in order, so [decisions] always covers a leading part of [photos].
 */
@Parcelize
data class Round(
    val photos: List<Photo>,
    val decisions: Map<Uri, Decision> = emptyMap(),
) : Parcelable {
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
     * The round as it goes on with only the photos still [visible], or null if their vanishing alone would
     * end it: "Runde geschafft" only follows the user's own last decision, never photos gone meanwhile.
     */
    fun continuedWith(visible: List<Photo>): Round? =
        reconciledWith(visible).takeUnless {
            current != null &&
                it.current == null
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
        )
    }
}

/** How many photos the first round holds: few enough to learn the gestures without fatigue. */
const val FIRST_ROUND_SIZE = 10

/** The first round starts with the newest photos, as the library already delivers them newest first. */
fun firstRound(photos: List<Photo>): Round = Round(photos.take(FIRST_ROUND_SIZE))
