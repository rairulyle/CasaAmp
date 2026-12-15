package com.skullpluggery.casaamp.theme

import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CoverFadeTest {
    /* The eased fade at a quarter of its way: one of the stops the gradient used to draw. */
    private val quarter = 1 - 0.25f * 0.25f * (3 - 2 * 0.25f)

    @Test
    fun besideTheLyricsTheCoverIsSolidUpToTheMiddleAndGoneAtTheRightAndBottom() {
        assertEquals(1f, coverFadeAlpha(0f, 0f, FadeShape.SIDE))
        assertEquals(1f, coverFadeAlpha(0.5f, 0.52f, FadeShape.SIDE))
        assertEquals(0f, coverFadeAlpha(0.98f, 0.2f, FadeShape.SIDE))
        assertEquals(0f, coverFadeAlpha(0.2f, 0.92f, FadeShape.SIDE))
        assertEquals(0.5f, coverFadeAlpha(0.74f, 0.3f, FadeShape.SIDE), 1e-5f)
        assertEquals(quarter, coverFadeAlpha(0.5f + 0.48f / 4, 0.3f, FadeShape.SIDE), 1e-5f)
        assertEquals(quarter, coverFadeAlpha(0.3f, 0.52f + 0.4f / 4, FadeShape.SIDE), 1e-5f)
        assertEquals(quarter * quarter, coverFadeAlpha(0.5f + 0.48f / 4, 0.52f + 0.4f / 4, FadeShape.SIDE), 1e-5f)
    }

    @Test
    fun centredTheCoverFadesOnBothSides() {
        assertEquals(0f, coverFadeAlpha(0.02f, 0.2f, FadeShape.CENTRED))
        assertEquals(1f, coverFadeAlpha(0.3f, 0.2f, FadeShape.CENTRED))
        assertEquals(1f, coverFadeAlpha(0.7f, 0.2f, FadeShape.CENTRED))
        assertEquals(0f, coverFadeAlpha(0.98f, 0.2f, FadeShape.CENTRED))
        assertEquals(0.5f, coverFadeAlpha(0.16f, 0.2f, FadeShape.CENTRED), 1e-5f)
        assertEquals(quarter, coverFadeAlpha(0.3f - 0.28f / 4, 0.2f, FadeShape.CENTRED), 1e-5f)
    }

    @Test
    fun theFadeIsBakedIntoTheImagesAlphaAtEachPixelsCentre() {
        val width = 50
        val height = 25
        val faded = fadeCover(Pixels(IntArray(width * height) { 0xFFFFFFFF.toInt() }, width, height), FadeShape.SIDE)
        (0 until height).forEach { y ->
            (0 until width).forEach { x ->
                val expected = (255 * coverFadeAlpha((x + 0.5f) / width, (y + 0.5f) / height, FadeShape.SIDE)).roundToInt()
                val pixel = faded.argb[y * width + x]
                assertEquals(expected, pixel ushr 24, "alpha at $x, $y")
                assertEquals(0xFFFFFF, pixel and 0xFFFFFF, "colour at $x, $y")
            }
        }
    }

    @Test
    fun aTranslucentPixelKeepsItsOwnAlphaUnderTheFade() {
        val faded = fadeCover(Pixels(IntArray(4 * 4) { 0x80123456.toInt() }, 4, 4), FadeShape.CENTRED)
        assertEquals((0x80 * coverFadeAlpha(0.375f, 0.375f, FadeShape.CENTRED)).roundToInt(), faded.argb[1 * 4 + 1] ushr 24)
    }

    @Test
    fun asAHeroTheCoverFadesOnlyAtItsLeftEdgeAndLowerPart() {
        assertEquals(1f, coverFadeAlpha(1f, 0f, FadeShape.HERO))
        assertEquals(1f, coverFadeAlpha(0.38f, 0.7f, FadeShape.HERO))
        assertEquals(0f, coverFadeAlpha(0f, 0.2f, FadeShape.HERO), 1e-5f)
        assertEquals(0f, coverFadeAlpha(0.8f, 1f, FadeShape.HERO), 1e-5f)
        assertEquals(0.5f, coverFadeAlpha(0.19f, 0.2f, FadeShape.HERO), 1e-5f)
        assertEquals(0.5f, coverFadeAlpha(0.9f, 0.85f, FadeShape.HERO), 1e-5f)
    }

    @Test
    fun aHeroKeepsTheWholeImageWhileACoverIsCroppedToItsBox() {
        assertEquals(512 to 512, coverCrop(512, 512, boxAspect = 1152f / 594, FadeShape.HERO))
        assertEquals(512 to 288, coverCrop(512, 288, boxAspect = 1152f / 594, FadeShape.HERO))
        assertEquals(512 to 264, coverCrop(512, 512, boxAspect = 1152f / 594, FadeShape.SIDE))
    }

    @Test
    fun aHeroFitsTheHeightOfItsBoxAndIsNeverEnlargedPastAFifth() {
        assertEquals(594f / 512, heroScale(512f, 512f, 1152f, 594f), 1e-5f)
        assertEquals(HERO_MAX_SCALE, heroScale(512f, 288f, 1152f, 594f), 1e-5f)
        assertEquals(594f / 800, heroScale(600f, 800f, 1152f, 594f), 1e-5f)
        assertEquals(1152f / 1600, heroScale(1600f, 400f, 1152f, 594f), 1e-5f)
    }

    private fun hero(argb: Int, size: Int = 40) = fadeCover(Pixels(IntArray(size * size) { argb }, size, size), FadeShape.HERO)

    @Test
    fun underTheBarABrightHeroIsShadedOnlyLightly() {
        val top = hero(0xFFFFFFFF.toInt()).argb[2 * 40 + 39] and 0xFF
        assertTrue(top < 0xFF, "shaded: $top")
        assertTrue(top >= (0xFF * (1 - HERO_SHADE_MAX)).toInt(), "only lightly: $top")
    }

    @Test
    fun belowTheBarTheHeroKeepsItsColours() {
        assertEquals(0xFFFFFF, hero(0xFFFFFFFF.toInt()).argb[24 * 40 + 39] and 0xFFFFFF)
    }

    @Test
    fun aHeroDarkEnoughAlreadyIsNotShaded() {
        assertEquals(0x202020, hero(0xFF202020.toInt()).argb[2 * 40 + 39] and 0xFFFFFF)
    }
}
