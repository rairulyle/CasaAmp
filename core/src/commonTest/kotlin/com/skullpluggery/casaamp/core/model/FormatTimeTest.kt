package com.skullpluggery.casaamp.core.model

import kotlin.test.Test
import kotlin.test.assertEquals

class FormatTimeTest {
    @Test
    fun formatsMinutesAndSeconds() {
        assertEquals("0:00", formatTime(0.0))
        assertEquals("0:59", formatTime(59.9))
        assertEquals("4:34", formatTime(274.0))
    }

    @Test
    fun addsHoursPastAnHour() {
        assertEquals("1:02:05", formatTime(3725.0))
    }

    private fun spoken(seconds: Double) = spokenTime(seconds, { "$it h" }, { "$it min" }, { "$it s" })

    @Test
    fun saysOnlyThePartsThereAre() {
        assertEquals("1 min 12 s", spoken(72.9))
        assertEquals("4 min", spoken(240.0))
        assertEquals("59 s", spoken(59.0))
        assertEquals("1 h 2 min 5 s", spoken(3725.0))
        assertEquals("2 h 5 s", spoken(7205.0))
    }

    @Test
    fun saysZeroSecondsAtTheStart() {
        assertEquals("0 s", spoken(0.0))
        assertEquals("0 s", spoken(-1.0))
    }
}
