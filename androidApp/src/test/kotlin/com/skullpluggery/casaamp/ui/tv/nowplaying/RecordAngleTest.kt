package com.skullpluggery.casaamp.ui.tv.nowplaying

import kotlin.test.Test
import kotlin.test.assertEquals

class RecordAngleTest {
    private val second = 1_000_000_000L

    @Test
    fun turnsAtThirtyThreeAndAThirdRpm() {
        assertEquals(200f, advanceRecordAngle(0f, second, speed = 1f), 0.01f)
        assertEquals(360f * 100 / 3 / 60, advanceRecordAngle(0f, second, speed = 1f), 0.01f)
    }

    @Test
    fun wrapsPastAFullTurn() {
        assertEquals(140f, advanceRecordAngle(300f, second, speed = 1f), 0.01f)
    }

    @Test
    fun holdsItsAngleAtRestAndSlowsWithTheSpeed() {
        assertEquals(42f, advanceRecordAngle(42f, second, speed = 0f), 0.01f)
        assertEquals(142f, advanceRecordAngle(42f, second, speed = 0.5f), 0.01f)
    }
}
