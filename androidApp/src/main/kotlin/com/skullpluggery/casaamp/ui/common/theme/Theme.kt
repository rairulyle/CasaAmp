package com.skullpluggery.casaamp.ui.common.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.darkColorScheme
import com.skullpluggery.casaamp.theme.CasaColors
import com.skullpluggery.casaamp.theme.CasaTheme

private fun colorSchemeOf(colors: CasaColors) = darkColorScheme(
    primary = colors.text,
    onPrimary = colors.background,
    background = colors.background,
    onBackground = colors.text,
    surface = colors.background,
    onSurface = colors.text,
    surfaceVariant = colors.fill,
    onSurfaceVariant = colors.textSecondary,
    border = colors.focus,
    error = colors.error,
    scrim = colors.scrim.copy(alpha = 1f),
)

/* TV Material, for the TV components' defaults, in the active theme's colours; sits inside CasaTheme. */
@Composable
fun CasaAmpTheme(content: @Composable () -> Unit) {
    val colors = CasaTheme.colors
    MaterialTheme(colorScheme = remember(colors) { colorSchemeOf(colors) }, content = content)
}
