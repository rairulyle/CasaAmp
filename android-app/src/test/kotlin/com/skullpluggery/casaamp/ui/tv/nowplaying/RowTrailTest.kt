package com.skullpluggery.casaamp.ui.tv.nowplaying

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RowTrailTest {
    private val trail = RowTrail(longestMs = 400)

    private fun glide(from: Long, by: Float, frames: Int = 10) = (0 until frames).forEach { frame ->
        trail.moved(by)
        assertTrue(trail.frame(from + frame * 16))
    }

    @Test
    fun aRowIsWhereTheLeadWasAMomentBefore() {
        trail.start(line = 3)
        trail.frame(0)
        glide(from = 16, by = 5f)
        assertEquals(0f, trail.lag(delayMs = 0))
        assertEquals(25f, trail.lag(delayMs = 80), 0.01f)
        assertEquals(50f, trail.lag(delayMs = 400), 0.01f)
    }

    @Test
    fun everyRowArrivesAndTheClockThenStops() {
        trail.start(line = 3)
        trail.frame(0)
        glide(from = 16, by = 5f)
        assertTrue(trail.frame(500))
        assertEquals(0f, trail.lag(delayMs = 100))
        assertTrue(trail.lag(delayMs = 400) > 0f)
        assertFalse(trail.frame(600))
        assertEquals(0f, trail.lag(delayMs = 400))
        assertFalse(trail.going)
    }

    @Test
    fun aLineThatComesBeforeTheRowsAreThereKeepsTheirOrder() {
        trail.start(line = 3)
        trail.frame(0)
        glide(from = 16, by = 5f)
        val before = trail.lag(delayMs = 100)
        trail.start(line = 4)
        assertEquals(3, trail.lead)
        assertEquals(before, trail.lag(delayMs = 100))
        assertFalse(trail.frame(2_000))
        trail.start(line = 5)
        assertEquals(5, trail.lead)
    }
}
