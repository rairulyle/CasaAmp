package com.skullpluggery.casaamp.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.times
import com.materialkolor.hct.Hct
import com.skullpluggery.casaamp.core.theme.Themes
import kotlin.test.Test
import kotlin.test.assertTrue

private fun contrast(a: Color, b: Color): Float {
    val (light, dark) = listOf(a.luminance(), b.luminance()).sortedDescending()
    return (light + 0.05f) / (dark + 0.05f)
}

private val seeds = (0 until 24).map { Hct.from(it * 15.0, 48.0, 50.0).toInt() } + listOf(0xFF000000, 0xFFFFFFFF, 0xFF808080).map { it.toInt() }

/* The badges keep their own colours in every theme, so they are checked against every fill a theme puts text on. */
class QualityBadgeTest {
    private val palettes = (listOf(null) + seeds).map { seed -> "seed $seed" to themeColors(Themes.dynamic, seed?.let(::artworkPalette)) }

    private fun CasaColors.textFills(): List<Color> =
        listOf(background, surface, surfaceFocused, fill.compositeOver(surface), fillFocused.compositeOver(surface), tonalTop, shade)

    @Test
    fun theBadgeAfterTextIsNoHigherThanItsLettersAtAnySizeOfTheFont() {
        listOf(0.85f, 1f, 1.3f, 2f).flatMap { scale -> listOf(CasaType.caption, CasaType.body).map { it to it.fontSize.value.dp * scale } }.forEach { (style, size) ->
            val height = inlineBadgeHeight(size)
            assertTrue(height <= size * 0.72f && height >= size * 0.5f, "$height in $size of $style")
        }
        assertTrue(contrast(QualityBadgeColors.goldText, QualityBadgeColors.silverEdge) >= 7f)
    }

    @Test
    fun theGoldBadgesLetteringReadsOnItsFill() {
        assertTrue(contrast(QualityBadgeColors.goldText, QualityBadgeColors.goldFill) >= 7f)
    }

    @Test
    fun theGoldBadgeStandsOutOnDarkFillsAndItsEdgeOnTheBrightestArt() {
        palettes.forEach { (name, colors) ->
            colors.textFills().forEach { under ->
                assertTrue(contrast(QualityBadgeColors.goldFill, under) >= 3f, "$name: gold on $under")
            }
        }
        assertTrue(contrast(QualityBadgeColors.goldEdge, Color.White) >= 3f)
    }

    @Test
    fun theSilverBadgeReadsWhereverSecondaryTextDoes() {
        palettes.forEach { (name, colors) ->
            colors.textFills().forEach { under ->
                val secondary = colors.textSecondary.compositeOver(under)
                assertTrue(contrast(QualityBadgeColors.silverText, under) >= 4.5f, "$name: silver lettering on $under")
                assertTrue(contrast(QualityBadgeColors.silverText, under) >= contrast(secondary, under), "$name: silver is quieter than secondary text on $under")
                assertTrue(contrast(QualityBadgeColors.silverEdge, under) >= 3f, "$name: silver edge on $under")
            }
        }
    }
}
