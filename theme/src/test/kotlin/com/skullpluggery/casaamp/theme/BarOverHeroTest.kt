package com.skullpluggery.casaamp.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import com.skullpluggery.casaamp.core.theme.ColorSource
import com.skullpluggery.casaamp.core.theme.Themes
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private val seeds = listOf(0xFFE53935, 0xFF1E88E5, 0xFFFDD835, 0xFF43A047, 0xFF8E24AA, 0xFF000000, 0xFFFFFFFF, 0xFF808080).map { it.toInt() }

private fun contrast(a: Color, b: Color): Float {
    val (light, dark) = listOf(a.luminance(), b.luminance()).sortedDescending()
    return (light + 0.05f) / (dark + 0.05f)
}

/* The hero is not shaded under the bar: the items' backings alone keep the text readable over pure white art. */
class BarOverHeroTest {
    private val palettes = (listOf(null) + seeds).map { seed -> "seed $seed" to themeColors(Themes.dynamic, seed?.let(::artworkPalette)) }

    @Test
    fun onlyABlackBarHasAnOutline() = seeds.map(::artworkPalette).forEach { music ->
        assertNull(themeColors(Themes.dynamic, music).barOutline)
        val line = assertNotNull(themeColors(Themes.dynamic, music, ColorSource.OLED_BLACK).barOutline)
        assertTrue(line.alpha in 0.2f..0.3f && line.copy(alpha = 1f).luminance() > 0.7f, "$line")
    }

    @Test
    fun theBarsTextReadsOverTheBrightestHeroInEveryPalette() {
        palettes.forEach { (name, colors) ->
            listOf(Color.Black, Color.White).forEach { art ->
                val resting = colors.overArt.compositeOver(art)
                assertTrue(contrast(colors.text, resting) >= 4.5f, "$name: text on a resting item over $art")
                assertTrue(contrast(colors.textSecondary.compositeOver(resting), resting) >= 4.5f, "$name: secondary text on a resting item over $art")
                assertTrue(contrast(colors.text, colors.overArtCurrent.compositeOver(art)) >= 4.5f, "$name: text on the current item")
                assertTrue(contrast(colors.textSecondary.compositeOver(colors.overArtCurrent), colors.overArtCurrent) >= 4.5f, "$name: the compact player's second line")
                assertTrue(contrast(colors.text, colors.overArtFocused.compositeOver(art)) >= 4.5f, "$name: text on the focused item")
            }
        }
    }

    @Test
    fun everyWordOfAMessageReadsOnItsSurface() {
        (palettes + ("black" to oledBlackColors)).forEach { (name, colors) ->
            assertEquals(1f, colors.overArtCurrent.alpha, name)
            listOf(colors.text, colors.textSecondary, colors.error).forEach { assertTrue(contrast(it.compositeOver(colors.overArtCurrent), colors.overArtCurrent) >= 4.5f, "$name: $it") }
        }
    }

    @Test
    fun theBarsWordsAndIconsReadOverAnyPage() {
        palettes.forEach { (name, colors) ->
            listOf(Color.Black, Color.White).forEach { page ->
                val bar = colors.barSurface.compositeOver(page)
                assertTrue(contrast(colors.text, bar) >= 4.5f, "$name over $page")
                assertTrue(contrast(colors.textSecondary, bar) >= 4.5f, "$name: the compact player's second line over $page")
                assertTrue(contrast(colors.text.copy(alpha = 0.7f).compositeOver(bar), bar) >= 3f, "$name: a destination over $page")
                assertTrue(contrast(colors.text, colors.barMark.compositeOver(bar)) >= 4.5f, "$name: the current destination over $page")
            }
        }
    }

    @Test
    fun theBarsTakeTheMusicsColorsAndAreBlackOnlyWhereTheUserWantsBlack() {
        val music = listOf(0xFFE53935, 0xFF1E88E5, 0xFF43A047).map { artworkPalette(it.toInt()) }
        assertEquals(music.size, music.map { themeColors(Themes.dynamic, it).barSurface }.toSet().size)
        music.forEach { assertEquals(Color.Black, themeColors(Themes.dynamic, it, ColorSource.OLED_BLACK).barSurface) }
    }

    @Test
    fun theCurrentItemStandsApartFromTheOthers() {
        palettes.forEach { (name, colors) ->
            val resting = colors.overArt.compositeOver(Color.Black)
            assertTrue(contrast(colors.overArtCurrent.compositeOver(Color.Black), resting) >= 1.5f, "$name: current against resting")
        }
    }
}
