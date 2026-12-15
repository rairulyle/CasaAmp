package com.skullpluggery.casaamp.theme

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.unit.dp
import com.skullpluggery.casaamp.core.theme.BackdropStyle
import com.skullpluggery.casaamp.core.theme.NowPlayingStyle
import com.skullpluggery.casaamp.core.theme.SurfaceStyle
import com.skullpluggery.casaamp.core.theme.ThemeColors
import com.skullpluggery.casaamp.core.theme.ThemePalette
import com.skullpluggery.casaamp.core.theme.ThemeShapes
import com.skullpluggery.casaamp.core.theme.ThemeSpec
import com.skullpluggery.casaamp.core.theme.Themes
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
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

    private val glass = Themes.glass.let { casaColors((it.palette as ThemePalette.Fixed).colors, it.surface) }

    @Test
    fun colorsMapEveryRole() {
        val colors = casaColors(roles, SurfaceStyle.TONAL)
        assertEquals(
            listOf(roles.background, roles.surface, roles.surfaceFocused, roles.text, roles.textSecondary, roles.textTertiary,
                roles.accent, roles.focus, roles.outline, roles.track, roles.error, roles.scrim).map { Color(it) },
            listOf(colors.background, colors.surface, colors.surfaceFocused, colors.text, colors.textSecondary, colors.textTertiary,
                colors.accent, colors.focus, colors.outline, colors.track, colors.error, colors.scrim),
        )
        assertEquals(Color(roles.surfaceFocused), colors.fill)
        assertEquals(Color(roles.text).copy(alpha = 0.08f), casaColors(roles, SurfaceStyle.GLASS).fill)
    }

    /* Every token Task 2 drew with, as it was defined, next to what Glass now derives for it. */
    @Test
    fun glassThemeReproducesTodaysColors() {
        val today = mapOf(
            "background" to (Color(0xFF0B0B0F) to glass.background),
            "panel" to (Color(0xFF17171D) to glass.surface),
            "glassFallback" to (Color(0xFF17171D) to surfaceLook(SurfaceStyle.GLASS, SurfaceKind.PANEL, glass, blurAllowed = false).fill),
            "glass" to (Color.White.copy(alpha = 0.08f) to glass.fill),
            "glassFocused" to (Color.White.copy(alpha = 0.16f) to glass.fillFocused),
            "glassFocused over panel" to (Color.White.copy(alpha = 0.16f).compositeOverSrgb(Color(0xFF17171D)) to glass.surfaceFocused),
            "text" to (Color.White to glass.text),
            "textSecondary" to (Color.White.copy(alpha = 0.70f) to glass.textSecondary),
            "textTertiary" to (Color.White.copy(alpha = 0.45f) to glass.textTertiary),
            "focusRing" to (Color.White to glass.focus),
            "track" to (Color.White.copy(alpha = 0.25f) to glass.track),
            "playing" to (Color(0xFF5BD68A) to glass.accent),
            "error" to (Color(0xFFFF8A80) to glass.error),
            "scrim" to (Color.Black.copy(alpha = 0.55f) to glass.scrim),
            "glassTint" to (Color.Black.copy(alpha = 0.40f) to glass.panelTint),
            "glassEdge" to (Color.White.copy(alpha = 0.12f) to glass.outline),
            "controlGlass" to (Color.Black.copy(alpha = 0.22f) to glass.controlFill),
            "textShade" to (Color.Black to glass.shade),
            "Material scrim" to (Color.Black to glass.scrim.copy(alpha = 1f)),
        )
        today.forEach { (token, colors) -> assertEquals(colors.first, colors.second, token) }
    }

    /* The backdrop's two old literals are now derived from the roles; the result is within two levels. */
    @Test
    fun glassBackdropTonesStayWithinTwoLevelsOfTodays() {
        listOf(Color(0xFF06060C) to glass.backdropShade, Color(0xFF1B1B24) to glass.neutralTop).forEach { (today, derived) ->
            listOf(today.red to derived.red, today.green to derived.green, today.blue to derived.blue).forEach { (a, b) ->
                assertTrue(abs(a - b) * 255 <= 2.01f, "$today vs $derived")
            }
            assertEquals(1f, derived.alpha)
        }
    }

    @Test
    fun shapesMapFromDp() {
        val shapes = casaShapes(ThemeShapes(cardDp = 8, artDp = 16, panelDp = 24))
        assertEquals(RoundedCornerShape(8.dp), shapes.card)
        assertEquals(RoundedCornerShape(16.dp), shapes.art)
        assertEquals(RoundedCornerShape(topStart = 24.dp, bottomStart = 24.dp), shapes.panel)
        assertEquals(CircleShape, shapes.pill)
        assertEquals(RoundedCornerShape(28.dp), casaShapes(ThemeShapes(cardDp = 28, artDp = 16, panelDp = 24)).card)
    }

    @Test
    fun surfaceForGlassBlursOnlyWhenEffectsAllow() {
        assertTrue(surfaceLook(SurfaceStyle.GLASS, SurfaceKind.PANEL, glass, blurAllowed = true).blur)
        assertFalse(surfaceLook(SurfaceStyle.GLASS, SurfaceKind.PANEL, glass, blurAllowed = false).blur)
        assertFalse(surfaceLook(SurfaceStyle.GLASS, SurfaceKind.CONTROL, glass, blurAllowed = true).blur)
        SurfaceKind.entries.forEach { assertFalse(surfaceLook(SurfaceStyle.TONAL, it, glass, blurAllowed = true).blur) }
    }

    @Test
    fun barIsNeverBlurred() {
        SurfaceStyle.entries.forEach { style ->
            listOf(true, false).forEach { assertFalse(surfaceLook(style, SurfaceKind.BAR, glass, blurAllowed = it).blur) }
        }
        assertEquals(SurfaceLook(fill = glass.fill, edge = glass.outline, blur = false), surfaceLook(SurfaceStyle.GLASS, SurfaceKind.BAR, glass, true))
    }

    @Test
    fun tonalSurfacesAreSolidFillsFromThePalette() {
        val colors = casaColors(roles, SurfaceStyle.TONAL)
        assertEquals(colors.surface, surfaceLook(SurfaceStyle.TONAL, SurfaceKind.PANEL, colors, blurAllowed = true).fill)
        assertEquals(colors.fill, surfaceLook(SurfaceStyle.TONAL, SurfaceKind.BAR, colors, blurAllowed = true).fill)
    }

    /* Glass puts a dark backing under a translucent button; a tonal control is the filled button alone. */
    @Test
    fun aTonalControlIsTheFilledButtonAlone() {
        val colors = casaColors(roles, SurfaceStyle.TONAL)
        assertEquals(SurfaceLook.None, surfaceLook(SurfaceStyle.TONAL, SurfaceKind.CONTROL, colors, blurAllowed = true))
        assertEquals(colors.surfaceFocused, colors.fill)
        assertTrue(colors.fillFocused != colors.fill)
        assertEquals(1f, colors.fillFocused.alpha)
        assertEquals(glass.controlFill, surfaceLook(SurfaceStyle.GLASS, SurfaceKind.CONTROL, glass, blurAllowed = true).fill)
    }

    @Test
    fun aFourthThemeNeedsOnlyASpec() {
        val fourth = ThemeSpec(
            id = "fourth",
            name = "Fourth",
            palette = ThemePalette.FromArtwork(fallbackSeed = 0xFF00897B.toInt()),
            surface = SurfaceStyle.GLASS,
            backdrop = BackdropStyle.ARTWORK,
            nowPlaying = NowPlayingStyle.VINYL,
            shapes = ThemeShapes(cardDp = 12, artDp = 20, panelDp = 32),
        )
        listOf(null, 0xFFC62828.toInt()).forEach { seed ->
            val colors = themeColors(fourth, seed?.let { artworkPalette(it) })
            listOf(colors.background, colors.surface, colors.surfaceFocused, colors.text, colors.textSecondary, colors.textTertiary,
                colors.accent, colors.focus, colors.outline, colors.track, colors.error, colors.scrim, colors.fill, colors.fillFocused)
                .forEach { assertTrue(it.isSpecified) }
            assertEquals(RoundedCornerShape(12.dp), ThemeLook(fourth).shapes.card)
            SurfaceKind.entries.forEach { kind -> listOf(true, false).forEach { surfaceLook(fourth.surface, kind, colors, it) } }
        }
        assertTrue(themeColors(fourth, null).accent != themeColors(fourth, artworkPalette(0xFFC62828.toInt())).accent)
    }

    @Test
    fun theBackdropDriftsOnlyWhenAskedWithArtworkAndMotion() {
        val loading = ArtworkStatus.Loading(previous = null)
        assertTrue(backdropDrifts(wanted = true, artwork = loading, motion = true))
        assertFalse(backdropDrifts(wanted = false, artwork = loading, motion = true))
        assertFalse(backdropDrifts(wanted = true, artwork = ArtworkStatus.None, motion = true))
        assertFalse(backdropDrifts(wanted = true, artwork = loading, motion = false))
    }

    private fun Color.compositeOverSrgb(below: Color) = Color(
        red = red * alpha + below.red * (1 - alpha),
        green = green * alpha + below.green * (1 - alpha),
        blue = blue * alpha + below.blue * (1 - alpha),
    )
}
