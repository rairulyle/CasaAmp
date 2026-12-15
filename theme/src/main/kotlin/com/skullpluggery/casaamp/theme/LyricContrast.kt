package com.skullpluggery.casaamp.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import com.skullpluggery.casaamp.core.theme.BackdropStyle
import kotlin.math.max
import kotlin.math.min

private const val DESIGN_NEAR_ALPHA = 0.55f
private const val ALPHA_STEP = 0.01f
private const val MIN_CONTRAST = 4.5f

/* The lyrics take the right half of now playing. */
internal const val LYRICS_LEFT = 0.5f

/* How opaque `text` is drawn for the lyric lines next to the current one: the design's 55% wherever that
   still reads at 4.5:1 over the backdrop behind the lyrics, more where it would not, as over a bright
   cover. It changes at most once per track. */
@Composable
fun lyricNearAlpha(): Float {
    val colors = CasaTheme.colors
    val backdrop = CasaTheme.spec.backdrop
    val artwork = LocalArtwork.current
    return remember(colors, backdrop, artwork) { nearAlpha(colors.text, behindLyrics(colors, backdrop, artwork)) }
}

/* The lightest the backdrop gets behind the lyrics: the top of a tonal gradient, or the brightest part of
   the softened artwork under the backdrop's shade where the lyrics start. Artwork not read yet counts as
   white. */
internal fun behindLyrics(colors: CasaColors, backdrop: BackdropStyle, artwork: ArtworkStatus): Color = when (backdrop) {
    BackdropStyle.TONAL -> colors.tonalTop
    BackdropStyle.ARTWORK -> {
        val art = when (artwork) {
            ArtworkStatus.None -> colors.neutralTop
            is ArtworkStatus.Loading -> Color.White
            is ArtworkStatus.Loaded -> grey(artwork.look.lyricsLuminance)
        }
        colors.backdropShade.copy(alpha = backdropShadeAlpha(LYRICS_LEFT, NOW_PLAYING_DIM)).compositeOver(art)
    }
}

internal fun nearAlpha(text: Color, behind: Color): Float =
    generateSequence(DESIGN_NEAR_ALPHA) { it + ALPHA_STEP }
        .takeWhile { it < 1f }
        .firstOrNull { contrast(text.copy(alpha = it).compositeOver(behind), behind) >= MIN_CONTRAST }
        ?: 1f

private fun grey(luminance: Float) = encoded(luminance.toDouble()).toFloat().let { Color(it, it, it) }

private fun contrast(a: Color, b: Color): Float {
    val la = a.luminance()
    val lb = b.luminance()
    return (max(la, lb) + 0.05f) / (min(la, lb) + 0.05f)
}
