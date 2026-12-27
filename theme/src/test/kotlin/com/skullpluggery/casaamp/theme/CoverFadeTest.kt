package com.skullpluggery.casaamp.theme

import kotlin.math.ceil
import kotlin.math.floor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

class CoverFadeTest {
    private val quarter = 1 - eased(0.25f)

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
                val expected = 255 * coverFadeAlpha((x + 0.5f) / width, (y + 0.5f) / height, FadeShape.SIDE)
                val pixel = faded.argb[y * width + x]
                assertDithered(expected, pixel ushr 24, "alpha at $x, $y")
                assertEquals(0xFFFFFF, pixel and 0xFFFFFF, "colour at $x, $y")
            }
        }
    }

    @Test
    fun aTranslucentPixelKeepsItsOwnAlphaUnderTheFade() {
        val faded = fadeCover(Pixels(IntArray(4 * 4) { 0x80123456.toInt() }, 4, 4), FadeShape.CENTRED)
        assertDithered(0x80 * coverFadeAlpha(0.375f, 0.375f, FadeShape.CENTRED), faded.argb[1 * 4 + 1] ushr 24, "alpha")
    }

    /* How much of the hero shows at a point of a 1920 x 1080 screen, through the draw's and the bake's own
       crop, placement and fade. */
    private fun heroOnScreen(x: Float, y: Float, imageWidth: Float, imageHeight: Float, width: Float = 1920f, height: Float = 1080f): Float {
        val boxWidth = width * HERO_WIDTH
        val boxHeight = height * HERO_HEIGHT
        val rows = heroRows(imageWidth.toInt(), imageHeight.toInt(), boxWidth, boxHeight)
        val placed = heroPlacement(imageWidth, rows.count().toFloat(), boxWidth)
        return heroAlphaAcross(x - (width - boxWidth), placed) * heroAlphaDown(y, placed, boxHeight)
    }

    @Test
    fun aHeroStandsAtTheTopRightOfItsBoxAtItsScale() {
        val placed = heroPlacement(1024f, 576f, 1152f)
        assertEquals(1152f, placed.width, 1e-3f)
        assertEquals(648f, placed.height, 1e-3f)
        assertEquals(0f, placed.left, 1e-3f)
        assertEquals(1152f - 512 * HERO_MAX_SCALE, heroPlacement(512f, 512f, 1152f).left, 1e-3f)
    }

    @Test
    fun asAHeroTheImageFadesOnlyAtItsLeftAndLowerPart() {
        val placed = heroPlacement(512f, 512f, 1152f)
        assertEquals(0f, heroAlphaAcross(placed.left, placed), 1e-5f)
        assertEquals(0.5f, heroAlphaAcross(placed.left + HERO_SOLID_FROM_LEFT / 2 * placed.width, placed), 1e-5f)
        assertEquals(1f, heroAlphaAcross(placed.left + placed.width, placed))
        assertEquals(0f, heroAlphaAcross(placed.left - 1f, placed))
        assertEquals(1f, heroAlphaDown(0f, placed, 670f))
        assertEquals(0f, heroAlphaDown(placed.height + 1f, placed, 670f))
    }

    @Test
    fun anImageTooShortForTheFadeStillMeltsAwayByItsOwnBottom() {
        val placed = heroPlacement(512f, 288f, 1152f)
        assertEquals(1f, heroAlphaDown(0f, placed, 670f))
        assertEquals(0f, heroAlphaDown(placed.height, placed, 670f), 1e-5f)
        assertTrue(heroAlphaDown(placed.height * 0.95f, placed, 670f) < 0.05f)
    }

    @Test
    fun theHerosFadeIsBakedAtEachPixelsCentreWhereTheImageIsPlaced() {
        val placed = heroPlacement(40f, 20f, 60f)
        val scale = placed.width / 40
        val faded = fadeHero(Pixels(IntArray(40 * 20) { 0xFFFFFFFF.toInt() }, 40, 20), placed, 50f)
        (0 until 20).forEach { y ->
            (0 until 40).forEach { x ->
                val expected = 255 * heroAlphaAcross(placed.left + (x + 0.5f) * scale, placed) * heroAlphaDown((y + 0.5f) * scale, placed, 50f)
                assertDithered(expected, faded.argb[y * 40 + x] ushr 24, "alpha at $x, $y")
            }
        }
    }

    @Test
    fun aCoverIsCroppedToItsBox() {
        assertEquals(512 to 264, coverCrop(512, 512, boxAspect = 1152f / 594))
    }

    @Test
    fun aHeroFillsItsBoxsWidthAndIsNeverEnlargedPastAFifthOfWhatArrived() {
        assertEquals(1152f / 1024, heroScale(1024f, 1152f), 1e-5f)
        assertEquals(1152f / 2000, heroScale(2000f, 1152f), 1e-5f)
        assertEquals(HERO_MAX_SCALE, heroScale(512f, 1152f), 1e-5f)
    }

    /* A face sits in the upper middle, so more is cut from below than from above. */
    @Test
    fun aHeroTallerThanItsBoxIsCroppedMostlyFromBelow() {
        val rows = heroRows(1024, 1024, 1152f, 670f)
        assertEquals(596, rows.count())
        assertTrue(rows.first in 1 until 1023 - rows.last, "$rows")
        assertEquals(0..575, heroRows(1024, 576, 1152f, 670f))
        assertEquals(0..511, heroRows(512, 512, 1152f, 670f))
    }

    private val shapes = listOf("square cover" to (1024f to 1024f), "wide photo" to (1024f to 576f), "tall image" to (683f to 1024f))

    /* Home's first shelf title and Library's tabs start at HERO_CONTENT_TOP, the cards below them: no image
       shows there, whatever its shape. */
    @Test
    fun noHeroShowsFromTheFirstShelfOrTheTabsDown() {
        val top = HERO_CONTENT_TOP * 1080
        shapes.forEach { (name, size) ->
            (0..96).map { it * 20f }.forEach { x ->
                listOf(top, top + 30, top + 112, top + 200, 0.9f * 1080).forEach { y ->
                    assertEquals(0f, heroOnScreen(x, y, size.first, size.second), "$name at $x, $y")
                }
            }
        }
    }

    /* On Library: the tab labels, from the first tab's left to the last one's right, at the tabs' text line. */
    @Test
    fun noHeroShowsBehindLibrarysTabs() {
        val tabsMiddle = HERO_CONTENT_TOP * 1080 + 56
        shapes.forEach { (name, size) ->
            listOf(150f, 400f, 700f, 975f, 1200f).forEach { x -> assertEquals(0f, heroOnScreen(x, tabsMiddle, size.first, size.second), "$name at $x") }
        }
    }

    /* On a 1920 x 1080 screen: a cover fills the box's width, bright over its right side, and the hero's own
       text column stands left of the box. */
    @Test
    fun aSquareCoverFillsTheBoxAndLeavesTheTextColumnClear() {
        val alpha = { x: Float, y: Float -> heroOnScreen(x * 1920, y * 1080, imageWidth = 1024f, imageHeight = 1024f) }
        assertTrue(alpha(0.65f, 0.1f) > 0.2f, "past the middle of the screen")
        listOf(0.85f, 0.99f).forEach { x -> assertEquals(1f, alpha(x, 0.2f), "bright at $x") }
        listOf(0.05f, 0.2f, 0.4f).forEach { x ->
            listOf(0f, 0.2f, 0.4f, 0.49f).forEach { y -> assertEquals(0f, alpha(x, y), 1e-5f, "text at $x, $y") }
        }
    }
}
