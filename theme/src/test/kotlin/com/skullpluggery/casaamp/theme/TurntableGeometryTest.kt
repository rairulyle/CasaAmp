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
    private val overTheTop = TurntableFit(RunsOff.TOP, start = 12.dp, top = 32.dp, end = 12.dp)
    private val overTheStart = TurntableFit(RunsOff.START, start = 52.dp, top = 12.dp, end = 12.dp, bottom = 12.dp)

    private fun Size.clearOf(fit: TurntableFit) =
        Rect(fit.start.value, fit.top.value, width - fit.end.value, height - fit.bottom.value).inflate(ROUNDING)

    private fun placed(check: (TurntablePlace, Size, TurntableFit, String) -> Unit) = listOf(overTheTop, overTheStart).forEach { fit ->
        sizes.forEach { size -> check(fit.placeIn(size, density), size, fit, "$fit in $size") }
    }

    @Test
    fun itRunsOffOnOneSideOnlyAndEndsInsideTheRoomOnTheOthers() = placed { place, size, fit, said ->
        val clear = size.clearOf(fit)
        val whole = place.plinth
        when (fit.runsOff) {
            RunsOff.TOP -> assertTrue(whole.top < 0f && whole.left >= clear.left && whole.right <= clear.right && whole.bottom <= clear.bottom, "$whole $said")
            RunsOff.START -> assertTrue(whole.left < 0f && whole.top >= clear.top && whole.right <= clear.right && whole.bottom <= clear.bottom, "$whole $said")
        }
    }

    @Test
    fun theArmWithItsPartsAndTheLabelAreAlwaysWhole() = placed { place, size, fit, said ->
        assertTrue(size.clearOf(fit).holds(place.arm), "${place.arm} $said")
        assertTrue(size.clearOf(fit).holds(place.label), "${place.label} $said")
    }

    @Test
    fun thePlinthHoldsAllThatStandsOnIt() = placed { place, _, _, said ->
        assertTrue(place.plinth.holds(place.platter) && place.plinth.holds(place.arm), said)
        assertTrue(place.platter.holds(place.record), said)
    }

    @Test
    fun itIsAsLargeAsTheRoomAllows() = placed { place, size, fit, said ->
        val clear = size.clearOf(fit)
        val spare = when (fit.runsOff) {
            RunsOff.TOP -> minOf(place.plinth.left - clear.left, clear.bottom - place.plinth.bottom)
            RunsOff.START -> minOf(place.record.center.x - RING_ROOM * place.height - clear.left, clear.bottom - place.plinth.bottom)
        }
        assertTrue(spare < ROUNDING * 3, "$spare $said")
    }

    @Test
    fun theHeightForAWidthIsTheOneItFills() = listOf(360.dp, 411.dp, 701.dp).forEach { width ->
        val area = Size(width.value, overTheTop.heightFor(width).value)
        val place = overTheTop.placeIn(area, density)
        assertEquals(area.height, place.plinth.bottom, ROUNDING)
        assertEquals(12f, place.plinth.left, ROUNDING)
        assertEquals(width.value - 12f, place.plinth.right, ROUNDING)
    }

    @Test
    fun theRecordSitsOnThePlatterInsideItsRim() {
        assertTrue(RECORD_RADIUS < PLATTER_RADIUS)
        assertTrue(SPINDLE_RADIUS < RECORD_RADIUS * 0.1f)
    }
}
