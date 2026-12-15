package com.skullpluggery.casaamp.theme

import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals

class CoverFadeTest {
    /* The eased fade at a quarter of its way: one of the stops the gradient used to draw. */
    private val quarter = 1 - 0.25f * 0.25f * (3 - 2 * 0.25f)

    @Test
    fun besideTheLyricsTheCoverIsSolidUpToTheMiddleAndGoneAtTheRightAndBottom() {
        assertEquals(1f, coverFadeAlpha(0f, 0f, centred = false))
        assertEquals(1f, coverFadeAlpha(0.5f, 0.52f, centred = false))
        assertEquals(0f, coverFadeAlpha(0.98f, 0.2f, centred = false))
        assertEquals(0f, coverFadeAlpha(0.2f, 0.92f, centred = false))
        assertEquals(0.5f, coverFadeAlpha(0.74f, 0.3f, centred = false), 1e-5f)
        assertEquals(quarter, coverFadeAlpha(0.5f + 0.48f / 4, 0.3f, centred = false), 1e-5f)
        assertEquals(quarter, coverFadeAlpha(0.3f, 0.52f + 0.4f / 4, centred = false), 1e-5f)
        assertEquals(quarter * quarter, coverFadeAlpha(0.5f + 0.48f / 4, 0.52f + 0.4f / 4, centred = false), 1e-5f)
    }

    @Test
    fun centredTheCoverFadesOnBothSides() {
        assertEquals(0f, coverFadeAlpha(0.02f, 0.2f, centred = true))
        assertEquals(1f, coverFadeAlpha(0.3f, 0.2f, centred = true))
        assertEquals(1f, coverFadeAlpha(0.7f, 0.2f, centred = true))
        assertEquals(0f, coverFadeAlpha(0.98f, 0.2f, centred = true))
        assertEquals(0.5f, coverFadeAlpha(0.16f, 0.2f, centred = true), 1e-5f)
        assertEquals(quarter, coverFadeAlpha(0.3f - 0.28f / 4, 0.2f, centred = true), 1e-5f)
    }

    @Test
    fun theFadeIsBakedIntoTheImagesAlphaAtEachPixelsCentre() {
        val width = 50
        val height = 25
        val faded = fadeCover(Pixels(IntArray(width * height) { 0xFFFFFFFF.toInt() }, width, height), centred = false)
        (0 until height).forEach { y ->
            (0 until width).forEach { x ->
                val expected = (255 * coverFadeAlpha((x + 0.5f) / width, (y + 0.5f) / height, centred = false)).roundToInt()
                val pixel = faded.argb[y * width + x]
                assertEquals(expected, pixel ushr 24, "alpha at $x, $y")
                assertEquals(0xFFFFFF, pixel and 0xFFFFFF, "colour at $x, $y")
            }
        }
    }

    @Test
    fun aTranslucentPixelKeepsItsOwnAlphaUnderTheFade() {
        val faded = fadeCover(Pixels(IntArray(4 * 4) { 0x80123456.toInt() }, 4, 4), centred = true)
        assertEquals((0x80 * coverFadeAlpha(0.375f, 0.375f, centred = true)).roundToInt(), faded.argb[1 * 4 + 1] ushr 24)
    }
}
