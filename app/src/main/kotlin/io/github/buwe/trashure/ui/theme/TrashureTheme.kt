package io.github.buwe.trashure.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.text.font.FontWeight
import io.github.buwe.trashure.R

/**
 * Trashure is always dark and deliberately ignores the system mode.
 * All values come from the design tokens in the resources.
 */
@Composable
fun TrashureTheme(content: @Composable () -> Unit) {
    val background = colorResource(R.color.trashure_background)
    val onBackground = colorResource(R.color.trashure_on_background)
    val colorScheme =
        darkColorScheme(
            background = background,
            onBackground = onBackground,
            surface = background,
            onSurface = onBackground,
        )
    val defaults = Typography()
    val typography =
        defaults.copy(headlineMedium = defaults.headlineMedium.copy(fontWeight = FontWeight.Medium))

    MaterialTheme(
        colorScheme = colorScheme,
        typography = typography,
        content = content,
    )
}
