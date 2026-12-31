package com.skullpluggery.casaamp.theme

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.skullpluggery.casaamp.core.theme.ThemeColors
import com.skullpluggery.casaamp.core.theme.ThemeShapes
import com.skullpluggery.casaamp.core.theme.ThemeSpec
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ThemeMappingTest {
    private val roles = ThemeColors(
        background = 0xFF000001.toInt(),
        surface = 0xFF000002.toInt(),
        surfaceFocused = 0xFF000003.toInt(),
        text = 0xFF000004.toInt(),
        textSecondary = 0xFF000005.toInt(),
        textTertiary = 0xFF000006.toInt(),
        accent = 0xFF000007.toInt(),
        focus = 0xFF000008.toInt(),
        outline = 0xFF000009.toInt(),
        track = 0xFF00000A.toInt(),
        error = 0xFF00000B.toInt(),
        scrim = 0x8000000C.toInt(),
    )

    @Test
    fun colorsMapEveryRole() {
        val colors = casaColors(roles)
        assertEquals(
            listOf(roles.background, roles.surface, roles.surfaceFocused, roles.text, roles.textSecondary, roles.textTertiary,
                roles.accent, roles.focus, roles.outline, roles.track, roles.error, roles.scrim).map { Color(it) },
            listOf(colors.background, colors.surface, colors.surfaceFocused, colors.text, colors.textSecondary, colors.textTertiary,
                colors.accent, colors.focus, colors.outline, colors.track, colors.error, colors.scrim),
        )
        assertEquals(Color(roles.surfaceFocused), colors.fill)
    }

    @Test
    fun shapesMapFromDp() {
        val shapes = casaShapes(ThemeShapes(cardDp = 8, artDp = 16, panelDp = 24))
        assertEquals(RoundedCornerShape(8.dp), shapes.card)
        assertEquals(RoundedCornerShape(4.dp), shapes.thumb)
        assertEquals(RoundedCornerShape(16.dp), shapes.art)
        assertEquals(RoundedCornerShape(topStart = 24.dp, bottomStart = 24.dp), shapes.panel)
        assertEquals(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp), shapes.sheet)
        assertEquals(CircleShape, shapes.pill)
        assertEquals(shapes.card, shapes.bar)
        assertEquals(RoundedCornerShape(28.dp), casaShapes(ThemeShapes(cardDp = 28, artDp = 16, panelDp = 24)).card)
    }

    @Test
    fun whatStandsInABarRunsParallelToItsCorner() {
        assertEquals(8.dp, nestedCorner(outer = 16.dp, inset = 8.dp))
        assertEquals(0.dp, nestedCorner(outer = 4.dp, inset = 8.dp))
        listOf(4 to 0.dp, 12 to 4.dp, 16 to 8.dp).forEach { (card, inside) ->
            assertEquals(RoundedCornerShape(inside), casaShapes(ThemeShapes(cardDp = card, artDp = 28, panelDp = 28)).inBar)
        }
    }

    @Test
    fun theCoverInABarIsNeverRounderThanInARow() {
        val shapes = casaShapes(ThemeShapes(cardDp = 28, artDp = 28, panelDp = 28))
        assertEquals(shapes.thumb, shapes.inBar)
    }

    @Test
    fun fillsAreOpaqueStepsUpFromThePanels() {
        val colors = casaColors(roles)
        assertEquals(colors.surfaceFocused, colors.fill)
        assertTrue(colors.fillFocused != colors.fill)
        assertEquals(1f, colors.fillFocused.alpha)
    }

    @Test
    fun anotherThemeNeedsOnlyASpec() {
        val fallback = 0xFF00897B.toInt()
        val other = ThemeSpec(fallbackSeed = fallback, shapes = ThemeShapes(cardDp = 12, artDp = 20, panelDp = 32))
        val fromArtwork = artworkPalette(0xFFC62828.toInt())
        listOf(fromArtwork to fromArtwork, null to artworkPalette(fallback)).forEach { (read, expected) ->
            assertEquals(roleList(casaColors(expected)), roleList(themeColors(other, read)))
        }
        val shapes = ThemeLook(other).shapes
        assertEquals(RoundedCornerShape(12.dp), shapes.card)
        assertEquals(RoundedCornerShape(20.dp), shapes.art)
        assertEquals(RoundedCornerShape(topStart = 32.dp, bottomStart = 32.dp), shapes.panel)
    }

    private fun roleList(c: CasaColors) = listOf(c.background, c.surface, c.surfaceFocused, c.text, c.textSecondary, c.textTertiary,
        c.accent, c.focus, c.outline, c.track, c.error, c.scrim, c.fill, c.fillFocused)
}
