package com.skullpluggery.casaamp.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.skullpluggery.casaamp.core.theme.ColorSource
import com.skullpluggery.casaamp.core.theme.Themes
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CoverStageTest {
    private val upright = CoverPlace(width = 1f, height = 0.5f)
    private val sideways = CoverPlace(width = 0.45f, height = 1f)
    private val white = 0xFFFFFFFF.toInt()
    private val black = 0xFF000000.toInt()
    private val red = 0xFFE01020.toInt()

    private val covers = mapOf(
        "white" to filled { _, _ -> white },
        "black" to filled { _, _ -> black },
        "red" to filled { _, _ -> red },
        "yellow" to filled { _, _ -> 0xFFFFEE00.toInt() },
        "striped" to filled { x, _ -> if (x / 8 % 2 == 0) white else black },
        "half" to filled { _, y -> if (y < 48) white else black },
    )

    private val palettes = covers.values.map { artworkPalette(seedOf(it.argb)) }.flatMap { palette -> ColorSource.entries.map { themeColors(Themes.dynamic, palette, it) } }

    private fun filled(color: (Int, Int) -> Int) = Pixels(IntArray(96 * 96) { color(it % 96, it / 96) }, 96, 96)

    private fun contrast(a: Color, b: Color): Float {
        val (light, dark) = listOf(a.luminance(), b.luminance()).sortedDescending()
        return (light + 0.05f) / (dark + 0.05f)
    }

    private fun surfaceOf(cover: Pixels, place: CoverPlace = upright) = bakeSurface(cover, place, aspect = if (place == upright) 0.45f else 2.2f)

    @Test
    fun everyTextColorReadsAnywhereOnTheSurfaceOfAnyCover() {
        covers.forEach { (name, cover) ->
            listOf(upright, sideways).forEach { place ->
                val brightest = Color(surfaceOf(cover, place).argb.maxBy { Color(it).luminance() })
                palettes.forEach { colors ->
                    listOf(colors.text, colors.textSecondary, colors.textTertiary).forEach { assertTrue(contrast(it, brightest) >= 4.5f, "$it on $brightest, $name") }
                }
            }
        }
    }

    @Test
    fun theSurfaceIsOpaqueAndKeepsTheCoversOwnColor() {
        covers.values.forEach { cover -> assertTrue(surfaceOf(cover).argb.all { it ushr 24 == 0xFF }) }
        assertEquals(setOf(black), surfaceOf(covers.getValue("black")).argb.toSet())
        val onRed = Color(surfaceOf(covers.getValue("red")).argb.first())
        assertTrue(onRed.red > 0.3f && onRed.red > onRed.green * 3 && onRed.red > onRed.blue * 2, "$onRed")
    }

    /* Bright parts stay brighter than dark ones, and dark ones are hardly touched. */
    @Test
    fun aDarkToneStaysAndABrightOneNearsTheCap() {
        val tones = (0..100).map { surfaceTone(it.toFloat()) }
        assertEquals(tones.sorted(), tones)
        assertEquals(0f, tones.first())
        assertTrue(tones[5] > 4f)
        assertTrue(tones.last() < SURFACE_BRIGHTEST_TONE)
    }

    /* No line anywhere: neighbors on the surface differ by less than the eye picks out. */
    @Test
    fun theSurfaceHasNoEdge() {
        covers.forEach { (name, cover) ->
            listOf(upright, sideways).forEach { place ->
                val surface = surfaceOf(cover, place)
                val rows = surface.argb.toList().chunked(surface.width)
                val steps = rows.flatMap { row -> row.zipWithNext { a, b -> abs((a and 0xFF) - (b and 0xFF)) } } +
                    rows.zipWithNext().flatMap { (above, below) -> above.zip(below) { a, b -> abs((a and 0xFF) - (b and 0xFF)) } }
                assertTrue(steps.max() <= 3, "${steps.max()} on $name")
            }
        }
    }

    @Test
    fun theSurfaceHasTheWindowsShapeAndIsSmall() {
        val short = SURFACE_PX * SURFACE_ENLARGED
        assertEquals(short to short * 2, bakeSurface(covers.getValue("red"), upright, aspect = 0.5f).let { it.width to it.height })
        assertEquals(short * 2 to short, bakeSurface(covers.getValue("red"), sideways, aspect = 2f).let { it.width to it.height })
    }

    /* Under the cover the surface lines up with it; past the cover's end it turns back. */
    @Test
    fun pastTheCoversEndTheSurfaceMirrorsIt() {
        listOf(0f to 0f, 0.75f to 0.75f, 1f to 1f, 1.25f to 0.75f, 2f to 0f, 2.25f to 0.25f).forEach { (at, expected) -> assertEquals(expected, mirrored(at), 1e-5f, "at $at") }
    }

    @Test
    fun theCoverMeltsOnlyTowardTheTextAndIsGoneWhereItStarts() {
        listOf(0f, 0.5f, 1f).forEach { x ->
            assertEquals(1f, coverFadeAlpha(x, MELT_FROM, FadeShape.BELOW))
            assertEquals(0f, coverFadeAlpha(x, 1f, FadeShape.BELOW))
            assertEquals(1f, coverFadeAlpha(MELT_FROM, x, FadeShape.BESIDE))
            assertEquals(0f, coverFadeAlpha(1f, x, FadeShape.BESIDE))
        }
        assertEquals(FadeShape.BELOW, upright.melt)
        assertEquals(FadeShape.BESIDE, sideways.melt)
    }

    @Test
    fun aCoverAboveTheTextLosesLittleOfItsTop() {
        val headed = filled { _, y -> if (y < 24) red else white }
        val top = { place: CoverPlace -> bakeSurface(headed, place, aspect = 1f).argb.first().let { Color(it) } }
        assertTrue(top(CoverPlace(width = 1f, height = 0.5f)).let { it.red > it.blue * 2 })
        assertEquals(listOf(0.15f, 0.5f), listOf(FadeShape.BELOW, FadeShape.BESIDE).map(::cropFromTop))
    }

    @Test
    fun onBlackTheCoverMeltsIntoPureBlackInsteadOfItsOwnColors() {
        palettes.forEach { colors -> if (colors.background == Color.Black) assertTrue(colors.pureBlack) else assertTrue(!colors.pureBlack) }
        assertNull(surfaceFor(themeColors(Themes.dynamic, null, ColorSource.OLED_BLACK), upright, 0.5f))
        assertEquals(CoverSurface(upright, 0.5f), surfaceFor(themeColors(Themes.dynamic, null, ColorSource.DYNAMIC), upright, 0.5f))
    }
}
