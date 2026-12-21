package com.skullpluggery.casaamp.theme

import kotlin.test.Test
import kotlin.test.assertEquals

class RecordAngleTest {
    private val second = 1_000_000_000L

    @Test
    fun oneTurnTakesFiveSeconds() {
        assertEquals(72f, advanceRecordAngle(0f, second, speed = 1f), 0.01f)
        assertEquals(0f, advanceRecordAngle(0f, 5 * second, speed = 1f), 0.01f)
    }

    @Test
    fun wrapsPastAFullTurn() {
        assertEquals(12f, advanceRecordAngle(300f, second, speed = 1f), 0.01f)
    }

    @Test
    fun holdsItsAngleAtRestAndSlowsWithTheSpeed() {
        assertEquals(42f, advanceRecordAngle(42f, second, speed = 0f), 0.01f)
        assertEquals(78f, advanceRecordAngle(42f, second, speed = 0.5f), 0.01f)
    }
}
