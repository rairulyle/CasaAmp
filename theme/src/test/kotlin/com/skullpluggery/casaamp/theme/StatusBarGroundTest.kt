package com.skullpluggery.casaamp.theme

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val WIDTH = 90
private const val HEIGHT = 200
private const val BAR = 20f

class StatusBarGroundTest {
    private fun gray(level: Int) = (0xFF shl 24) or (level * 0x10101)

    private fun rows(colorAt: (x: Int, y: Int) -> Int) = rowLights(WIDTH, HEIGHT) { y, into -> into.indices.forEach { into[it] = colorAt(it, y) } }

    private fun light(rows: FloatArray, scrolled: Float = 0f, pictureScrolled: Float = scrolled, bar: Float = BAR, cropped: Float = 1f, shade: (Float) -> Float = { 0f }) =
        lightUnder(bar, HEIGHT.toFloat(), scrolled, pictureScrolled, rows, cropped, shade)

    /* As `bakeHomeHero` has dimmed it. */
    private fun dimmed(level: Int) = gray((level * (1 - HOME_HERO_DIM)).toInt())

    @Test fun whiteArtworkIsBrightAndBlackIsNot() {
        assertTrue(isBright(light(rows { _, _ -> dimmed(255) })))
        assertFalse(isBright(light(rows { _, _ -> dimmed(0) })))
    }

    @Test fun aMiddleGrayIsNotBright() = assertFalse(isBright(light(rows { _, _ -> dimmed(128) })))

    @Test fun itTurnsBrightAboveTheThreshold() {
        assertFalse(isBright(BRIGHT_FROM))
        assertTrue(isBright(BRIGHT_FROM + 0.001f))
    }

    @Test fun withoutAPictureNothingIsBright() {
        assertFalse(isBright(null))
        assertFalse(StatusBarGround().bright)
    }

    @Test fun onlyWhatIsUnderTheBarCounts() {
        assertTrue(isBright(light(rows { _, y -> if (y < BAR) dimmed(255) else gray(0) })))
        assertFalse(isBright(light(rows { _, y -> if (y < BAR) gray(0) else dimmed(255) })))
    }

    @Test fun aDarkHeadBetweenTheIconsDoesNotCount() =
        assertTrue(isBright(light(rows { x, _ -> if (x in WIDTH / 3 until WIDTH * 2 / 3) gray(0) else dimmed(255) })))

    @Test fun aScrolledPageShowsALowerPartOfThePicture() {
        val darkBelow = rows { _, y -> if (y < 100) dimmed(255) else gray(0) }
        assertTrue(isBright(light(darkBelow, scrolled = 50f)))
        assertFalse(isBright(light(darkBelow, scrolled = 110f)))
        assertTrue(isBright(light(darkBelow, scrolled = 90f, pictureScrolled = 72f)))
    }

    @Test fun theShadeOfTheTextDarkensIt() = assertFalse(isBright(light(rows { _, _ -> dimmed(255) }, scrolled = 100f) { y -> if (y > 0.4f) TEXT_SHADE else 0f }))

    @Test fun aCroppedPictureCountsFromWhereItIsCut() {
        val cutOff = rows { _, y -> if (y < 40) gray(0) else dimmed(255) }
        assertFalse(isBright(light(cutOff)))
        assertTrue(isBright(light(cutOff, cropped = 0.5f)))
    }

    @Test fun withoutABarOrAPictureUnderItThereIsNoLight() {
        val white = rows { _, _ -> dimmed(255) }
        assertNull(light(white, bar = 0f))
        assertNull(light(white, scrolled = HEIGHT - BAR + 1))
    }

    private fun ground(vararg pictures: Pair<Boolean, Boolean>) =
        StatusBarGround().apply { pictures.forEach { (bright, there) -> add(GroundPicture({ bright }, { there })) } }.bright

    @Test fun aBrightPictureCountsOnlyWhileItIsThere() =
        assertEquals(listOf(true, false, false), listOf(true to true, true to false, false to true).map { ground(it) })

    @Test fun twoBrightPagesFollowEachOtherWithoutAChange() = assertTrue(ground(true to false, true to false))

    @Test fun betweenABrightPageAndADarkOneTheBrightOneDecides() =
        assertEquals(listOf(true, false), listOf(ground(true to true, false to false), ground(true to false, false to true)))

    @Test fun aPageThatIsGoneLeavesNothing() {
        val ground = StatusBarGround()
        val picture = GroundPicture({ true }, { true })
        ground.add(picture)
        assertTrue(ground.bright)
        ground.remove(picture)
        assertFalse(ground.bright)
    }
}
