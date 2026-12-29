package com.skullpluggery.casaamp.theme

import androidx.compose.ui.geometry.Offset
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private val decks = listOf(plinthDeck, bareDeck)
private val progresses = (0..100).map { it / 100f }

private fun distanceToSegment(point: Offset, from: Offset, to: Offset): Float {
    val along = to - from
    val t = (((point - from).x * along.x + (point - from).y * along.y) / along.getDistanceSquared()).coerceIn(0f, 1f)
    return (point - (from + along * t)).getDistance()
}

private fun List<Offset>.distanceTo(point: Offset) = indices.minOf { distanceToSegment(point, this[it], this[(it + 1) % size]) }

class TonearmGeometryTest {
    @Test
    fun theStylusRestsOnTheRecordWhilePlaying() = decks.forEach { deck ->
        val inner = INNER_GROOVE * RECORD_RADIUS
        val outer = OUTER_GROOVE * RECORD_RADIUS
        progresses.forEach { progress ->
            val radius = (stylusAt(armDegreesFor(progress, deck), deck) - deck.centre).getDistance()
            assertTrue(radius in inner - 1e-4f..outer + 1e-4f, "stylus at $radius for $progress")
        }
        assertEquals(outer, (stylusAt(armDegreesFor(0f, deck), deck) - deck.centre).getDistance(), 1e-4f)
        assertEquals(inner, (stylusAt(armDegreesFor(1f, deck), deck) - deck.centre).getDistance(), 1e-4f)
    }

    @Test
    fun theStylusStartsInTheOuterThirdOfTheGrooves() {
        val start = (stylusAt(armDegreesFor(0f, plinthDeck), plinthDeck) - plinthDeck.centre).getDistance() / RECORD_RADIUS
        assertTrue(start > INNER_GROOVE + (OUTER_GROOVE - INNER_GROOVE) * 2 / 3)
    }

    @Test
    fun theArmIsClearOfTheRecordWhenPaused() = listOf(plinthDeck to PLATTER_RADIUS, bareDeck to RECORD_RADIUS).forEach { (deck, radius) ->
        armParts(deck.restDegrees, deck).forEach { part ->
            assertTrue(part.distanceTo(deck.centre) > radius, "a part comes within ${part.distanceTo(deck.centre)}")
        }
    }

    @Test
    fun theParkedTubeFitsBetweenTheCradlesWallsAndNoOtherPartReachesTheArmrest() {
        val (tube, others) = armParts(plinthDeck.restDegrees, plinthDeck).let { parts ->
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
        listOf(plinthDeck.pivot to ARM_BASE_RADIUS, armRestCentre to ARM_REST_RADIUS, cueLeverPivot to CUE_LEVER_RADIUS, cueLeverTip to CUE_LEVER_RADIUS).forEach { (centre, radius) ->
            assertTrue(plinth.holds(circle(centre, radius)), "$centre on the plinth")
            assertTrue((centre - plinthDeck.centre).getDistance() - radius > PLATTER_RADIUS, "$centre beside the platter")
        }
    }

    @Test
    fun theLeverIsMountedOnTheBasesEdgeAndTheArmrestStandsClearOfBoth() {
        val leverFromBase = (cueLeverPivot - plinthDeck.pivot).getDistance()
        assertTrue(leverFromBase in ARM_BASE_RADIUS - CUE_LEVER_RADIUS..ARM_BASE_RADIUS + CUE_LEVER_RADIUS)
        assertTrue((armRestCentre - plinthDeck.pivot).getDistance() > ARM_BASE_RADIUS + ARM_REST_RADIUS)
        assertTrue(distanceToSegment(armRestCentre, cueLeverPivot, cueLeverTip) > ARM_REST_RADIUS + CUE_LEVER_RADIUS)
    }

    @Test
    fun theStylusStopsShortOfTheLabel() {
        assertTrue((stylusAt(armDegreesFor(1f, plinthDeck), plinthDeck) - plinthDeck.centre).getDistance() > LABEL_RADIUS * RECORD_RADIUS)
    }

    @Test
    fun theArmMovesOnlyWhenProgressChangesVisibly() {
        val start = armDegreesFor(0f, plinthDeck)
        assertEquals(start, armAngleShown(start, armDegreesFor(0.002f, plinthDeck)))
        val later = armDegreesFor(0.1f, plinthDeck)
        assertEquals(later, armAngleShown(start, later))
        assertEquals(plinthDeck.restDegrees, armAngleShown(start, plinthDeck.restDegrees))
        val nowPlayingHeight = 1080f
        val stylusStep = (stylusAt(start + ARM_STEP_DEGREES, plinthDeck) - stylusAt(start, plinthDeck)).getDistance() * nowPlayingHeight
        assertTrue(stylusStep >= 3f, "a step moves the stylus $stylusStep px")
        assertTrue(abs(armDegreesFor(1f, plinthDeck) - start) / ARM_STEP_DEGREES >= 20, "the arm creeps in visible steps over a track")
    }

    @Test
    fun thePlinthContainsTheArm() {
        listOf(plinthDeck.restDegrees, armDegreesFor(0f, plinthDeck), armDegreesFor(1f, plinthDeck)).forEach { degrees ->
            armParts(degrees, plinthDeck).flatten().forEach { point -> assertTrue(plinth.holds(point), "arm at $degrees reaches $point") }
        }
    }
}
