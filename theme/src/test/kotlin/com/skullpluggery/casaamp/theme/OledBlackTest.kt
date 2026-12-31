package com.skullpluggery.casaamp.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import com.skullpluggery.casaamp.core.theme.ColorSource
import com.skullpluggery.casaamp.core.theme.Themes
import java.lang.reflect.Modifier
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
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

    /* Read from the class, so that a role added later is checked too. */
    private fun rolesOf(colors: CasaColors): Map<String, Color> = CasaColors::class.java.declaredFields
        .filter { it.type == Long::class.javaPrimitiveType && !Modifier.isStatic(it.modifiers) }
        .associate { field -> field.name to Color(field.apply { isAccessible = true }.getLong(colors).toULong()) }

    private fun assertNeutral(name: String, color: Color) = assertTrue(color.red == color.green && color.green == color.blue, "$name is $color")

    @Test
    fun nothingButTheArtworkHasAColor() = palettes.forEach { colors ->
        val roles = rolesOf(colors)
        assertTrue(roles.keys.containsAll(listOf("accent", "error", "fillFocused", "tonalTop")), "${roles.keys}")
        val derived = mapOf("shade" to colors.shade, "barSurface" to colors.barSurface, "barOutline" to colors.barOutline!!, "barMark" to colors.barMark, "overArtCurrent" to colors.overArtCurrent, "overArtFocused" to colors.overArtFocused, "off" to colors.off)
        (roles + derived).forEach { (name, color) -> assertNeutral(name, color) }
    }

    @Test
    fun theArtworkChangesNothing() = assertEquals(1, palettes.distinct().size)

    @Test
    fun whatIsOnStandsApartFromWhatIsOff() = palettes.forEach { colors ->
        assertEquals(Color.White, colors.accent)
        assertTrue(contrast(colors.accent, colors.off) >= 1.5f)
        assertTrue(contrast(colors.off, colors.fillFocused) >= 4.5f)
    }

    @Test
    fun whatHasAColorOfItsOwnLosesItsHueAndKeepsItsLightness() {
        val blue = Color(0xFF1E88E5)
        palettes.forEach { colors ->
            assertNeutral("blue", colors.own(blue))
            assertEquals(blue.luminance(), colors.own(blue).luminance(), 0.02f)
            assertEquals(0.5f, colors.own(blue.copy(alpha = 0.5f)).alpha, 0.01f)
        }
        artwork.map { themeColors(Themes.dynamic, it) }.forEach { colors ->
            assertEquals(blue, colors.own(blue))
            assertEquals(colors.text, colors.off)
            assertNull(colors.ownFilter)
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
