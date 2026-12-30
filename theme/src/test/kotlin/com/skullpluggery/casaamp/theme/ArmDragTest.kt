package com.skullpluggery.casaamp.theme

import androidx.compose.ui.geometry.Offset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ArmDragTest {
    private val first = armDegreesFor(0f)
    private val last = armDegreesFor(1f)

    @Test
    fun theArmsAngleGivesBackThePlaceItStandsFor() = (0..100).map { it / 100f }.forEach { assertEquals(it, armPlaceAt(armDegreesFor(it))!!, 2e-3f) }

    @Test
    fun itTurnsWithTheFingerFromWhereItWasTaken() {
        val taken = armDegreesFor(0.3f)
        val grip = ArmGrip(taken, finger = taken + 4f)
        assertEquals(taken, grip.degreesAt(taken + 4f), 1e-3f)
        assertEquals(taken + 2f, grip.degreesAt(taken + 6f), 1e-3f)
    }

    @Test
    fun onTheRecordItStopsAtBothEndsOfTheTrack() {
        val grip = ArmGrip(armDegreesFor(0.5f), finger = 100f)
        assertEquals(first, grip.degreesAt(0f))
        assertEquals(last, grip.degreesAt(180f))
        assertEquals(0f, armPlaceAt(first)!!, 1e-3f)
        assertEquals(1f, armPlaceAt(last)!!, 1e-3f)
    }

    @Test
    fun fromItsRestItCanBeLaidOnTheRecordOrBack() {
        val grip = ArmGrip(ARM_REST_DEGREES, finger = ARM_REST_DEGREES)
        assertEquals(ARM_REST_DEGREES, grip.degreesAt(0f))
        assertNull(armPlaceAt(ARM_REST_DEGREES))
        assertNull(armPlaceAt(grip.degreesAt(first - 2f)))
        assertEquals(0.5f, armPlaceAt(grip.degreesAt(armDegreesFor(0.5f)))!!, 1e-2f)
    }

    @Test
    fun aFingerTakesItAtTheHeadAndAlongTheTubeOnly() {
        val room = 26f / 460f
        listOf(ARM_REST_DEGREES, first, last).forEach { degrees ->
            assertTrue(onArm(stylusAt(degrees), degrees, room))
            assertTrue(onArm(armPivot + unit(degrees) * 0.4f + unit(degrees + 90f) * room * 0.9f, degrees, room))
            assertFalse(onArm(armPivot, degrees, room))
            assertFalse(onArm(armPivot + unit(degrees) * 0.4f + unit(degrees + 90f) * room * 1.1f, degrees, room))
            assertFalse(onArm(spindle, degrees, room))
        }
    }

    @Test
    fun onlyAMovementAcrossTakesIt() {
        assertTrue(isAcrossArm(Offset(-20f, 3f), first))
        assertFalse(isAcrossArm(Offset(0f, 20f), first), "a pull at the sheet")
        assertFalse(isAcrossArm(Offset(0f, 20f), ARM_REST_DEGREES))
    }
}
