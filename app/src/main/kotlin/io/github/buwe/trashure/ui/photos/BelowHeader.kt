package io.github.buwe.trashure.ui.photos

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.dimensionResource
import io.github.buwe.trashure.R

/**
 * The card stays in the thumb zone and [above] scrolls over it, as long as [above] keeps at least
 * goals_min_height. With less room, e.g. on a very small screen or with very large fonts, everything scrolls
 * together, so neither [above] nor the card's button is ever out of reach. That scroll starts at its end: the
 * card is in view first, [above] is reached by scrolling up.
 */
@Composable
internal fun BelowHeader(
    above: @Composable () -> Unit,
    card: @Composable () -> Unit,
) {
    BoxWithConstraints(
        modifier =
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom))
                .padding(dimensionResource(R.dimen.screen_padding_horizontal)),
    ) {
        // The card is as high in both layouts, so measuring it once settles which one fits.
        var cardHeight by remember { mutableIntStateOf(0) }
        val roomAbove = maxHeight - with(LocalDensity.current) { cardHeight.toDp() }
        val together = roomAbove < dimensionResource(R.dimen.goals_min_height)
        // Starts beyond the end, which the scroll clamps to its end once measured.
        val whole = rememberScrollState(initial = Int.MAX_VALUE)
        Column(
            modifier = Modifier.fillMaxSize().then(if (together) Modifier.verticalScroll(whole) else Modifier),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(
                modifier =
                    Modifier
                        .then(if (together) Modifier else Modifier.weight(1f).verticalScroll(rememberScrollState()))
                        .padding(bottom = dimensionResource(R.dimen.content_spacing)),
            ) { above() }
            // Scrollable in both layouts, though it fits: the card's place does not change what it offers.
            Column(
                modifier =
                    Modifier
                        .onSizeChanged { cardHeight = it.height }
                        .then(if (together) Modifier else Modifier.verticalScroll(rememberScrollState())),
            ) { card() }
        }
    }
}
