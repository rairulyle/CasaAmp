package com.skullpluggery.casaamp.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import com.skullpluggery.casaamp.core.theme.ThemePalette
import com.skullpluggery.casaamp.core.theme.Themes
import kotlin.test.Test
import kotlin.test.assertTrue

private val seeds = listOf(0xFFE53935, 0xFF1E88E5, 0xFFFDD835, 0xFF43A047, 0xFF8E24AA, 0xFF000000, 0xFFFFFFFF, 0xFF808080).map { it.toInt() }

private fun contrast(a: Color, b: Color): Float {
    val (light, dark) = listOf(a.luminance(), b.luminance()).sortedDescending()
    return (light + 0.05f) / (dark + 0.05f)
}

/* The brightest the hero can be under the bar, white after its light shade; pure white is checked too, for
   artwork beside the shade's band. */
private val brightestArt = Color.White.copy(red = 1 - HERO_SHADE_MAX, green = 1 - HERO_SHADE_MAX, blue = 1 - HERO_SHADE_MAX)

class BarOverHeroTest {
    private val palettes = Themes.all.flatMap { spec ->
        when (spec.palette) {
            is ThemePalette.Fixed -> listOf(spec.name to themeColors(spec, fromArtwork = null))
            is ThemePalette.FromArtwork -> (listOf(null) + seeds).map { seed -> "${spec.name} $seed" to themeColors(spec, seed?.let(::artworkPalette)) }
        }
    }

    @Test
    fun theBarsTextReadsOverTheBrightestHeroInEveryTheme() {
        palettes.forEach { (name, colors) ->
            listOf(Color.Black, brightestArt, Color.White).forEach { art ->
                val resting = colors.overArt.compositeOver(art)
                assertTrue(contrast(colors.text, resting) >= 4.5f, "$name: text on a resting item over $art")
                assertTrue(contrast(colors.textSecondary.compositeOver(resting), resting) >= 4.5f, "$name: secondary text on a resting item over $art")
                assertTrue(contrast(colors.text, colors.overArtCurrent.compositeOver(art)) >= 4.5f, "$name: text on the current item")
                assertTrue(contrast(colors.text, colors.overArtFocused.compositeOver(art)) >= 4.5f, "$name: text on the focused item")
            }
        }
    }

    @Test
    fun theCurrentItemStandsApartFromTheOthers() {
        palettes.forEach { (name, colors) ->
            val resting = colors.overArt.compositeOver(Color.Black)
            assertTrue(contrast(colors.overArtCurrent.compositeOver(Color.Black), resting) >= 1.5f, "$name: current against resting")
        }
    }
}
