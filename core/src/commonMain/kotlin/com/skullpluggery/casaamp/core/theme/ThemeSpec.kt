package com.skullpluggery.casaamp.core.theme

/* A theme is data: it picks from what the app can draw, and the `theme` module turns it into Compose.
   Screens branch on these fields, never on `id`. */
data class ThemeSpec(
    val id: String,
    val name: String,
    val palette: ThemePalette,
    val surface: SurfaceStyle,
    val backdrop: BackdropStyle,
    val nowPlaying: NowPlayingStyle,
    val shapes: ThemeShapes,
)

sealed interface ThemePalette {
    data class Fixed(val colors: ThemeColors) : ThemePalette

    data class FromArtwork(val fallbackSeed: Int) : ThemePalette
}

/* Colours as ARGB. */
data class ThemeColors(
    val background: Int,
    val surface: Int,
    val surfaceFocused: Int,
    val text: Int,
    val textSecondary: Int,
    val textTertiary: Int,
    val accent: Int,
    val focus: Int,
    val outline: Int,
    val track: Int,
    val error: Int,
    val scrim: Int,
)

enum class SurfaceStyle { GLASS, TONAL }

enum class BackdropStyle { ARTWORK, TONAL }

enum class NowPlayingStyle { COVER, VINYL }

data class ThemeShapes(val cardDp: Int, val artDp: Int, val panelDp: Int)
