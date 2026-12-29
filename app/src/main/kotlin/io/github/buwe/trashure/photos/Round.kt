package io.github.buwe.trashure.photos

import android.net.Uri

/** What the user decided for one photo of a round. */
enum class Decision { TRASH, TREASURE, LATER }

/**
 * The photos of one sorting round, in the order they are shown, and the decisions made so far.
 * Photos are decided in order, so [decisions] always covers a leading part of [photos].
 * [takenBack] holds the Trash photos turned into Später on "Runde geschafft": they keep their tile.
 * [carried] holds the Trash photos of earlier rounds not yet in the bin: never decided again, they wait on
 * "Runde geschafft" with their decision in [decisions].
 * [goal] is the goal the round was started for, or null if it takes the next photos in order.
 */
data class Round(
    val photos: List<Photo>,
    val decisions: Map<Uri, Decision> = emptyMap(),
    val takenBack: Set<Uri> = emptySet(),
    val carried: List<Photo> = emptyList(),
    val goal: Goal? = null,
) {
    /** Every photo that can get a tile on "Runde geschafft": the carried ones, then the round's own. */
    val onBoard: List<Photo>
        get() = carried + photos

    /** The photo to decide next, or null once the round is through. */
    val current: Photo?
        get() = photos.firstOrNull { it.uri !in decisions }

    /** "x" of "x of n": the photo shown, n once the round is through, 0 for a round without photos. */
    val position: Int
        get() = minOf(photos.count { it.uri in decisions } + 1, photos.size)

    /** The round's own photo decided last, or null while photo 1 is still open; carried photos never count. */
    val lastDecided: Photo?
        get() = photos.lastOrNull { it.uri in decisions }

    /** What was chosen for [lastDecided] on Board 2: a tile tapped afterwards on "Runde geschafft" was Trash. */
    val lastChoice: Decision?
        get() = lastDecided?.let { if (it.uri in takenBack) Decision.TRASH else decisions[it.uri] }

    /**
     * Takes back the decision of [lastDecided], a tap on its tile included, so it is [current] again. The tiles
     * tapped for other photos stay as they are; with nothing decided the round stays as it is.
     */
    fun undo(): Round {
        val photo = lastDecided ?: return this
        return copy(decisions = decisions - photo.uri, takenBack = takenBack - photo.uri)
    }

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
    fun tilesIn(visible: List<Photo>): List<Photo> =
        unchangedIn(visible) { decisions[it.uri] == Decision.TRASH || it.uri in takenBack }

    /**
     * What the bin button sends to Android: the photos decided as Trash right now that are still [visible]
     * exactly as they were sorted. A photo edited since, by date or by size, was not the one judged.
     */
    fun trashable(visible: List<Photo>): List<Photo> = unchangedIn(visible) { decisions[it.uri] == Decision.TRASH }

    /**
     * The photos on the board that [pick] takes and that are still [visible] as they were sorted, as the library
     * lists them now: a photo moved to another folder is still the one judged.
     */
    private fun unchangedIn(
        visible: List<Photo>,
        pick: (Photo) -> Boolean,
    ): List<Photo> {
        val unchanged = visible.associateBy { it.asJudged }
        return onBoard.filter(pick).mapNotNull { unchanged[it.asJudged] }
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
        return copy(
            photos = photos.filter { it.uri in visibleUris },
            decisions = decisions.filterKeys { it in visibleUris },
            takenBack = takenBack.filterTo(HashSet()) { it in visibleUris },
            carried = carried.filter { it.uri in visibleUris },
        )
    }
}

/** How many photos a round holds: few enough to decide without fatigue. */
const val ROUND_SIZE = 10

/** How many photos "Erst mal 200" takes from a large goal as one stage. */
const val STAGE_SIZE = 200

/** From how many open photos a goal is large: its start offers a stage of [STAGE_SIZE] besides all of them. */
const val STAGE_FROM = 300

/**
 * The next round: the [ROUND_SIZE] newest photos not decided as Trash or Treasure, as the library already
 * delivers them newest first, so Später comes back. A photo edited since its decision was not the one judged
 * and counts as new. The Trash photos not yet in the bin are [Round.carried]. With a [goal] that still holds
 * open photos the round takes all of them instead, or as a stage only the first [limit].
 */
fun nextRound(
    photos: List<Photo>,
    decided: Map<Uri, Decided>,
    goal: Goal? = null,
    limit: Int = Int.MAX_VALUE,
): Round {
    val (settled, open) = photos.partition { decided.stillJudged(it) in SETTLED }
    val carried = settled.filter { decided.stillJudged(it) == Decision.TRASH }
    val ofGoal = goal?.let { open.filter(it::matches).take(limit) }.orEmpty()
    return Round(
        photos = ofGoal.ifEmpty { open.take(ROUND_SIZE) },
        decisions = carried.associate { it.uri to Decision.TRASH },
        carried = carried,
        goal = goal.takeIf { ofGoal.isNotEmpty() },
    )
}

/** The decisions that close a photo for good; Später stays open. */
internal val SETTLED = setOf(Decision.TRASH, Decision.TREASURE)

/** The decision made for [photo], or null if there is none or the photo was edited since. */
internal fun Map<Uri, Decided>.stillJudged(photo: Photo): Decision? =
    get(photo.uri)?.takeIf { it.dateModified == photo.dateModified && it.size == photo.size }?.decision
