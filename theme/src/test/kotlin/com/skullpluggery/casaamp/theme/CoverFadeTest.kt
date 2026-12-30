package com.skullpluggery.casaamp.theme

import kotlin.math.ceil
import kotlin.math.floor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

class CoverFadeTest {
    private fun assertDithered(expected: Float, alpha: Int, where: String) =
        assertTrue(alpha in floor(expected - 1e-3f).toInt()..ceil(expected + 1e-3f).toInt(), "$where: $alpha for $expected")

    @Test
    fun aFadeHasNoCornerAtEitherEnd() {
        assertEquals(listOf(0f, 0.5f, 1f), listOf(eased(0f), eased(0.5f), eased(1f)))
        assertTrue(eased(0.05f) < 0.002f && eased(0.95f) > 0.998f)
        val steps = (0..100).map { eased(it / 100f) }
        assertEquals(steps.sorted(), steps)
    }

    /* Rounded alike, a whole column of a fade would take one value and show as a stripe. */
    @Test
    fun aFadesRoundingVariesDownAColumnAndKeepsItsAverage() {
        val column = (0 until 1000).map { y -> dithered(100.3f, x = 7, y = y) }
        assertEquals(setOf(100, 101), column.toSet())
        assertEquals(100.3, column.average(), 0.05)
        assertEquals(setOf(255), (0 until 1024 * 1024).map { dithered(255f, it % 1024, it / 1024) }.toSet())
        assertEquals(setOf(0), (0 until 1024).map { dithered(0f, it, 3) }.toSet())
    }

    @Test
    fun onlyACoverBrightAllOverIsDimmed() {
        val white = calmed(Pixels(IntArray(4) { 0xFFFFFFFF.toInt() }, 2, 2))
        assertEquals(setOf(0xFFD1D1D1.toInt()), white.argb.toSet())
        val halfWhite = Pixels(intArrayOf(0xFFFFFFFF.toInt(), 0xFF000000.toInt()), 2, 1)
        assertSame(halfWhite, calmed(halfWhite))
    }

    @Test
    fun theFadeIsBakedIntoTheImagesAlphaAtEachPixelsCentre() {
        val width = 50
        val height = 25
        val faded = fadeCover(Pixels(IntArray(width * height) { 0xFFFFFFFF.toInt() }, width, height), FadeShape.BESIDE)
        (0 until height).forEach { y ->
            (0 until width).forEach { x ->
                val expected = 255 * coverFadeAlpha((x + 0.5f) / width, (y + 0.5f) / height, FadeShape.BESIDE)
                val pixel = faded.argb[y * width + x]
                assertDithered(expected, pixel ushr 24, "alpha at $x, $y")
                assertEquals(0xFFFFFF, pixel and 0xFFFFFF, "colour at $x, $y")
            }
        }
    }

    @Test
    fun aTranslucentPixelKeepsItsOwnAlphaUnderTheFade() {
        val faded = fadeCover(Pixels(IntArray(4 * 4) { 0x80123456.toInt() }, 4, 4), FadeShape.BELOW)
        assertDithered(0x80 * coverFadeAlpha(0.375f, 0.875f, FadeShape.BELOW), faded.argb[3 * 4 + 1] ushr 24, "alpha")
    }

    @Test
    fun aCoverIsCroppedToItsBox() {
        assertEquals(512 to 264, coverCrop(512, 512, boxAspect = 1152f / 594))
    }
}
