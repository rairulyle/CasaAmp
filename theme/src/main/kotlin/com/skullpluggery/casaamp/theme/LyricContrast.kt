package com.skullpluggery.casaamp.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import kotlin.math.max
import kotlin.math.min

private const val DESIGN_NEAR_ALPHA = 0.55f
private const val ALPHA_STEP = 0.01f
private const val MIN_CONTRAST = 4.5f

/* How opaque `text` is drawn for the lyric lines next to the current one: the design's 55% wherever that
   still reads at 4.5:1 over the top of the backdrop, its lightest point, more where it would not. It
   changes at most once per track. */
@Composable
fun lyricNearAlpha(): Float {
    val colors = CasaTheme.colors
    return remember(colors) { nearAlpha(colors.text, colors.tonalTop) }
}

internal fun nearAlpha(text: Color, behind: Color): Float =
    generateSequence(DESIGN_NEAR_ALPHA) { it + ALPHA_STEP }
        .takeWhile { it < 1f }
        .firstOrNull { contrast(text.copy(alpha = it).compositeOver(behind), behind) >= MIN_CONTRAST }
        ?: 1f

private fun contrast(a: Color, b: Color): Float {
    val la = a.luminance()
    val lb = b.luminance()
    return (max(la, lb) + 0.05f) / (min(la, lb) + 0.05f)
}
