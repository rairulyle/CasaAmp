package com.skullpluggery.casaamp.ui.tv.frame

import kotlin.test.Test
import kotlin.test.assertEquals

class SongPullTest {
    private fun step(moved: Float, speed: Float = 0f, canSkip: Boolean = true) = songStep(moved, speed, fling = 1.5f, canSkip)

    @Test fun aSongPulledPastTheMiddleGivesWayToTheOneOnThatSide() {
        assertEquals(SongStep.Next, step(-0.6f))
        assertEquals(SongStep.Previous, step(0.6f))
        listOf(-0.4f, 0f, 0.4f).forEach { assertEquals(SongStep.None, step(it)) }
    }

    @Test fun aFlickNeedsNotGoFar() {
        assertEquals(SongStep.Next, step(-0.1f, speed = -2f))
        assertEquals(SongStep.Previous, step(0.1f, speed = 2f))
    }

    @Test fun aFlickBackTakesTheSongBack() {
        assertEquals(SongStep.None, step(-0.6f, speed = 2f))
        assertEquals(SongStep.None, step(0.6f, speed = -2f))
    }

    @Test fun withoutAnotherSongItOnlyGivesALittle() {
        assertEquals(SongStep.None, step(-0.9f, speed = -9f, canSkip = false))
        assertEquals(-0.15f, pulledTo(-0.5f, canSkip = false))
        assertEquals(-0.5f, pulledTo(-0.5f, canSkip = true))
        assertEquals(1f, pulledTo(1.4f, canSkip = true))
    }
}
