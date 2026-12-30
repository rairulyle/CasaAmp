package com.skullpluggery.casaamp.theme

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private val progresses = (0..100).map { it / 100f }

private fun distanceToSegment(point: Offset, from: Offset, to: Offset): Float {
    val along = to - from
    val t = (((point - from).x * along.x + (point - from).y * along.y) / along.getDistanceSquared()).coerceIn(0f, 1f)
    return (point - (from + along * t)).getDistance()
}

private fun List<Offset>.distanceTo(point: Offset) = indices.minOf { distanceToSegment(point, this[it], this[(it + 1) % size]) }

/* What of the plinth is in sight in every section. */
private val plinth = Rect(0f, 0f, PLINTH_RIGHT, 1f)

class TonearmGeometryTest {
    @Test
    fun theStylusRestsOnTheRecordWhilePlaying() {
        val inner = INNER_GROOVE * RECORD_RADIUS
        val outer = OUTER_GROOVE * RECORD_RADIUS
        progresses.forEach { progress ->
            val radius = (stylusAt(armDegreesFor(progress)) - spindle).getDistance()
            assertTrue(radius in inner - 1e-4f..outer + 1e-4f, "stylus at $radius for $progress")
        }
        assertEquals(outer, (stylusAt(armDegreesFor(0f)) - spindle).getDistance(), 1e-4f)
        assertEquals(inner, (stylusAt(armDegreesFor(1f)) - spindle).getDistance(), 1e-4f)
    }

    @Test
    fun theStylusStartsInTheOuterThirdOfTheGrooves() {
        val start = (stylusAt(armDegreesFor(0f)) - spindle).getDistance() / RECORD_RADIUS
        assertTrue(start > INNER_GROOVE + (OUTER_GROOVE - INNER_GROOVE) * 2 / 3)
    }

    @Test
    fun theArmIsClearOfThePlatterWhenPaused() = armParts(ARM_REST_DEGREES).forEach { part ->
        assertTrue(part.distanceTo(spindle) > PLATTER_RADIUS, "a part comes within ${part.distanceTo(spindle)}")
    }

    @Test
    fun theStylusMovesInwardAllTheWay() {
        val distances = progresses.map { (stylusAt(armDegreesFor(it)) - spindle).getDistance() }
        assertEquals(distances.sortedDescending().distinct(), distances)
    }

    @Test
    fun theArmNeverComesOverTheLetteringOrTheLabel() = progresses.forEach { progress ->
        val nearest = armParts(armDegreesFor(progress)).minOf { it.distanceTo(spindle) }
        assertTrue(nearest > LETTERING_OUTER * RECORD_RADIUS, "$nearest at $progress")
    }

    @Test
    fun theLetteringLiesBetweenTheLabelAndTheLastGroove() {
        assertTrue(RING_RADIUS * 2 - LETTERING_OUTER > LABEL_RADIUS && LETTERING_OUTER < RUN_OUT)
        assertTrue(INNER_GROOVE > RUN_OUT)
    }

    @Test
    fun theParkedTubeFitsBetweenTheCradlesWallsAndNoOtherPartReachesTheArmrest() {
        val (tube, others) = armParts(ARM_REST_DEGREES).let { parts ->
            val longest = parts.maxBy { (it[1] - it[0]).getDistance() }
            longest to parts - listOf(longest)
        }
        listOf(tube[0] to tube[1], tube[3] to tube[2]).forEach { (from, to) ->
            assertTrue(distanceToSegment(armRestCentre, from, to) < CRADLE_HALF_WIDTH)
        }
        assertTrue(CRADLE_HALF_WIDTH < ARM_REST_RADIUS)
        others.forEach { assertTrue(it.distanceTo(armRestCentre) > ARM_REST_RADIUS) }
    }

    @Test
    fun theBaseTheArmrestAndTheLeverStandOnThePlinthClearOfThePlatter() {
        listOf(armPivot to ARM_BASE_RADIUS, armRestCentre to ARM_REST_RADIUS, cueLeverPivot to CUE_LEVER_RADIUS, cueLeverTip to CUE_LEVER_RADIUS).forEach { (centre, radius) ->
            assertTrue(plinth.holds(circle(centre, radius)), "$centre on the plinth")
            assertTrue((centre - spindle).getDistance() - radius > PLATTER_RADIUS, "$centre beside the platter")
        }
    }

    @Test
    fun theLeverIsMountedOnTheBasesEdgeAndTheArmrestStandsClearOfBoth() {
        val leverFromBase = (cueLeverPivot - armPivot).getDistance()
        assertTrue(leverFromBase in ARM_BASE_RADIUS - CUE_LEVER_RADIUS..ARM_BASE_RADIUS + CUE_LEVER_RADIUS)
        assertTrue((armRestCentre - armPivot).getDistance() > ARM_BASE_RADIUS + ARM_REST_RADIUS)
        assertTrue(distanceToSegment(armRestCentre, cueLeverPivot, cueLeverTip) > ARM_REST_RADIUS + CUE_LEVER_RADIUS)
    }

    @Test
    fun theStylusStopsShortOfTheLabel() {
        assertTrue((stylusAt(armDegreesFor(1f)) - spindle).getDistance() > LABEL_RADIUS * RECORD_RADIUS)
    }

    @Test
    fun theArmMovesOnlyWhenProgressChangesVisibly() {
        val start = armDegreesFor(0f)
        assertEquals(start, armAngleShown(start, armDegreesFor(0.002f)))
        val later = armDegreesFor(0.1f)
        assertEquals(later, armAngleShown(start, later))
        assertEquals(ARM_REST_DEGREES, armAngleShown(start, ARM_REST_DEGREES))
        val nowPlayingHeight = 1080f
        val stylusStep = (stylusAt(start + ARM_STEP_DEGREES) - stylusAt(start)).getDistance() * nowPlayingHeight
        assertTrue(stylusStep >= 3f, "a step moves the stylus $stylusStep px")
        assertTrue(abs(armDegreesFor(1f) - start) / ARM_STEP_DEGREES >= 20, "the arm creeps in visible steps over a track")
    }

    @Test
    fun thePlinthContainsTheArm() {
        listOf(ARM_REST_DEGREES, armDegreesFor(0f), armDegreesFor(1f)).forEach { degrees ->
            armParts(degrees).flatten().forEach { point -> assertTrue(plinth.holds(point), "arm at $degrees reaches $point") }
        }
    }
}
