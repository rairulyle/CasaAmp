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

    /* How much of the hero shows at a point of a 1920 x 1080 screen, through the draw's and the bake's own
       placement and fade. */
    private fun heroOnScreen(x: Float, y: Float, imageWidth: Float, imageHeight: Float, width: Float = 1920f, height: Float = 1080f): Float {
        val boxWidth = width * HERO_WIDTH
        val placed = heroPlacement(imageWidth, imageHeight, boxWidth, height * HERO_HEIGHT)
        return heroAlphaAcross(x - (width - boxWidth), placed) * heroAlphaDown(y, placed)
    }

    @Test
    fun aHeroStandsAtTheTopRightOfItsBoxAtItsScale() {
        val placed = heroPlacement(1024f, 576f, 1152f, 842f)
        assertEquals(1152f, placed.width, 1e-3f)
        assertEquals(648f, placed.height, 1e-3f)
        assertEquals(0f, placed.left, 1e-3f)
        assertEquals(1152f - 842f, heroPlacement(1024f, 1024f, 1152f, 842f).left, 1e-3f)
    }

    @Test
    fun asAHeroTheImageFadesOnlyAtItsLeftEdgeAndLowerPart() {
        val placed = heroPlacement(1024f, 1024f, 1152f, 842f)
        assertEquals(0f, heroAlphaAcross(placed.left, placed), 1e-5f)
        assertEquals(0.5f, heroAlphaAcross(placed.left + 0.2f * placed.width, placed), 1e-5f)
        assertEquals(1f, heroAlphaAcross(placed.left + placed.width, placed))
        assertEquals(0f, heroAlphaAcross(placed.left - 1f, placed))
        assertEquals(1f, heroAlphaDown(0f, placed))
        assertEquals(0f, heroAlphaDown(placed.height + 1f, placed))
    }

    @Test
    fun theHerosFadeIsBakedAtEachPixelsCentreWhereTheImageIsPlaced() {
        val placed = heroPlacement(40f, 20f, 60f, 50f)
        val scale = placed.width / 40
        val faded = fadeHero(Pixels(IntArray(40 * 20) { 0xFFFFFFFF.toInt() }, 40, 20), placed)
        (0 until 20).forEach { y ->
            (0 until 40).forEach { x ->
                val expected = 255 * heroAlphaAcross(placed.left + (x + 0.5f) * scale, placed) * heroAlphaDown((y + 0.5f) * scale, placed)
                assertEquals(expected.roundToInt(), faded.argb[y * 40 + x] ushr 24, "alpha at $x, $y")
            }
        }
    }

    @Test
    fun aCoverIsCroppedToItsBox() {
        assertEquals(512 to 264, coverCrop(512, 512, boxAspect = 1152f / 594))
    }

    @Test
    fun aHeroFillsItsBoxByHeightOrWidthAndIsNeverEnlargedPastAFifthOfWhatArrived() {
        assertEquals(842f / 1024, heroScale(1024f, 1024f, 1152f, 842f), 1e-5f)
        assertEquals(1152f / 1024, heroScale(1024f, 576f, 1152f, 842f), 1e-5f)
        assertEquals(842f / 1400, heroScale(1000f, 1400f, 1152f, 842f), 1e-5f)
        assertEquals(HERO_MAX_SCALE, heroScale(512f, 512f, 1152f, 842f), 1e-5f)
    }

    /* On a 1920 x 1080 screen: the hero's own text column and the first shelf's title stand left of a square
       cover's left edge, and the cards' labels below its bottom, so none sits on it. */
    @Test
    fun theTextAroundTheHeroSitsWhereItHasFadedAway() {
        val (width, height) = 1920f to 1080f
        val alpha = { x: Float, y: Float -> heroOnScreen(x, y, imageWidth = 1024f, imageHeight = 1024f) }
        listOf(0.05f, 0.2f, 0.4f).forEach { x ->
            listOf(0.2f, 0.4f, 0.5f, 0.54f).forEach { y -> assertEquals(0f, alpha(x * width, y * height), "text at $x, $y") }
        }
        listOf(0.1f, 0.5f, 0.7f, 0.95f).forEach { x -> assertTrue(alpha(x * width, 0.89f * height) < 0.01f, "card labels at $x") }
    }
}
