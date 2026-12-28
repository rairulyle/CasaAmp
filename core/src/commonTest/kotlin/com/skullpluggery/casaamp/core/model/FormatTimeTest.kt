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
}
