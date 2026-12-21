package com.skullpluggery.casaamp.theme

import androidx.compose.ui.geometry.Offset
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

class TonearmGeometryTest {
    @Test
    fun theStylusRestsOnTheRecordWhilePlaying() {
        val inner = INNER_GROOVE * RECORD_RADIUS
        val outer = OUTER_GROOVE * RECORD_RADIUS
        progresses.forEach { progress ->
            val radius = (stylusAt(armDegreesFor(progress)) - platterCentre).getDistance()
            assertTrue(radius in inner - 1e-4f..outer + 1e-4f, "stylus at $radius for $progress")
        }
        assertEquals(outer, (stylusAt(armDegreesFor(0f)) - platterCentre).getDistance(), 1e-4f)
        assertEquals(inner, (stylusAt(armDegreesFor(1f)) - platterCentre).getDistance(), 1e-4f)
    }

    @Test
    fun theStylusStartsInTheOuterThirdOfTheGrooves() {
        val start = (stylusAt(armDegreesFor(0f)) - platterCentre).getDistance() / RECORD_RADIUS
        assertTrue(start > INNER_GROOVE + (OUTER_GROOVE - INNER_GROOVE) * 2 / 3)
    }

    @Test
    fun theArmIsClearOfTheRecordWhenPaused() {
        armParts(ARM_REST_DEGREES).forEach { part ->
            assertTrue(part.distanceTo(platterCentre) > PLATTER_RADIUS, "a part comes within ${part.distanceTo(platterCentre)}")
        }
    }

    @Test
    fun theArmMovesOnlyWhenProgressChangesVisibly() {
        val start = armDegreesFor(0f)
        assertEquals(start, armAngleShown(start, armDegreesFor(0.002f)))
        val later = armDegreesFor(0.1f)
        assertEquals(later, armAngleShown(start, later))
        assertEquals(ARM_REST_DEGREES, armAngleShown(start, ARM_REST_DEGREES))
        val nowPlayingHeight = 1080f * 0.78f
        val stylusStep = (stylusAt(start + ARM_STEP_DEGREES) - stylusAt(start)).getDistance() * nowPlayingHeight
        assertTrue(stylusStep >= 3f, "a step moves the stylus $stylusStep px")
        assertTrue(abs(armDegreesFor(1f) - start) / ARM_STEP_DEGREES >= 20, "the arm creeps in visible steps over a track")
    }

    @Test
    fun thePlinthContainsThePlatterAndTheArm() = turntableHeights.forEach { height ->
        val plinth = plinthBounds.inHeights(height)
        val inside = { point: Offset -> plinth.holds(point * height) }
        assertTrue(plinth.holds(armBaseBounds.inHeights(height)), "arm base at $height")
        assertTrue(inside(armRestCentre + Offset(ARM_REST_RADIUS, ARM_REST_RADIUS)), "arm rest at $height")
        listOf(ARM_REST_DEGREES, armDegreesFor(0f), armDegreesFor(1f)).forEach { degrees ->
            armParts(degrees).flatten().forEach { point ->
                assertTrue(inside(point), "arm at $degrees reaches $point at $height")
                assertTrue(inside(point + armShadowOffset), "arm's shadow at $degrees reaches $point at $height")
            }
        }
    }
}
