package com.skullpluggery.casaamp.core.diagnostics

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class RoundTripTest {
    @Test fun nothingMeasuredHasNoFigures() = assertNull(roundTripOf(emptyList()))

    @Test fun theLatestIsTheLastSample() =
        assertEquals(RoundTrip(latestMs = 30, minMs = 10, medianMs = 20, maxMs = 90), roundTripOf(listOf(0.020, 0.090, 0.010, 0.020, 0.030)))

    @Test fun theMedianOfAnEvenCountIsBetweenTheMiddleTwo() =
        assertEquals(RoundTrip(latestMs = 40, minMs = 10, medianMs = 25, maxMs = 40), roundTripOf(listOf(0.010, 0.020, 0.030, 0.040)))
}
