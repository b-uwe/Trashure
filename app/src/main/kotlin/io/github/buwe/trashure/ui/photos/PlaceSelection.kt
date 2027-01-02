package io.github.buwe.trashure.ui.photos

import androidx.compose.ui.state.ToggleableState
import io.github.buwe.trashure.places.Place
import io.github.buwe.trashure.places.PlaceKey
import io.github.buwe.trashure.places.holds

/**
 * The places ticked on "Wo?": the [chosen] ones in the order chosen, and per chosen area the places [without] taken
 * out of it; [at] holds the place of a photo at each, which tells the area that holds it. Along the way to a row,
 * its areas and the row itself, the last place chosen or taken out decides whether it is ticked.
 */
internal data class PlaceSelection(
    val chosen: Set<PlaceKey> = emptySet(),
    val without: Map<PlaceKey, Set<PlaceKey>> = emptyMap(),
    val at: Map<PlaceKey, Place> = emptyMap(),
) {
    /** The places taken out of any chosen area. */
    private val out: Set<PlaceKey> = without.values.flatten().toSet()

    /**
     * The box of [row], within the areas of [path]: a dash if places inside it are chosen or taken out; else on if
     * it is ticked, off if not.
     */
    fun state(
        row: PlaceKey,
        path: List<PlaceKey.Area>,
    ): ToggleableState =
        when {
            inside(row).isNotEmpty() -> ToggleableState.Indeterminate
            ticked(row, path) -> ToggleableState.On
            else -> ToggleableState.Off
        }

    /** The chosen places [row] holds on a level below it, in the order chosen; none if it is no area. */
    fun chosenIn(row: PlaceKey): List<PlaceKey> = chosen.filter { holds(row, it) }

    /** The places taken out that [row] holds on a level below it; none if it is no area. */
    fun withoutIn(row: PlaceKey): List<PlaceKey> = out.filter { holds(row, it) }

    /**
     * The selection once [row], within the areas of [path], is tapped: with a dash it is ticked whole, the places
     * inside it count no more; else chosen it is no longer chosen, nor are the places taken out of it, taken out it
     * is ticked again, ticked by an area above it is taken out of the last one chosen, and else chosen.
     */
    fun tap(
        row: PlaceKey,
        path: List<PlaceKey.Area>,
    ): PlaceSelection {
        val inside = inside(row)
        return when {
            inside.isNotEmpty() -> copy(chosen = chosen - inside, without = cut(inside + row)).whole(row, path)
            row in chosen -> copy(chosen = chosen - row, without = without - row)
            row in out -> copy(without = cut(listOf(row)))
            ticked(row, path) -> takeOut(row, path.last { it in chosen })
            else -> copy(chosen = chosen + row)
        }
    }

    /** Whether [row], within the areas of [path], is ticked: the last of them chosen or taken out is chosen. */
    private fun ticked(
        row: PlaceKey,
        path: List<PlaceKey.Area>,
    ): Boolean = (path + row).lastOrNull { it in chosen || it in out }?.let { it in chosen } == true

    /** This selection with [row] ticked, chosen itself unless an area of [path] ticks it already. */
    private fun whole(
        row: PlaceKey,
        path: List<PlaceKey.Area>,
    ): PlaceSelection = if (ticked(row, path)) this else copy(chosen = chosen + row)

    /** This selection with [row] taken out of the chosen [area]. */
    private fun takeOut(
        row: PlaceKey,
        area: PlaceKey,
    ) = copy(without = without + (area to without[area].orEmpty() + row))

    /** [without] with [places] neither chosen nor taken out any more; areas left with none taken out drop out. */
    private fun cut(places: Collection<PlaceKey>): Map<PlaceKey, Set<PlaceKey>> =
        (without - places.toSet()).mapValues { it.value - places.toSet() }.filterValues { it.isNotEmpty() }

    /** The places chosen or taken out that [row] holds on a level below it. */
    private fun inside(row: PlaceKey): List<PlaceKey> = chosenIn(row) + withoutIn(row)

    private fun holds(
        row: PlaceKey,
        key: PlaceKey,
    ): Boolean = row is PlaceKey.Area && at[key]?.let { row.holds(key, it) } == true
}
