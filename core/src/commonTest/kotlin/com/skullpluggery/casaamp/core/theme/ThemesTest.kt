package com.skullpluggery.casaamp.core.theme

import kotlin.test.Test
import kotlin.test.assertEquals

class ThemesTest {
    @Test
    fun dynamicFallsBackToAnOpaqueSeed() {
        assertEquals(0xFF, Themes.dynamic.fallbackSeed ushr 24)
        assertEquals(ThemeShapes(cardDp = 16, artDp = 28, panelDp = 28), Themes.dynamic.shapes)
    }
}
