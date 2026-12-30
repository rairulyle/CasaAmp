package com.skullpluggery.casaamp.theme

import kotlin.test.Test
import kotlin.test.assertEquals

class RecordAngleTest {
    private val second = 1_000_000_000L

    @Test
    fun itTurns26DegreesASecond() {
        assertEquals(26f, advanceRecordAngle(0f, second, speed = 1f), 0.01f)
        assertEquals(260f, advanceRecordAngle(0f, 10 * second, speed = 1f), 0.01f)
    }

    @Test
    fun wrapsPastAFullTurn() {
        assertEquals(16f, advanceRecordAngle(350f, second, speed = 1f), 0.01f)
    }

    @Test
    fun holdsItsAngleAtRestAndSlowsWithTheSpeed() {
        assertEquals(42f, advanceRecordAngle(42f, second, speed = 0f), 0.01f)
        assertEquals(55f, advanceRecordAngle(42f, second, speed = 0.5f), 0.01f)
    }
}
