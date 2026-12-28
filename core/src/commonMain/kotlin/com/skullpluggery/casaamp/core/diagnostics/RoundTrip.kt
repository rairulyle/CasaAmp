package com.skullpluggery.casaamp.core.diagnostics

import kotlin.math.roundToInt

private const val MILLIS_PER_SECOND = 1000

data class RoundTrip(val latestMs: Int, val minMs: Int, val medianMs: Int, val maxMs: Int)

/** [seconds] are the recent samples, newest last. */
fun roundTripOf(seconds: List<Double>): RoundTrip? {
    if (seconds.isEmpty()) return null
    val sorted = seconds.sorted()
    val median = (sorted[(sorted.size - 1) / 2] + sorted[sorted.size / 2]) / 2
    return RoundTrip(millis(seconds.last()), millis(sorted.first()), millis(median), millis(sorted.last()))
}

private fun millis(seconds: Double) = (seconds * MILLIS_PER_SECOND).roundToInt()
