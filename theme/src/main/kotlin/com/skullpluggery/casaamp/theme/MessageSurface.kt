package com.skullpluggery.casaamp.theme

import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/* What the app says for a moment stands on this, whatever it says and wherever it lies. Opaque: it can lie over artwork. */
@Composable
fun Modifier.messageSurface(): Modifier = background(CasaTheme.colors.overArtCurrent, CasaTheme.shapes.pill)
