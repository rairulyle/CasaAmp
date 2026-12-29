package com.skullpluggery.casaamp.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import kotlin.math.cbrt
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

private const val DESIGN_NEAR_ALPHA = 0.55f
private const val ALPHA_STEP = 0.01f
private const val MIN_CONTRAST = 4.5f

/* How opaque `text` is drawn for the lyric lines next to the current one: the design's 55% wherever that
   still reads at 4.5:1 over the top of the backdrop, its lightest point, more where it would not. `onCover`: over
   `CoverStage`'s surface instead. It changes at most once per track. */
@Composable
fun lyricNearAlpha(onCover: Boolean = false): Float {
    val colors = CasaTheme.colors
    return remember(colors, onCover) { if (onCover && !colors.pureBlack) nearAlphaOnCover(colors.text) else nearAlpha(colors.text, colors.tonalTop) }
}

internal fun nearAlphaOnCover(text: Color): Float = surfaceExtremes.maxOf { nearAlpha(text, it) }

/* What the surface makes of white and of the strongest colors a cover can have. At one lightness, text that is partly
   see-through reads worse over a strong color than over a gray. */
private val surfaceExtremes: List<Color> by lazy {
    val levels = listOf(0f, 1f)
    levels.flatMap { r -> levels.flatMap { g -> levels.map { b -> Color(r, g, b) } } }.filter { it != Color.Black }.map(::onSurface)
}

private fun onSurface(color: Color): Color {
    val luminance = color.luminance()
    val darker = ((surfaceTone(116 * cbrt(luminance) - 16) + 16) / 116).pow(3) / luminance
    val linear = color.convert(ColorSpaces.LinearSrgb)
    return Color(linear.red * darker, linear.green * darker, linear.blue * darker, colorSpace = ColorSpaces.LinearSrgb).convert(ColorSpaces.Srgb)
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
