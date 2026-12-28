package com.skullpluggery.casaamp.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import com.skullpluggery.casaamp.core.theme.ColorSource
import com.skullpluggery.casaamp.core.theme.Themes
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class OledBlackTest {
    private val artwork = listOf(0xFFE53935, 0xFF1E88E5, 0xFFFDD835, 0xFF43A047, 0xFF8E24AA, 0xFF000000, 0xFFFFFFFF, 0xFF808080)
        .map { artworkPalette(it.toInt()) }
    private val palettes = (listOf(null) + artwork).map { themeColors(Themes.dynamic, it, ColorSource.OLED_BLACK) }

    private fun contrast(a: Color, b: Color): Float {
        val (light, dark) = listOf(a.luminance(), b.luminance()).sortedDescending()
        return (light + 0.05f) / (dark + 0.05f)
    }

    @Test
    fun backgroundsAreExactlyBlackAndTheFocusRingExactlyWhite() {
        palettes.forEach { colors ->
            listOf(colors.background, colors.surface, colors.tonalTop, colors.shade).forEach { assertEquals(Color.Black, it) }
            assertEquals(TonalTones(Color.Black, Color.Black), tonalTones(colors))
            assertEquals(Color.White, colors.focus)
        }
    }

    @Test
    fun onlyTheAccentComesFromTheArtwork() {
        artwork.forEach { palette ->
            assertEquals(Color(palette.accent), themeColors(Themes.dynamic, palette, ColorSource.OLED_BLACK).accent)
        }
        palettes.forEach { colors ->
            listOf(colors.fill, colors.fillFocused, colors.overArt, colors.overArtCurrent, colors.text, colors.textSecondary, colors.textTertiary, colors.outline, colors.track).forEach {
                assertTrue(maxOf(it.red, it.green, it.blue) - minOf(it.red, it.green, it.blue) < 0.01f, "$it is not neutral")
            }
        }
    }

    @Test
    fun textReadsOnEverySurface() {
        palettes.forEach { colors ->
            listOf(colors.background, colors.surface, colors.fill, colors.fillFocused).forEach { under ->
                listOf(colors.text, colors.textSecondary, colors.textTertiary).forEach { assertTrue(contrast(it, under) >= 4.5f, "$it on $under") }
            }
            assertTrue(contrast(colors.error, colors.surface) >= 4.5f)
        }
    }

    @Test
    fun theBarsTextReadsOverTheBrightestHero() {
        palettes.forEach { colors ->
            val resting = colors.overArt.compositeOver(Color.White)
            listOf(colors.text, colors.textSecondary).forEach { assertTrue(contrast(it, resting) >= 4.5f, "$it on $resting") }
            listOf(colors.overArtCurrent, colors.overArtFocused).forEach { assertTrue(contrast(colors.text, it) >= 4.5f, "text on $it") }
        }
    }

    @Test
    fun controlsStandApartFromTheBlackBehindThem() {
        palettes.forEach { colors ->
            val resting = colors.overArt.compositeOver(Color.Black)
            assertTrue(contrast(colors.fill, Color.Black) >= 1.15f)
            assertTrue(contrast(resting, Color.Black) >= 1.1f)
            assertTrue(contrast(colors.fillFocused, colors.fill) >= 1.15f)
            assertTrue(contrast(colors.overArtCurrent, resting) >= 1.5f)
            assertTrue(contrast(colors.outline, colors.surface) >= 1.5f)
        }
    }
}
