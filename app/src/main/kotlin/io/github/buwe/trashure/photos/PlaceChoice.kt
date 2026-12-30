package io.github.buwe.trashure.photos

/** What "Wo?" shows. */
sealed interface PlaceChoice {
    /** "Ort wählen …" not tapped yet, or left. */
    data object Idle : PlaceChoice

    /** The places of the photos are being read: "[done] von [total] Fotos gelesen". */
    data class Reading(
        val done: Int,
        val total: Int,
    ) : PlaceChoice

    /** Every photo shown has its place: the list of places can be chosen from. */
    data object Ready : PlaceChoice

    /** The places could not be read; "Nochmal versuchen" reads again. */
    data object Failed : PlaceChoice

    /** Android no longer asks for the location in photos: "Wo?" shows that it is missing (J). */
    data object NoPermission : PlaceChoice
}
