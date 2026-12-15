package com.skullpluggery.casaamp.theme

import com.materialkolor.hct.Hct
import com.materialkolor.quantize.QuantizerCelebi
import com.materialkolor.scheme.DynamicScheme
import com.materialkolor.scheme.SchemeMonochrome
import com.materialkolor.scheme.SchemeTonalSpot
import com.materialkolor.score.Score
import com.skullpluggery.casaamp.core.theme.ThemeColors
import com.skullpluggery.casaamp.core.theme.ThemePalette
import com.skullpluggery.casaamp.core.theme.ThemeSpec

private const val MAX_COLORS = 128
private const val TRACK_ALPHA = 0x40
private const val SCRIM_ALPHA = 0x8C

/* Material's outline (tone 60) is for borders: as text it falls below 4.5:1 on a raised container. */
private const val TERTIARY_TEXT_TONE = 70

/* Below this chroma a colour reads as grey; Score drops such colours for the same reason. */
private const val NEUTRAL_CHROMA = 5.0

/* The artwork's theme colour, as Android picks one from a wallpaper: quantise, then score by how much of the
   image a hue covers and how colourful it is. Artwork with no usable colour gives its most common grey. */
internal fun seedOf(pixels: IntArray): Int {
    val population = QuantizerCelebi.quantize(pixels, MAX_COLORS)
    return Score.score(population, desired = 1, fallbackColorArgb = null).firstOrNull()
        ?: population.maxByOrNull { it.value }?.key
        ?: pixels.first()
}

/* The Material 3 dark scheme for `seed`, in the app's roles. A grey seed gets the monochrome scheme: a tonal
   one would invent a hue the artwork does not have. */
internal fun artworkPalette(seed: Int): ThemeColors {
    val source = Hct.fromInt(seed)
    val scheme: DynamicScheme = if (source.chroma < NEUTRAL_CHROMA) {
        SchemeMonochrome(source, isDark = true, contrastLevel = 0.0)
    } else {
        SchemeTonalSpot(source, isDark = true, contrastLevel = 0.0)
    }
    return ThemeColors(
        background = scheme.surface,
        surface = scheme.surfaceContainer,
        surfaceFocused = scheme.surfaceContainerHigh,
        text = scheme.onSurface,
        textSecondary = scheme.onSurfaceVariant,
        textTertiary = scheme.neutralVariantPalette.tone(TERTIARY_TEXT_TONE),
        accent = scheme.primary,
        focus = scheme.primary,
        outline = scheme.outlineVariant,
        track = scheme.onSurface.withAlpha(TRACK_ALPHA),
        error = scheme.error,
        scrim = scheme.scrim.withAlpha(SCRIM_ALPHA),
    )
}

internal fun artworkLookPalette(pixels: IntArray): ThemeColors = artworkPalette(seedOf(pixels))

/* The colours the artwork gives the theme; null means the theme's fallback. A fixed palette takes none, so the
   artwork never changes its colours. While the next track's artwork loads, the previous colours stay. */
internal fun artworkColors(palette: ThemePalette, artwork: ArtworkStatus): ThemeColors? = when (palette) {
    is ThemePalette.Fixed -> null
    is ThemePalette.FromArtwork -> when (artwork) {
        ArtworkStatus.None -> null
        is ArtworkStatus.Loading -> artwork.previous?.palette
        is ArtworkStatus.Loaded -> artwork.look.palette
    }
}

internal fun ThemeSpec.paletteColors(fromArtwork: ThemeColors?): ThemeColors = when (val palette = palette) {
    is ThemePalette.Fixed -> palette.colors
    is ThemePalette.FromArtwork -> fromArtwork ?: artworkPalette(palette.fallbackSeed)
}

private fun Int.withAlpha(alpha: Int) = this and 0xFFFFFF or (alpha shl 24)
