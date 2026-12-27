package com.skullpluggery.casaamp.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import com.materialkolor.hct.Hct
import kotlin.math.max
import kotlin.math.min
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LyricContrastTest {
    private fun contrast(text: Color, behind: Color): Double {
        val drawn = text.compositeOver(behind).luminance()
        val back = behind.luminance()
        return (max(drawn, back) + 0.05) / (min(drawn, back) + 0.05)
    }

    @Test
    fun overADarkBackdropNearLinesKeepTheDesignsFiftyFivePercent() {
        assertEquals(0.55f, nearAlpha(Color.White, Color.Black))
    }

    @Test
    fun nearLinesAreNoBrighterThanTheyNeedToBe() {
        val behind = Color(0.35f, 0.35f, 0.35f)
        val near = nearAlpha(Color.White, behind)
        assertTrue(near > 0.55f)
        assertTrue(contrast(Color.White.copy(alpha = near), behind) >= 4.5)
        assertTrue(contrast(Color.White.copy(alpha = near - 0.02f), behind) < 4.5)
    }

    @Test
    fun everyPaletteReads() {
        val seeds = (0 until 24).map { Hct.from(it * 15.0, 48.0, 50.0).toInt() } + listOf(0xFF000000, 0xFFFFFFFF, 0xFF808080).map { it.toInt() }
        seeds.forEach { seed ->
            val colors = casaColors(artworkPalette(seed))
            val near = nearAlpha(colors.text, colors.tonalTop)
            assertTrue(contrast(colors.text, colors.tonalTop) >= 4.5, "current, seed $seed")
            assertTrue(contrast(colors.text.copy(alpha = near), colors.tonalTop) >= 4.5, "near at $near, seed $seed")
        }
    }
}
