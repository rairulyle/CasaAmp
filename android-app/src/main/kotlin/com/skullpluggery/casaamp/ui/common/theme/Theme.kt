package com.skullpluggery.casaamp.ui.common.theme

import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.tv.material3.ColorScheme
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.darkColorScheme
import com.skullpluggery.casaamp.theme.CasaColors
import com.skullpluggery.casaamp.theme.CasaTheme

private const val SELECTION_ALPHA = 0.4f

/* Every role is named: one that is not takes Material's own purple. */
internal fun colorSchemeOf(colors: CasaColors): ColorScheme = darkColorScheme(
    primary = colors.text,
    onPrimary = colors.background,
    primaryContainer = colors.fill,
    onPrimaryContainer = colors.text,
    inversePrimary = colors.background,
    secondary = colors.textSecondary,
    onSecondary = colors.background,
    secondaryContainer = colors.fill,
    onSecondaryContainer = colors.text,
    tertiary = colors.accent,
    onTertiary = colors.background,
    tertiaryContainer = colors.fill,
    onTertiaryContainer = colors.text,
    background = colors.background,
    onBackground = colors.text,
    surface = colors.background,
    onSurface = colors.text,
    surfaceVariant = colors.fill,
    onSurfaceVariant = colors.textSecondary,
    surfaceTint = colors.text,
    inverseSurface = colors.text,
    inverseOnSurface = colors.background,
    error = colors.error,
    onError = colors.background,
    errorContainer = colors.fill,
    onErrorContainer = colors.error,
    border = colors.focus,
    borderVariant = colors.outline,
    scrim = colors.scrim.copy(alpha = 1f),
)

internal fun selectionColorsOf(colors: CasaColors) = TextSelectionColors(handleColor = colors.accent, backgroundColor = colors.accent.copy(alpha = SELECTION_ALPHA))

/* TV Material and the text fields, for their defaults, in the active theme's colors; sits inside CasaTheme. */
@Composable
fun CasaAmpTheme(content: @Composable () -> Unit) {
    val colors = CasaTheme.colors
    MaterialTheme(colorScheme = remember(colors) { colorSchemeOf(colors) }) {
        CompositionLocalProvider(LocalTextSelectionColors provides remember(colors) { selectionColorsOf(colors) }, content = content)
    }
}
