package com.skullpluggery.casaamp.core.theme

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class ThemesTest {
    @Test
    fun idsAreUniqueAndLowerCase() {
        val ids = (Themes.all + Themes.glass).map { it.id }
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
    fun defaultIsDynamic() {
        assertEquals(Themes.dynamic, Themes.default)
        assertEquals("dynamic", Themes.default.id)
    }

    @Test
    fun theOldMaterialYouIdFallsBackToDynamic() {
        assertEquals(Themes.dynamic, Themes.byId("material-you"))
    }

    @Test
    fun dynamicAndVinylDifferOnlyInNowPlaying() {
        assertEquals(NowPlayingStyle.COVER, Themes.dynamic.nowPlaying)
        assertEquals(NowPlayingStyle.VINYL, Themes.vinyl.nowPlaying)
        assertEquals("vinyl", Themes.vinyl.id)
        assertEquals(Themes.dynamic.copy(id = Themes.vinyl.id, name = Themes.vinyl.name, nowPlaying = NowPlayingStyle.VINYL), Themes.vinyl)
    }

    @Test
    fun everyColorIsOpaqueOrDeliberatelyTranslucent() {
        (Themes.all + Themes.glass).map { it.palette }.filterIsInstance<ThemePalette.Fixed>().map { it.colors }.forEach { colors ->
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
    fun onlyDynamicAndVinylAreOffered() {
        assertEquals(listOf(Themes.dynamic, Themes.vinyl), Themes.all)
        assertEquals(Themes.dynamic, Themes.byId("dynamic"))
    }

    @Test
    fun aStoredGlassFallsBackToDynamic() {
        assertEquals(Themes.dynamic, Themes.byId("glass"))
    }

    @Test
    fun dynamicTakesItsPaletteFromTheArtwork() {
        val theme = Themes.dynamic
        assertEquals("Dynamic", theme.name)
        assertEquals(0xFF, assertIs<ThemePalette.FromArtwork>(theme.palette).fallbackSeed ushr 24)
        assertEquals(SurfaceStyle.TONAL, theme.surface)
        assertEquals(BackdropStyle.TONAL, theme.backdrop)
        assertEquals(NowPlayingStyle.COVER, theme.nowPlaying)
        assertEquals(ThemeShapes(cardDp = 16, artDp = 28, panelDp = 28), theme.shapes)
    }
}
