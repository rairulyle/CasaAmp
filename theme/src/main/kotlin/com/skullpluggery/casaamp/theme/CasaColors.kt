package com.skullpluggery.casaamp.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.toArgb
import com.materialkolor.hct.Hct
import com.skullpluggery.casaamp.core.theme.SurfaceStyle
import com.skullpluggery.casaamp.core.theme.ThemeColors

private const val FILL_ALPHA = 0.08f
private const val FILL_FOCUSED_ALPHA = 0.16f
private const val PANEL_TINT_ALPHA = 0.40f
private const val CONTROL_FILL_ALPHA = 0.22f
private const val OVER_ART_ALPHA = 0.7f
private const val OVER_ART_CURRENT_LIGHTENING = 0.1f
private const val BACKDROP_SHADE_DARKENING = 0.3f
private const val NEUTRAL_TOP_LIGHTENING = 0.025f
private const val FOCUSED_TONE_STEP = 7.0
private const val TONAL_TOP_TONE = 16.0

/* Without a hue the same tone is plain grey, and a black cover on it looks like a hole. */
private const val GREY_TOP_TONE = 11.0
private const val GREY_CHROMA = 5.0
private const val TINT_MAX_CHROMA = 24.0

/* The palette's roles as Compose colours. `fill` and `fillFocused` are the resting and focused fill of
   controls, chips and placeholders: translucent text over glass, so the backdrop shows through; with tonal
   surfaces, `surfaceFocused`, a step above panels, and focused, the accent's hue a few tones lighter and
   softened, which keeps every text role at 4.5:1 on it. */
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
)

internal fun casaColors(colors: ThemeColors, surface: SurfaceStyle): CasaColors {
    val text = Color(colors.text)
    val surfaceColor = Color(colors.surface)
    val surfaceFocused = Color(colors.surfaceFocused)
    return CasaColors(
        background = Color(colors.background),
        surface = surfaceColor,
        surfaceFocused = surfaceFocused,
        text = text,
        textSecondary = Color(colors.textSecondary),
        textTertiary = Color(colors.textTertiary),
        accent = Color(colors.accent),
        focus = Color(colors.focus),
        outline = Color(colors.outline),
        track = Color(colors.track),
        error = Color(colors.error),
        scrim = Color(colors.scrim),
        fill = when (surface) {
            SurfaceStyle.GLASS -> text.copy(alpha = FILL_ALPHA)
            SurfaceStyle.TONAL -> surfaceFocused
        },
        fillFocused = when (surface) {
            SurfaceStyle.GLASS -> text.copy(alpha = FILL_FOCUSED_ALPHA)
            SurfaceStyle.TONAL -> inAccentHue(colors.accent, Hct.fromInt(colors.surfaceFocused).tone + FOCUSED_TONE_STEP)
        },
    )
}

/* Tones the theme's own pieces derive from the roles, so a palette whose dark is not black still works. */
internal val CasaColors.shade: Color get() = scrim.copy(alpha = 1f)
internal val CasaColors.panelTint: Color get() = shade.copy(alpha = PANEL_TINT_ALPHA)
internal val CasaColors.controlFill: Color get() = shade.copy(alpha = CONTROL_FILL_ALPHA)
internal val CasaColors.backdropShade: Color get() = mix(background, shade, BACKDROP_SHADE_DARKENING)
internal val CasaColors.neutralTop: Color get() = mix(surface, text.copy(alpha = 1f), NEUTRAL_TOP_LIGHTENING)

/* Backings for what sits over the hero (the top bar's items), dark enough behind the bar's text whatever
   artwork lies under them. The current destination is opaque, so it stands apart in every theme; the
   focused item steps up from it. */
val CasaColors.overArt: Color get() = shade.copy(alpha = OVER_ART_ALPHA)
val CasaColors.overArtCurrent: Color get() = mix(surfaceFocused, text.copy(alpha = 1f), OVER_ART_CURRENT_LIGHTENING)
val CasaColors.overArtFocused: Color get() = fillFocused.compositeOver(overArtCurrent)

/* The top of a tonal backdrop: dark, in the accent's hue, so the music's colour reaches the whole screen. */
internal val CasaColors.tonalTop: Color
    get() = accent.toArgb().let { inAccentHue(it, if (Hct.fromInt(it).chroma < GREY_CHROMA) GREY_TOP_TONE else TONAL_TOP_TONE) }

/* Calm: a dark tone at the accent's full chroma would glow. */
private fun inAccentHue(accent: Int, tone: Double): Color =
    Hct.fromInt(accent).let { Color(Hct.from(it.hue, it.chroma.coerceAtMost(TINT_MAX_CHROMA), tone).toInt()) }

/* In sRGB, as the tokens these replace were picked and as a gradient interpolates; Compose's `lerp` mixes in
   Oklab. */
internal fun mix(from: Color, to: Color, fraction: Float) = Color(
    red = from.red + (to.red - from.red) * fraction,
    green = from.green + (to.green - from.green) * fraction,
    blue = from.blue + (to.blue - from.blue) * fraction,
    alpha = from.alpha + (to.alpha - from.alpha) * fraction,
)
