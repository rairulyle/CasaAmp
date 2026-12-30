package com.skullpluggery.casaamp.theme

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

internal fun Rect.holds(point: Offset) = point.x >= left && point.x <= right && point.y >= top && point.y <= bottom

internal fun Rect.holds(other: Rect) = holds(other.topLeft) && holds(other.bottomRight)

internal fun circle(centre: Offset, radius: Float) = Rect(centre, radius)

private const val ROUNDING = 0.5f

class TurntableGeometryTest {
    private val density = Density(1f)
    private val sizes = listOf(120f, 250f, 402f, 411f, 563f, 800f, 1280f).flatMap { width -> listOf(160f, 345f, 411f, 455f, 700f, 1000f).map { Size(width, it) } }
    private val fits = listOf(TurntableFit(textBelow = true, top = 32.dp), TurntableFit(textBelow = false, top = 32.dp, bottom = 8.dp), TurntableFit(textBelow = false))

    private fun placed(check: (TurntablePlace, Size, TurntableFit, String) -> Unit) = fits.forEach { fit ->
        sizes.forEach { size -> check(fit.placeIn(size, density), size, fit, "$fit in $size") }
    }

    private fun Size.clearOf(fit: TurntableFit) = Rect(0f, fit.top.value, width - fit.end.value, height - fit.bottom.value)

    @Test
    fun theRecordIsLargerThanTheSectionsShorterSide() = placed { place, size, fit, said ->
        val clear = size.clearOf(fit)
        assertTrue(place.record.width >= clear.minDimension * 1.2f - ROUNDING, "${place.record} $said")
        if (clear.height >= clear.width / PLINTH_RIGHT) assertEquals(clear.width * 1.35f, place.record.width, ROUNDING, said)
    }

    @Test
    fun theArmWithItsPartsIsAlwaysWhole() = placed { place, size, fit, said ->
        assertTrue(size.clearOf(fit).inflate(ROUNDING).holds(place.arm), "${place.arm} $said")
    }

    @Test
    fun onATelevisionTheTurntableIsAsHighAsTheScreenAndRunsOffOnThreeSides() {
        val place = TurntableFit(textBelow = false).placeIn(Size(480f, 540f), density)
        assertEquals(540f, place.height, ROUNDING)
        assertEquals(0f, place.corner.getDistance(), ROUNDING)
        assertTrue(place.record.left < 0f && place.record.top < 0f && place.record.bottom > 540f)
        assertTrue(place.record.right < 480f)
    }

    @Test
    fun aHighSectionHasItAtItsTopOverTheTextAndInItsMiddleBesideIt() {
        val size = Size(370f, 701f)
        assertEquals(32f, fits[0].placeIn(size, density).corner.y, ROUNDING)
        fits[2].placeIn(size, density).let { assertEquals(size.height / 2, it.corner.y + it.height / 2, ROUNDING) }
    }

    @Test
    fun inASectionMuchWiderThanHighTheRecordIsInTheMiddle() {
        assertEquals(400f, fits[0].placeIn(Size(800f, 400f), density).record.center.x, ROUNDING)
        assertTrue(fits[0].placeIn(Size(411f, 460f), density).record.center.x < 411f / 2)
    }

    @Test
    fun theHeightForAWidthIsTheLeastWithTheLargestTurntable() = listOf(360.dp, 411.dp, 701.dp).forEach { width ->
        val least = fits[0].heightFor(width).value
        val largest = width.value / PLINTH_RIGHT
        assertEquals(largest, fits[0].placeIn(Size(width.value, least), density).height, ROUNDING)
        assertTrue(fits[0].placeIn(Size(width.value, least - 10f), density).height < largest - 5f)
    }

    @Test
    fun aLargerOneGoesOnPastTheLeftEdgeWithItsArmWhole() {
        val size = Size(360f, 700f)
        val fills = fits[0].placeIn(size, density)
        val larger = fits[0].copy(larger = 1.12f).placeIn(size, density)
        assertEquals(1.12f, larger.record.width / fills.record.width, 1e-3f)
        assertEquals(1.12f, larger.arm.height / fills.arm.height, 1e-3f)
        assertTrue(size.clearOf(fits[0]).inflate(ROUNDING).holds(larger.arm) && larger.record.center.x > 0f, "$larger")
    }

    @Test
    fun onTheWayBetweenTwoPlacesItIsOneObjectAndItsArmStaysWhole() {
        val size = Size(360f, 700f)
        val (from, to) = listOf(1f, 1.12f).map { fits[0].copy(larger = it).placeIn(size, density) }
        listOf(0f, 0.3f, 0.7f, 1f).map { lerp(from, to, it) }.forEach {
            assertEquals(from.record.width / from.arm.height, it.record.width / it.arm.height, 1e-3f)
            assertTrue(size.clearOf(fits[0]).inflate(ROUNDING).holds(it.arm), "$it")
        }
    }

    @Test
    fun thePlinthReachesTheSectionsEdgesWhereverItIsDrawn() {
        val size = Size(480f, 540f)
        val small = TurntableFit(textBelow = false, top = 40.dp).placeIn(size, density)
        val large = TurntableFit(textBelow = false, top = 8.dp).placeIn(size, density)
        val surface = surfaceOf(size, large, listOf(small, large), textBelow = false, fade = fadeBeside)
        listOf(small, large).forEach { drawn ->
            val scale = drawn.height / large.height
            val seen = Rect(surface.topLeft * scale + drawn.corner, surface.bottomRight * scale + drawn.corner)
            assertTrue(seen.left <= ROUNDING && seen.top <= ROUNDING && seen.bottom >= size.height - ROUNDING, "$seen for $drawn")
        }
    }

    @Test
    fun theWidthForAHeightIsTheLeastWithTheLargestTurntable() {
        val least = fits[1].widthFor(500.dp).value
        assertEquals(460f, fits[1].placeIn(Size(least, 500f), density).height, ROUNDING)
        assertTrue(fits[1].placeIn(Size(least - 10f, 500f), density).height < 455f)
    }

    @Test
    fun theFadeSparesWhatTheTurntableNeedsAndEndsBeforeTheText() {
        assertTrue(fadeBeside.start > spindle.x + RECORD_RADIUS && fadeBeside.endInclusive <= 518f / 540f, "the record beside the text is whole")
        assertTrue(fadeAbove.start > spindle.y + LETTERING_OUTER * RECORD_RADIUS, "what turns is not faded")
        assertTrue(fadeAbove.endInclusive >= spindle.y + PLATTER_RADIUS, "nothing ends in a line")
    }

    @Test
    fun overTextThePlinthGoesOnToItAndIsGoneThere() {
        assertEquals(fadeAbove, fadeTo(0f))
        assertEquals(1.5f, fadeTo(1.5f).endInclusive)
        assertEquals(fadeAbove.endInclusive, fadeTo(1.5f).start, "the whole platter is seen where there is room")
        assertTrue(fadeTo(1.2f).start in fadeAbove)
    }

    @Test
    fun theRecordSitsOnThePlatterInsideItsRim() {
        assertTrue(RECORD_RADIUS < PLATTER_RADIUS)
        assertTrue(SPINDLE_RADIUS < RECORD_RADIUS * 0.1f)
    }
}
