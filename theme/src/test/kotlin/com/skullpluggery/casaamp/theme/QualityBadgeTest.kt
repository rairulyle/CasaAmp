package com.skullpluggery.casaamp.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import com.materialkolor.hct.Hct
import com.skullpluggery.casaamp.core.theme.ColorSource
import com.skullpluggery.casaamp.core.theme.Themes
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private fun contrast(a: Color, b: Color): Float {
    val (light, dark) = listOf(a.luminance(), b.luminance()).sortedDescending()
    return (light + 0.05f) / (dark + 0.05f)
}

private val seeds = (0 until 24).map { Hct.from(it * 15.0, 48.0, 50.0).toInt() } + listOf(0xFF000000, 0xFFFFFFFF, 0xFF808080).map { it.toInt() }

/* The badges keep their own colors over any artwork, so they are checked against every fill a theme puts text on. */
class QualityBadgeTest {
    private val palettes = (listOf(null) + seeds).map { seed -> "seed $seed" to themeColors(Themes.dynamic, seed?.let(::artworkPalette)) } +
        ("black" to themeColors(Themes.dynamic, null, ColorSource.OLED_BLACK))

    private fun CasaColors.textFills(): List<Color> =
        listOf(background, surface, surfaceFocused, fill.compositeOver(surface), fillFocused.compositeOver(surface), tonalTop, shade)

    @Test
    fun theBadgeAfterTextIsNoHigherThanItsLettersAtAnySizeOfTheFont() {
        listOf(0.85f, 1f, 1.3f, 2f).flatMap { scale -> listOf(CasaType.caption, CasaType.body).map { it to it.fontSize.value.dp * scale } }.forEach { (style, size) ->
            val height = inlineBadgeHeight(size)
            assertTrue(height <= size * 0.72f && height >= size * 0.5f, "$height in $size of $style")
        }
        palettes.forEach { (name, colors) -> assertTrue(contrast(colors.badges.goldText, colors.badges.silverEdge) >= 7f, name) }
    }

    @Test
    fun theGoldBadgesLetteringReadsOnItsFill() {
        palettes.forEach { (name, colors) -> assertTrue(contrast(colors.badges.goldText, colors.badges.goldFill) >= 7f, name) }
    }

    @Test
    fun theGoldBadgeStandsOutOnDarkFillsAndItsEdgeOnTheBrightestArt() {
        palettes.forEach { (name, colors) ->
            colors.textFills().forEach { under ->
                assertTrue(contrast(colors.badges.goldFill, under) >= 3f, "$name: gold on $under")
            }
        }
        palettes.forEach { (name, colors) -> assertTrue(contrast(colors.badges.goldEdge, Color.White) >= 3f, name) }
    }

    @Test
    fun theSilverBadgeReadsWhereverSecondaryTextDoes() {
        palettes.forEach { (name, colors) ->
            colors.textFills().forEach { under ->
                val secondary = colors.textSecondary.compositeOver(under)
                assertTrue(contrast(colors.badges.silverText, under) >= 4.5f, "$name: silver lettering on $under")
                assertTrue(contrast(colors.badges.silverText, under) >= contrast(secondary, under), "$name: silver is quieter than secondary text on $under")
                assertTrue(contrast(colors.badges.silverEdge, under) >= 3f, "$name: silver edge on $under")
            }
        }
    }

    @Test
    fun withoutColorTheTwoBadgesAreGrayAndDifferInBrightness() {
        val badges = palettes.last().second.badges
        listOf(badges.goldFill, badges.goldEdge, badges.goldText, badges.silverEdge, badges.silverText).forEach {
            assertEquals(it.red, it.green)
            assertEquals(it.green, it.blue)
        }
        assertTrue(contrast(badges.goldFill, badges.silverEdge) >= 2f)
    }
}
