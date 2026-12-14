package com.skullpluggery.casaamp.ui.common.theme

import androidx.compose.runtime.Composable
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.darkColorScheme

/* Material3 components such as OutlinedTextField read the Material3 theme, not the TV one,
   and would otherwise default to light colours on the dark TV background. */
@Composable
fun CasaAmpTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = darkColorScheme()) {
        androidx.compose.material3.MaterialTheme(
            colorScheme = androidx.compose.material3.darkColorScheme(),
            content = content,
        )
    }
}
