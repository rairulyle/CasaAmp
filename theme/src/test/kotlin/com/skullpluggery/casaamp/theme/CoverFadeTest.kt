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
        assertEquals(1f, coverFadeAlpha(0.4f, 0.57f, FadeShape.HERO))
        assertEquals(0f, coverFadeAlpha(0f, 0.2f, FadeShape.HERO), 1e-5f)
        assertEquals(0f, coverFadeAlpha(0.8f, 1f, FadeShape.HERO), 1e-5f)
        assertEquals(0.5f, coverFadeAlpha(0.2f, 0.2f, FadeShape.HERO), 1e-5f)
        assertEquals(0.5f, coverFadeAlpha(0.9f, 0.785f, FadeShape.HERO), 1e-5f)
    }

    @Test
    fun aHeroKeepsTheWholeImageWhileACoverIsCroppedToItsBox() {
        assertEquals(1024 to 1024, coverCrop(1024, 1024, boxAspect = 1152f / 842, FadeShape.HERO))
        assertEquals(1024 to 576, coverCrop(1024, 576, boxAspect = 1152f / 842, FadeShape.HERO))
        assertEquals(512 to 264, coverCrop(512, 512, boxAspect = 1152f / 594, FadeShape.SIDE))
    }

    @Test
    fun aHeroFillsItsBoxByHeightOrWidthAndIsNeverEnlargedPastAFifthOfWhatArrived() {
        assertEquals(842f / 1024, heroScale(1024f, 1024f, 1152f, 842f), 1e-5f)
        assertEquals(1152f / 1024, heroScale(1024f, 576f, 1152f, 842f), 1e-5f)
        assertEquals(842f / 1400, heroScale(1000f, 1400f, 1152f, 842f), 1e-5f)
        assertEquals(HERO_MAX_SCALE, heroScale(512f, 512f, 1152f, 842f), 1e-5f)
    }

    private fun hero(argb: Int, size: Int = 40, barRows: Float = 10f) =
        fadeCover(Pixels(IntArray(size * size) { argb }, size, size), FadeShape.HERO, barRows)

    @Test
    fun theBarsShadeCoversTheBarsBandOnTheScreenWhateverTheImagesSize() {
        assertEquals(182f / (842f / 1024), heroBarRows(barBandPx = 182f, scale = 842f / 1024), 1e-3f)
        assertEquals(182f / 1.2f, heroBarRows(barBandPx = 182f, scale = 1.2f), 1e-3f)
        val shaded = hero(0xFFFFFFFF.toInt(), barRows = 8f)
        assertTrue(shaded.argb[6 * 40 + 39] and 0xFF < 0xFF, "under the bar")
        assertEquals(0xFF, shaded.argb[16 * 40 + 39] and 0xFF, "well below the bar")
    }

    @Test
    fun underTheBarABrightHeroIsShadedOnlyLightly() {
        val top = hero(0xFFFFFFFF.toInt()).argb[2 * 40 + 39] and 0xFF
        assertTrue(top < 0xFF, "shaded: $top")
        assertTrue(top >= (0xFF * (1 - HERO_SHADE_MAX)).toInt(), "only lightly: $top")
    }

    @Test
    fun aHeroDarkEnoughAlreadyIsNotShaded() {
        assertEquals(0x202020, hero(0xFF202020.toInt()).argb[2 * 40 + 39] and 0xFFFFFF)
    }

    /* On a 1920 x 1080 screen: the hero's own text column and the first shelf's title stand left of a square
       cover's left edge, and the cards' labels below its bottom, so none sits on it. */
    @Test
    fun theTextAroundTheHeroSitsWhereItHasFadedAway() {
        val (width, height) = 1920f to 1080f
        val alpha = { x: Float, y: Float -> heroAlphaOnScreen(x, y, width, height, imageWidth = 1024f, imageHeight = 1024f) }
        listOf(0.05f, 0.2f, 0.4f).forEach { x ->
            listOf(0.2f, 0.4f, 0.5f, 0.54f).forEach { y -> assertEquals(0f, alpha(x * width, y * height), "text at $x, $y") }
        }
        listOf(0.1f, 0.5f, 0.7f, 0.95f).forEach { x -> assertTrue(alpha(x * width, 0.89f * height) < 0.01f, "card labels at $x") }
    }
}
