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
        val record = circle(plinthDeck.centre, RECORD_RADIUS)
        assertTrue(record.left < 0f && record.top < 0f && record.bottom > 1f)
        assertTrue(circle(plinthDeck.centre, PLATTER_RADIUS).right < PLINTH_RIGHT)
    }

    @Test
    fun theRecordSitsOnThePlatterInsideItsRim() {
        assertTrue(RECORD_RADIUS < PLATTER_RADIUS)
        assertTrue(SPINDLE_RADIUS < RECORD_RADIUS * 0.1f)
    }

    /* What a TV of any wide shape gives it: its height, and a width that follows from that. */
    private val televisions = listOf(720, 1080, 1440, 2160).map { IntSize((it * TURNTABLE_ASPECT).roundToInt(), it) }
    private val narrow = listOf(IntSize(1080, 1100), IntSize(1080, 1700), IntSize(945, 800), IntSize(400, 1900), IntSize(300, 300))
    private val wide = listOf(IntSize(2256, 1100), IntSize(1856, 900), IntSize(1900, 400), IntSize(2560, 1600))
    private val sweep = (0..20).map { bareDeck.restDegrees + (armDegreesFor(1f, bareDeck) - bareDeck.restDegrees) * it / 20 }

    private fun boundsOf(size: IntSize) = Rect(0f, 0f, size.width.toFloat(), size.height.toFloat()).inflate(1f)

    private fun recordIn(size: IntSize, centred: Boolean) =
        bareDeckPlaceIn(size, centred).let { circle(it.topLeft + bareDeck.centre * it.height, RECORD_RADIUS * it.height) }

    @Test
    fun theWholeArmStandsInAnAreaOfAnyShape() = ((narrow + televisions).map { it to false } + wide.map { it to true } + wide.map { it to false }).forEach { (size, centred) ->
        val deck = bareDeckPlaceIn(size, centred)
        val area = boundsOf(size)
        sweep.flatMap { armParts(it, bareDeck).flatten() }.forEach { corner ->
            assertTrue(area.holds(deck.topLeft + corner * deck.height), "the arm at $corner in $size")
        }
    }

    @Test
    fun theRecordIsCutByNothingButTheLeftEdge() = (narrow + wide + televisions).forEach { size ->
        val record = recordIn(size, centred = false)
        assertTrue(record.top >= -1f && record.bottom <= size.height + 1f && record.right <= size.width + 1f, "$record in $size")
        assertTrue(record.center.x >= 0f, "the spindle and most of the label are in sight in $size")
    }

    @Test
    fun aCentredRecordIsWholeWithItsSpindleInTheMiddle() = wide.forEach { size ->
        val record = recordIn(size, centred = true)
        assertTrue(boundsOf(size).holds(record), "$record in $size")
        assertEquals(size.width / 2f, record.center.x, 1f)
    }

    @Test
    fun theRecordIsAsLargeAsTheAreaIsHighUnlessTheArmNeedsTheWidth() {
        val high = recordIn(IntSize(1080, 1100), centred = false)
        assertEquals(1100f, high.height, 2f)
        assertTrue(high.left < 0f)
        val narrower = recordIn(IntSize(400, 1900), centred = false)
        assertTrue(narrower.height < 1900f && narrower.width > 400f)
    }

    @Test
    fun onATvTheRecordIsAsHighAsTheScreenItsLabelInSightAndItsLeftEdgeRunsOff() = televisions.forEach { size ->
        val record = recordIn(size, centred = false)
        assertEquals(size.height.toFloat(), record.height, 2f)
        assertTrue(record.left < 0f && bareLabelIn(size, centred = false).left > 0f, "$record in $size")
    }

    @Test
    fun theArmsPivotStandsOutsideTheRecordAtTheTopRight() {
        assertTrue((bareDeck.pivot - bareDeck.centre).getDistance() > RECORD_RADIUS * 1.25f)
        assertTrue(bareDeck.pivot.x > bareDeck.centre.x && bareDeck.pivot.y < bareDeck.centre.y)
    }
}
