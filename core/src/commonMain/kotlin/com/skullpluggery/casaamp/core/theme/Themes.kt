package com.skullpluggery.casaamp.core.theme

object Themes {
    private val dark = ThemeColors(
        background = 0xFF0B0B0F.toInt(),
        surface = 0xFF17171D.toInt(),
        surfaceFocused = 0xFF3C3C41.toInt(),
        text = 0xFFFFFFFF.toInt(),
        textSecondary = 0xB3FFFFFF.toInt(),
        textTertiary = 0x73FFFFFF,
        accent = 0xFF5BD68A.toInt(),
        focus = 0xFFFFFFFF.toInt(),
        outline = 0x1FFFFFFF,
        track = 0x40FFFFFF,
        error = 0xFFFF8A80.toInt(),
        scrim = 0x8C000000.toInt(),
    )

    val glass = ThemeSpec(
        id = "glass",
        name = "Glass",
        palette = ThemePalette.Fixed(dark),
        surface = SurfaceStyle.GLASS,
        backdrop = BackdropStyle.ARTWORK,
        nowPlaying = NowPlayingStyle.COVER,
        shapes = ThemeShapes(cardDp = 8, artDp = 16, panelDp = 24),
    )

    val vinyl = glass.copy(id = "vinyl", name = "Vinyl", nowPlaying = NowPlayingStyle.VINYL)

    /* Material 3's baseline seed, for the first moment and for tracks with no artwork. */
    val dynamic = ThemeSpec(
        id = "dynamic",
        name = "Dynamic",
        palette = ThemePalette.FromArtwork(fallbackSeed = 0xFF6750A4.toInt()),
        surface = SurfaceStyle.TONAL,
        backdrop = BackdropStyle.TONAL,
        nowPlaying = NowPlayingStyle.COVER,
        shapes = ThemeShapes(cardDp = 16, artDp = 28, panelDp = 28),
    )

    /* The themes offered. Glass stays defined, and Vinyl is built from it, but it is not offered for now: a stored
       choice of it falls back to the default. */
    val all: List<ThemeSpec> = listOf(dynamic, vinyl)

    val default: ThemeSpec = dynamic

    fun byId(id: String): ThemeSpec = all.firstOrNull { it.id == id } ?: default
}
