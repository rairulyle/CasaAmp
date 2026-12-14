package com.skullpluggery.casaamp.ui.common.theme

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.darkColorScheme

private val casaColorScheme = darkColorScheme(
    primary = CasaColors.text,
    onPrimary = CasaColors.background,
    background = CasaColors.background,
    onBackground = CasaColors.text,
    surface = CasaColors.background,
    onSurface = CasaColors.text,
    surfaceVariant = CasaColors.glass,
    onSurfaceVariant = CasaColors.textSecondary,
    border = CasaColors.focusRing,
    error = CasaColors.error,
    scrim = Color.Black,
)

/* Material3 components such as OutlinedTextField read the Material3 theme, not the TV one,
   and would otherwise default to light colours on the dark TV background. */
@Composable
fun CasaAmpTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = casaColorScheme) {
        androidx.compose.material3.MaterialTheme(
            colorScheme = androidx.compose.material3.darkColorScheme(),
            content = content,
        )
    }
}
