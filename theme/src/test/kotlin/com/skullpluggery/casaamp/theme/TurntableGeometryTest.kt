package com.skullpluggery.casaamp.theme

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.IntSize
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

internal val turntableHeights = listOf(240f, 1080f)

internal val plinth = Rect(0f, 0f, PLINTH_RIGHT, 1f)

internal fun boxOf(height: Float) = Rect(0f, 0f, (height * TURNTABLE_ASPECT).roundToInt().toFloat(), height)

internal fun Rect.holds(point: Offset) = point.x >= left && point.x <= right && point.y >= top && point.y <= bottom

internal fun Rect.holds(other: Rect) = holds(other.topLeft) && holds(other.bottomRight)

internal fun circle(centre: Offset, radius: Float) = Rect(centre.x - radius, centre.y - radius, centre.x + radius, centre.y + radius)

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
    fun theRecordSitsOnThePlatterInsideItsRim() {
        assertTrue(RECORD_RADIUS < PLATTER_RADIUS)
        assertTrue(SPINDLE_RADIUS < RECORD_RADIUS * 0.1f)
    }

    @Test
    fun inAnAreaOfAnyShapeTheTurntableStandsWholeAtTheRight() =
        listOf(IntSize(1080, 1856), IntSize(1856, 1080), IntSize(969, 1053), IntSize(950, 1856), IntSize(960, 1080)).forEach { area ->
            val deck = deckPlaceIn(area)
            assertEquals(area.width.toFloat(), deck.left + PLINTH_RIGHT * deck.height, 1f, "right edge in $area")
            assertTrue(deck.left >= 0f && deck.top >= 0f && deck.bottom <= area.height + 1f, "$deck in $area")
            assertTrue(deck.left <= 1f || deck.top <= 1f, "$deck could be larger in $area")
        }

    @Test
    fun inHalfATvsScreenTheTurntableStandsAsOnATv() =
        assertEquals(Rect(0f, 0f, 1080 * TURNTABLE_ASPECT, 1080f), deckPlaceIn(IntSize(960, 1080)))
}
