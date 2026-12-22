package com.skullpluggery.casaamp.theme

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

internal val turntableHeights = listOf(240f, 1080f)

internal val plinth = Rect(0f, 0f, PLINTH_RIGHT, 1f)

internal fun boxOf(height: Float) = Rect(0f, 0f, (height * TURNTABLE_ASPECT).roundToInt().toFloat(), height)

internal fun Rect.holds(point: Offset) = point.x >= left && point.x <= right && point.y >= top && point.y <= bottom

internal fun Rect.holds(other: Rect) = holds(other.topLeft) && holds(other.bottomRight)

private fun circle(centre: Offset, radius: Float) = Rect(centre.x - radius, centre.y - radius, centre.x + radius, centre.y + radius)

class TurntableGeometryTest {
    @Test
    fun thePlinthFillsTheLeftHalfOfTheScreenAndItsShadowStaysInTheBox() = turntableHeights.forEach { height ->
        assertEquals(height * 16 / 9 / 2, PLINTH_RIGHT * height, 0.5f)
        assertTrue(PLINTH_SHADOW_RIGHT * height <= boxOf(height).right, "shadow at $height")
    }

    @Test
    fun theRecordRunsOffTheScreenOnThreeSidesAndItsRimStaysOnThePlinth() {
        val record = circle(platterCentre, RECORD_RADIUS)
        assertTrue(record.left < 0f && record.top < 0f && record.bottom > 1f)
        assertTrue(circle(platterCentre, PLATTER_RADIUS).right < PLINTH_RIGHT)
    }

    @Test
    fun theControlsStandOnThePlinthClearOfThePlatterAndEachOther() {
        listOf(knobCentre to KNOB_RADIUS, pilotCentre to PILOT_RADIUS).forEach { (centre, radius) ->
            assertTrue(plinth.holds(circle(centre, radius)))
            assertTrue((centre - platterCentre).getDistance() - radius > PLATTER_RADIUS)
        }
        assertTrue((knobCentre - pilotCentre).getDistance() > KNOB_RADIUS + PILOT_RADIUS * 2)
    }

    @Test
    fun theRecordSitsOnThePlatterInsideItsRim() {
        assertTrue(RECORD_RADIUS < PLATTER_RADIUS)
        assertTrue(SPINDLE_RADIUS < RECORD_RADIUS * 0.1f)
    }
}
