package com.skullpluggery.casaamp.theme

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertTrue

internal val turntableHeights = listOf(240f, 1080f)

internal fun boxOf(height: Float) = Rect(0f, 0f, (height * TURNTABLE_ASPECT).roundToInt().toFloat(), height)

internal fun Rect.holds(point: Offset) = point.x >= left && point.x <= right && point.y >= top && point.y <= bottom

internal fun Rect.holds(other: Rect) = holds(other.topLeft) && holds(other.bottomRight)

private fun circle(centre: Offset, radius: Float) = Rect(centre.x - radius, centre.y - radius, centre.x + radius, centre.y + radius)

class TurntableGeometryTest {
    @Test
    fun thePlinthHoldsThePlatterAndItsControlsAndItsShadowStaysInTheBox() = turntableHeights.forEach { height ->
        val box = boxOf(height)
        val plinth = plinthBounds.inHeights(height)
        assertTrue(box.holds(plinthShadowBounds.inHeights(height)), "shadow at $height")
        assertTrue(plinth.holds(circle(platterCentre, PLATTER_RADIUS).inHeights(height)), "platter at $height")
        assertTrue(plinth.holds(circle(knobCentre, KNOB_RADIUS).inHeights(height)), "knob at $height")
        assertTrue(plinth.holds(circle(pilotCentre, PILOT_RADIUS).inHeights(height)), "pilot light at $height")
    }

    @Test
    fun theRecordSitsOnThePlatterInsideItsRim() {
        assertTrue(RECORD_RADIUS < PLATTER_RADIUS)
        assertTrue(SPINDLE_RADIUS < RECORD_RADIUS * 0.1f)
    }
}
