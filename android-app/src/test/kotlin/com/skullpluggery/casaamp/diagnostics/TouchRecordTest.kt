package com.skullpluggery.casaamp.diagnostics

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
class TouchRecordTest {
    private val lines = mutableListOf<String>()
    private val tap = Touch("the bar", 412.4f, 760.6f, 413f, 761f, dragged = false, taken = false)

    @Test
    fun aTouchIsToldByItsPlaceAndWhetherAnythingTookIt() = assertEquals(
        listOf("tap at 412, 761, on the bar, nothing took it", "drag from 412, 761 to 413, 400, on the bar, taken"),
        listOf(tap, tap.copy(toY = 400f, dragged = true, taken = true)).map(::lineOf),
    )

    @Test
    fun nothingIsRecordedUnlessAskedFor() = runTest {
        val record = TouchRecord(backgroundScope, lines::add)
        record.touched(tap)
        record.set(true)
        record.touched(tap)
        record.set(false)
        record.touched(tap)
        assertEquals(listOf("recording touches", lineOf(tap), "no longer recording touches"), lines)
    }

    @Test
    fun itEndsByItselfAndCountsAnewWhenAskedAgain() = runTest {
        val record = TouchRecord(backgroundScope, lines::add)
        record.set(true)
        advanceTimeBy(touchesRecordedFor - 1.seconds)
        record.set(false)
        record.set(true)
        advanceTimeBy(touchesRecordedFor - 1.seconds)
        assertTrue(record.on.value)
        advanceTimeBy(2.seconds)
        assertFalse(record.on.value)
    }
}
