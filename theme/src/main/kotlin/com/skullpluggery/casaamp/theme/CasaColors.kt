package com.skullpluggery.casaamp.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.toArgb
import com.materialkolor.hct.Hct
import com.skullpluggery.casaamp.core.theme.ThemeColors

private const val OVER_ART_ALPHA = 0.7f

/* Grey lets more of a bright hero through than black does. */
private const val OVER_ART_ON_BLACK_ALPHA = 0.85f
private const val OVER_ART_CURRENT_LIGHTENING = 0.14f
private const val FOCUSED_TONE_STEP = 7.0
private const val TONAL_TOP_TONE = 16.0
private const val BAR_TONE = 18.0
private const val BAR_MOST_CHROMA = 14.0

/* The page goes on under a bar: enough of it shows to tell so, and too little to read there. */
private const val BAR_ALPHA = 0.98f

/* Without a hue the same tone is plain grey, and a black cover on it looks like a hole. */
private const val GREY_TOP_TONE = 11.0
private const val GREY_CHROMA = 5.0
private const val TINT_MAX_CHROMA = 24.0

/* The palette's roles as Compose colours. `fill` and `fillFocused` are the resting and focused fill of
   controls, chips and placeholders: `surfaceFocused`, a step above panels, and focused, the hue of `accent` a few
   tones lighter and softened, which keeps every text role at 4.5:1 on it. `tonalTop` is the top of the backdrop. `overArt`
   backs what sits over the hero (the top bar's items), dark enough behind the bar's text whatever artwork lies under it. */
@Immutable
class CasaColors internal constructor(
    val background: Color,
    val surface: Color,
    val surfaceFocused: Color,
    val text: Color,
    val textSecondary: Color,
    val textTertiary: Color,
    val accent: Color,
    val focus: Color,
    val outline: Color,
    val track: Color,
    val error: Color,
    val scrim: Color,
    val fill: Color,
    val fillFocused: Color,
    val overArt: Color,
    internal val tonalTop: Color,
)

internal fun casaColors(colors: ThemeColors): CasaColors = casaColors(
    colors = colors,
    tonalTop = tonalTopOf(colors.accent),
    overArt = Color(colors.scrim).copy(alpha = OVER_ART_ALPHA),
)

internal val oledBlackColors: CasaColors = casaColors(
    colors = oledBlackPalette,
    tonalTop = Color(oledBlackPalette.background),
    overArt = Color(oledBlackPalette.surfaceFocused).copy(alpha = OVER_ART_ON_BLACK_ALPHA),
    mostChroma = 0.0,
)

private fun casaColors(colors: ThemeColors, tonalTop: Color, overArt: Color, mostChroma: Double = TINT_MAX_CHROMA): CasaColors {
    val surfaceFocused = Color(colors.surfaceFocused)
    return CasaColors(
        background = Color(colors.background),
        surface = Color(colors.surface),
        surfaceFocused = surfaceFocused,
        text = Color(colors.text),
        textSecondary = Color(colors.textSecondary),
        textTertiary = Color(colors.textTertiary),
        accent = Color(colors.accent),
        focus = Color(colors.focus),
        outline = Color(colors.outline),
        track = Color(colors.track),
        error = Color(colors.error),
        scrim = Color(colors.scrim),
        fill = surfaceFocused,
        fillFocused = inHueOf(colors.accent, Hct.fromInt(colors.surfaceFocused).tone + FOCUSED_TONE_STEP, mostChroma),
        overArt = overArt,
        tonalTop = tonalTop,
    )
}

/* Every surface is off on an OLED screen, so nothing may tint it. */
internal val CasaColors.pureBlack: Boolean get() = tonalTop == Color.Black && background == Color.Black

/* What is off, right beside what is on in `accent`: like any text where the accent has a hue to tell them apart by, and
   quieter where it has none. */
val CasaColors.off: Color get() = if (pureBlack) textSecondary else text

/* What has a color whatever the palette, such as metal; a gray of the same lightness where only artwork may have one. */
internal fun CasaColors.own(color: Color): Color =
    if (pureBlack) Color(Hct.from(0.0, 0.0, Hct.fromInt(color.toArgb()).tone).toInt()).copy(alpha = color.alpha) else color

/* The same for a picture that is no artwork, such as a provider's logo. */
val CasaColors.ownFilter: ColorFilter? get() = if (pureBlack) withoutHue else null
private val withoutHue = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) })

/* Derived, so a palette whose dark is not black still works. */
internal val CasaColors.shade: Color get() = scrim.copy(alpha = 1f)

/* What the compact player and the destinations stand on, the same for both: the artwork's hue, dark, with a little of the
   artwork under it showing through; and black where the user wants black. */
val CasaColors.barSurface: Color
    get() = if (pureBlack) Color.Black else inHueOf(accent.toArgb(), BAR_TONE, BAR_MOST_CHROMA).copy(alpha = BAR_ALPHA)

/* Around that where it is black on a black page, which it would else be lost in. Null where its color sets it apart. */
val CasaColors.barOutline: Color?
    get() = if (pureBlack) text.copy(alpha = BAR_OUTLINE_ALPHA) else null
private const val BAR_OUTLINE_ALPHA = 0.26f

/* Behind the current destination, on that. */
val CasaColors.barMark: Color get() = text.copy(alpha = BAR_MARK_ALPHA)
private const val BAR_MARK_ALPHA = 0.1f

/* The current destination is opaque, so it stands apart in every theme; the focused item steps up from it. */
val CasaColors.overArtCurrent: Color get() = mix(surfaceFocused, accent, OVER_ART_CURRENT_LIGHTENING)
val CasaColors.overArtFocused: Color get() = fillFocused

/* Dark, in the accent's hue, so the music's colour reaches the whole screen. */
private fun tonalTopOf(accent: Int): Color =
    inHueOf(accent, if (Hct.fromInt(accent).chroma < GREY_CHROMA) GREY_TOP_TONE else TONAL_TOP_TONE)

/* Calm: a dark tone at the tint's full chroma would glow. */
private fun inHueOf(tint: Int, tone: Double, mostChroma: Double = TINT_MAX_CHROMA): Color =
    Hct.fromInt(tint).let { Color(Hct.from(it.hue, it.chroma.coerceAtMost(mostChroma), tone).toInt()) }

/* In sRGB, as the tokens these replace were picked and as a gradient interpolates; Compose's `lerp` mixes in
   Oklab. */
internal fun mix(from: Color, to: Color, fraction: Float) = Color(
    red = from.red + (to.red - from.red) * fraction,
    green = from.green + (to.green - from.green) * fraction,
    blue = from.blue + (to.blue - from.blue) * fraction,
    alpha = from.alpha + (to.alpha - from.alpha) * fraction,
)
