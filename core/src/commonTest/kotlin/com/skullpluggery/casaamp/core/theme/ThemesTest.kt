package com.skullpluggery.casaamp.core.theme

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ThemesTest {
    @Test
    fun idsAreUniqueAndLowerCase() {
        val ids = Themes.all.map { it.id }
        assertEquals(ids.distinct(), ids)
        ids.forEach { assertEquals(it.lowercase(), it) }
        assertTrue(ids.none { it.isBlank() })
    }

    @Test
    fun byIdFallsBackToTheDefault() {
        Themes.all.forEach { assertEquals(it, Themes.byId(it.id)) }
        assertEquals(Themes.default, Themes.byId("no-such-theme"))
        assertEquals(Themes.default, Themes.byId(""))
    }

    @Test
    fun defaultIsGlass() {
        assertEquals(Themes.glass, Themes.default)
        assertEquals("glass", Themes.default.id)
        assertEquals(Themes.default, Themes.all.first())
    }

    @Test
    fun glassAndVinylDifferOnlyInNowPlaying() {
        assertEquals(NowPlayingStyle.COVER, Themes.glass.nowPlaying)
        assertEquals(NowPlayingStyle.VINYL, Themes.vinyl.nowPlaying)
        assertEquals("vinyl", Themes.vinyl.id)
        assertEquals(Themes.glass.copy(id = Themes.vinyl.id, name = Themes.vinyl.name, nowPlaying = NowPlayingStyle.VINYL), Themes.vinyl)
    }

    @Test
    fun everyColorIsOpaqueOrDeliberatelyTranslucent() {
        Themes.all.map { it.palette }.filterIsInstance<ThemePalette.Fixed>().map { it.colors }.forEach { colors ->
            listOf(colors.background, colors.surface, colors.surfaceFocused, colors.text, colors.focus, colors.accent, colors.error).forEach {
                assertEquals(0xFF, it ushr 24, "0x${it.toUInt().toString(16)} is not opaque")
            }
        }
    }

    @Test
    fun glassKeepsTheLookItWasBuiltWith() {
        val glass = Themes.glass
        assertEquals(SurfaceStyle.GLASS, glass.surface)
        assertEquals(BackdropStyle.ARTWORK, glass.backdrop)
        assertEquals(ThemeShapes(cardDp = 8, artDp = 16, panelDp = 24), glass.shapes)
        assertEquals("Glass", glass.name)
        assertEquals("Vinyl", Themes.vinyl.name)
    }

    @Test
    fun materialYouIsListedThird() {
        assertEquals(listOf(Themes.glass, Themes.vinyl, Themes.materialYou), Themes.all)
        assertEquals(Themes.materialYou, Themes.byId("material-you"))
    }

    @Test
    fun materialYouTakesItsPaletteFromTheArtwork() {
        val theme = Themes.materialYou
        assertEquals("Material You", theme.name)
        assertTrue(theme.palette is ThemePalette.FromArtwork)
        assertEquals(0xFF, (theme.palette as ThemePalette.FromArtwork).fallbackSeed ushr 24)
        assertEquals(SurfaceStyle.TONAL, theme.surface)
        assertEquals(BackdropStyle.TONAL, theme.backdrop)
        assertEquals(NowPlayingStyle.COVER, theme.nowPlaying)
        assertEquals(ThemeShapes(cardDp = 16, artDp = 28, panelDp = 28), theme.shapes)
    }
}
