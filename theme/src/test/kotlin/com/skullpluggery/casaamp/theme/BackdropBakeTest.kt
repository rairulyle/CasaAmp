package com.skullpluggery.casaamp.theme

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class BackdropBakeTest {
    private val shade = Color(0xFF06060C)
    private val white = 0xFFFFFFFF.toInt()

    private fun channel(argb: Int, shift: Int) = (argb ushr shift) and 0xFF

    private fun expectedChannel(art: Int, shadeChannel: Float, alpha: Float) = (art * (1 - alpha) + shadeChannel * 255 * alpha).roundToInt()

    @Test
    fun aSquareCoverIsCroppedToTheMiddleOfTheScreensShape() {
        val pixels = Pixels(IntArray(320 * 320) { i -> if (i / 320 in 70 until 250) white else 0xFF000000.toInt() }, 320, 320)
        val cropped = cropToAspect(pixels, 16f / 9f)
        assertEquals(320, cropped.width)
        assertEquals(180, cropped.height)
        assertTrue(cropped.argb.all { it == white })
    }

    @Test
    fun theShadeIsBakedInAsTheScreenShowsItAtRest() {
        val art = Pixels(IntArray(320 * 180) { white }, 320, 180)
        listOf(NOW_PLAYING_DIM, BROWSE_DIM).forEach { dim ->
            val baked = shaded(art, shade, dim)
            listOf(0, 40, 160, 250, 319).forEach { x ->
                val alpha = shownShadeAlpha(screenXAtRest((x + 0.5f) / 320), phase = 0f, dim = dim)
                val pixel = baked.argb[90 * 320 + x]
                assertEquals(expectedChannel(255, shade.red, alpha), channel(pixel, 16), "red at $x, dim $dim")
                assertEquals(expectedChannel(255, shade.blue, alpha), channel(pixel, 0), "blue at $x, dim $dim")
            }
        }
    }

    @Test
    fun theBakedBackdropIsOpaqueAndDarkerWhileBrowsing() {
        val art = Pixels(IntArray(64 * 36) { i -> if (i % 2 == 0) 0x40FF8040 else white }, 64, 36)
        val nowPlaying = shaded(art, shade, NOW_PLAYING_DIM)
        val browsing = shaded(art, shade, BROWSE_DIM)
        assertTrue(nowPlaying.argb.all { channel(it, 24) == 0xFF })
        assertTrue(browsing.argb.all { channel(it, 24) == 0xFF })
        assertTrue(nowPlaying.argb.indices.all { channel(browsing.argb[it], 8) < channel(nowPlaying.argb[it], 8) })
    }

    @Test
    fun atRestTheScreenShowsTheShadeWhereItAlwaysWas() {
        listOf(0f, 0.2f, 0.5f, 0.55f, 0.8f, 1f).forEach { x ->
            assertEquals(backdropShadeAlpha(x, NOW_PLAYING_DIM), shownShadeAlpha(x, phase = 0f, dim = NOW_PLAYING_DIM), 1e-4f, "at $x")
        }
    }

    /* The lyrics' contrast is worked out against the shade at the lyrics' left edge; the drift must never show less. */
    @Test
    fun whileDriftingTheLyricsSideNeverHasLessShadeThanTheContrastRuleAssumes() {
        val assumed = backdropShadeAlpha(LYRICS_LEFT, NOW_PLAYING_DIM)
        (0 until 200).forEach { step ->
            val phase = step / 200f
            (0..20).forEach { i ->
                val x = LYRICS_LEFT + (1 - LYRICS_LEFT) * i / 20
                assertTrue(shownShadeAlpha(x, phase, NOW_PLAYING_DIM) >= assumed - 1e-4f, "at $x, phase $phase")
            }
        }
    }

    @Test
    fun theNeutralBackdropRunsCornerToCornerFromItsTopToneToTheBackground() {
        val top = Color(0xFF1B1B24)
        val bottom = Color(0xFF0B0B0F)
        val neutral = neutralPixels(320, 16f / 9f, top, bottom)
        assertEquals(180, neutral.height)
        val first = neutral.argb.first()
        val last = neutral.argb.last()
        assertTrue(abs(channel(first, 0) - 0x24) <= 1 && abs(channel(last, 0) - 0x0F) <= 1, "${first.toString(16)} ${last.toString(16)}")
        assertTrue(neutral.argb.all { channel(it, 24) == 0xFF })
    }

    @Test
    fun aPanelShowsTheSamePartOfTheImageAsTheBackdropBehindIt() {
        val image = Size(320f, 180f)
        val screen = Size(1920f, 1080f)
        val panel = Rect(Offset(1152f, 0f), Size(768f, 1080f))
        listOf(0f, 0.13f, 0.5f, 0.77f).forEach { phase ->
            val behind = backdropPlacement(image, screen, phase, Offset.Zero)
            val onPanel = backdropPlacement(image, screen, phase, panel.topLeft)
            val expected = Rect(
                (panel.left - behind.left) / behind.scaleX,
                (panel.top - behind.top) / behind.scaleY,
                (panel.right - behind.left) / behind.scaleX,
                (panel.bottom - behind.top) / behind.scaleY,
            )
            val shown = onPanel.shownRegion(panel.size)
            listOf(expected.left to shown.left, expected.top to shown.top, expected.right to shown.right, expected.bottom to shown.bottom)
                .forEach { (a, b) -> assertEquals(a, b, 1e-3f, "phase $phase") }
        }
    }

    @Test
    fun atRestTheImageIsEnlargedAboutTheMiddleAndShiftedAsTheDriftStarts() {
        val placement = backdropPlacement(Size(320f, 180f), Size(1920f, 1080f), 0f, Offset.Zero)
        val shown = placement.shownRegion(Size(1920f, 1080f))
        assertEquals(1920f / 320f * 1.12f, placement.scaleX, 1e-4f)
        assertEquals(160f - 160f / 1.12f - 0.03f * 320f / 1.12f, shown.left, 1e-3f)
        assertEquals(90f - 90f / 1.12f, shown.top, 1e-3f)
    }
}
