package com.skullpluggery.casaamp.core.playback

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ArmTravelTest {
    private val travel = ArmTravel(reach = 0.86f, toSpindle = 0.74f, first = 0.55f, last = 0.4f)

    @Test fun thePlaceIsReadBackFromTheArm() = (0..100).map { it / 100f }.forEach { assertEquals(it, travel.progressAt(travel.turnAt(it)), 1e-3f) }

    @Test fun theArmTurnsTowardsTheMiddleAllTheWay() {
        val turns = (0..100).map { travel.turnAt(it / 100f) }
        assertEquals(turns.sortedDescending().distinct(), turns)
    }

    @Test fun pastEitherEndIsThatEnd() {
        assertEquals(0f, travel.progressAt(travel.turnAt(0f) + 20f))
        assertEquals(1f, travel.progressAt(travel.turnAt(1f) - 20f))
        assertEquals(travel.turnAt(0f), travel.turnAt(-1f))
        assertEquals(travel.turnAt(1f), travel.turnAt(2f))
        assertTrue(travel.progressAt(0f) == 1f)
    }
}
