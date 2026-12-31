package com.skullpluggery.casaamp.theme

import com.materialkolor.dynamiccolor.ColorSpec
import com.materialkolor.dynamiccolor.DynamicScheme
import com.materialkolor.hct.Hct
import com.materialkolor.quantize.QuantizerCelebi
import com.materialkolor.scheme.SchemeMonochrome
import com.materialkolor.scheme.SchemeTonalSpot
import com.skullpluggery.casaamp.core.theme.ThemeColors
import kotlin.math.abs

private const val MAX_COLORS = 128
private const val TRACK_ALPHA = 0x40
private const val SCRIM_ALPHA = 0x8C

/* Material's outline (tone 60) is for borders: as text it falls below 4.5:1 on a raised container. */
private const val TERTIARY_TEXT_TONE = 70

/* Below this chroma a colour reads as grey. */
private const val NEUTRAL_CHROMA = 5.0

/* Printed blacks carry a faint hue cast (chroma up to about 14) that is not the cover's colour. On light tones a
   faint tint is what a viewer sees, and paper whites stay below chroma 8. */
private const val DARK_COLOURFUL_CHROMA = 16.0
private const val LIGHT_COLOURFUL_CHROMA = 8.0
private const val DARK_TONE = 40.0
private const val LIGHT_TONE = 80.0
private const val DARKEST_COLOURFUL_TONE = 10.0
private const val LIGHTEST_COLOURFUL_TONE = 97.0

/* Past this chroma a colour counts no more, so a small vivid logo cannot outweigh a large area of a softer colour. */
private const val CHROMA_CAP = 40.0

/* Material's primary has chroma 36 and its neutrals 6, whatever the seed. A cover of faint colour would get a louder
   accent than anything on it, and grey fills on the tinted backdrop look like its opposite hue. */
private const val ACCENT_CHROMA = 36.0
private const val ACCENT_TO_SEED = 2.0
private const val ACCENT_TONE = 80.0
private const val SURFACE_CHROMA = 12.0
private const val SURFACE_TONE = 12.0
private const val RAISED_CHROMA = 16.0
private const val RAISED_TONE = 17.0
private const val HUE_REACH = 15.0
private const val MEANINGFUL_SHARE = 0.02
private const val NEUTRAL_SEED = 0xFF808080.toInt()
private const val BLACK = 0xFF000000.toInt()
private const val WHITE = 0xFFFFFFFF.toInt()
private const val RAISED_ON_BLACK = 0xFF1A1A1A.toInt()

private class Cluster(val argb: Int, val share: Double) {
    val hct: Hct = Hct.fromInt(argb)
    val colourful = isColourful(hct)
    val weight = share * minOf(hct.chroma, CHROMA_CAP)
}

/* Nearby hues count together because a red cover is many shades of red. The pixels are sorted because the
   quantiser's result depends on their order. */
internal fun seedOf(pixels: IntArray): Int {
    val population = QuantizerCelebi.quantize(pixels.sortedArray(), MAX_COLORS)
    val total = population.values.sum().toDouble()
    val clusters = population.entries.sortedBy { it.key }.map { (argb, count) -> Cluster(argb, count / total) }
    val colourful = clusters.filter { it.colourful }
    val family = colourful
        .map { centre -> colourful.filter { hueDistance(it.hct.hue, centre.hct.hue) <= HUE_REACH } }
        .maxByOrNull { members -> members.sumOf { it.weight } }
    return family?.takeIf { members -> members.sumOf { it.share } >= MEANINGFUL_SHARE }?.maxBy { it.weight }?.argb
        ?: clusters.maxByOrNull { it.share }?.hct?.let { Hct.from(it.hue, 0.0, it.tone).toInt() }
        ?: NEUTRAL_SEED
}

internal fun isColourful(colour: Hct) =
    colour.tone in DARKEST_COLOURFUL_TONE..LIGHTEST_COLOURFUL_TONE && colour.chroma >= colourfulChroma(colour.tone)

private fun colourfulChroma(tone: Double): Double {
    val lightness = ((tone - DARK_TONE) / (LIGHT_TONE - DARK_TONE)).coerceIn(0.0, 1.0)
    return DARK_COLOURFUL_CHROMA + (LIGHT_COLOURFUL_CHROMA - DARK_COLOURFUL_CHROMA) * lightness
}

private fun hueDistance(a: Double, b: Double) = abs(a - b).let { minOf(it, 360 - it) }

/* The Material 3 dark scheme for `seed`, in the app's roles, with the accent and the surfaces in the seed's hue and no
   louder than it. A grey seed gets the monochrome scheme: a tonal one would invent a hue the artwork does not have. */
internal fun artworkPalette(seed: Int): ThemeColors {
    val source = Hct.fromInt(seed)
    val grey = source.chroma < NEUTRAL_CHROMA
    val scheme: DynamicScheme = if (grey) {
        SchemeMonochrome(source, isDark = true, contrastLevel = 0.0, specVersion = ColorSpec.SpecVersion.SPEC_2021)
    } else {
        SchemeTonalSpot(source, isDark = true, contrastLevel = 0.0, specVersion = ColorSpec.SpecVersion.SPEC_2021)
    }
    val loudest = source.chroma * ACCENT_TO_SEED
    val inHue = { chroma: Double, tone: Double -> Hct.from(source.hue, chroma.coerceAtMost(loudest), tone).toInt() }
    val accent = if (grey) scheme.primary else inHue(ACCENT_CHROMA, ACCENT_TONE)
    return ThemeColors(
        background = scheme.surface,
        surface = if (grey) scheme.surfaceContainer else inHue(SURFACE_CHROMA, SURFACE_TONE),
        surfaceFocused = if (grey) scheme.surfaceContainerHigh else inHue(RAISED_CHROMA, RAISED_TONE),
        text = scheme.onSurface,
        textSecondary = scheme.onSurfaceVariant,
        textTertiary = scheme.neutralVariantPalette.tone(TERTIARY_TEXT_TONE),
        accent = accent,
        focus = accent,
        outline = scheme.outlineVariant,
        track = scheme.onSurface.withAlpha(TRACK_ALPHA),
        error = scheme.error,
        scrim = scheme.scrim.withAlpha(SCRIM_ALPHA),
    )
}

/* For OLED screens, whose black pixels are off. Nothing in it has a hue: only the artwork itself does. */
internal val oledBlackPalette: ThemeColors = artworkPalette(NEUTRAL_SEED).copy(
    background = BLACK,
    surface = BLACK,
    surfaceFocused = RAISED_ON_BLACK,
    text = WHITE,
    accent = WHITE,
    focus = WHITE,
    error = WHITE,
)

internal fun artworkLookPalette(pixels: IntArray): ThemeColors = artworkPalette(seedOf(pixels))

/* The colours the artwork gives the theme; null means the theme's fallback. While the next track's artwork loads, the
   previous colours stay. */
internal fun artworkColors(artwork: ArtworkStatus): ThemeColors? = when (artwork) {
    ArtworkStatus.None -> null
    is ArtworkStatus.Loading -> artwork.previous?.palette
    is ArtworkStatus.Loaded -> artwork.look.palette
}

private fun Int.withAlpha(alpha: Int) = this and 0xFFFFFF or (alpha shl 24)
