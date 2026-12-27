package com.skullpluggery.casaamp.core.theme

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class ThemesTest {
    @Test
    fun glassKeepsTheLookItWasBuiltWithAndIsOpaqueWhereItMustBe() {
        val glass = Themes.glass
        assertEquals(SurfaceStyle.GLASS, glass.surface)
        assertEquals(BackdropStyle.ARTWORK, glass.backdrop)
        assertEquals(ThemeShapes(cardDp = 8, artDp = 16, panelDp = 24), glass.shapes)
        val colors = assertIs<ThemePalette.Fixed>(glass.palette).colors
        listOf(colors.background, colors.surface, colors.surfaceFocused, colors.text, colors.focus, colors.accent, colors.error).forEach {
            assertEquals(0xFF, it ushr 24, "0x${it.toUInt().toString(16)} is not opaque")
        }
    }

    @Test
    fun dynamicTakesItsPaletteFromTheArtwork() {
        val theme = Themes.dynamic
        assertEquals(0xFF, assertIs<ThemePalette.FromArtwork>(theme.palette).fallbackSeed ushr 24)
        assertEquals(SurfaceStyle.TONAL, theme.surface)
        assertEquals(BackdropStyle.TONAL, theme.backdrop)
        assertEquals(ThemeShapes(cardDp = 16, artDp = 28, panelDp = 28), theme.shapes)
    }
}
