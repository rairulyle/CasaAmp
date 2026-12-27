package com.skullpluggery.casaamp.core.playback

import kotlin.test.Test
import kotlin.test.assertEquals

class SleepTimerTest {
    private fun presses(from: SleepTimer, endOfTrack: Boolean, count: Int) =
        generateSequence(from) { nextSleepTimer(it, endOfTrack) }.drop(1).take(count).toList()

    @Test fun stepsThroughTheTimesAndTheEndOfTheTrackToOff() = assertEquals(
        listOf(15, 30, 45, 60).map(SleepTimer::Minutes) + SleepTimer.EndOfTrack + SleepTimer.Off,
        presses(SleepTimer.Off, endOfTrack = true, count = 6),
    )

    @Test fun withoutAnEndOfTheTrackItGoesFromAnHourToOff() = assertEquals(
        listOf(SleepTimer.Minutes(60), SleepTimer.Off),
        presses(SleepTimer.Minutes(45), endOfTrack = false, count = 2),
    )

    @Test fun aRunningTimerStepsToTheNextLongerTimeThanWhatIsLeft() {
        assertEquals(SleepTimer.Minutes(30), nextSleepTimer(SleepTimer.Minutes(27), endOfTrack = true))
        assertEquals(SleepTimer.Minutes(15), nextSleepTimer(SleepTimer.Minutes(3), endOfTrack = true))
        assertEquals(SleepTimer.EndOfTrack, nextSleepTimer(SleepTimer.Minutes(90), endOfTrack = true))
    }

    @Test fun whatThePlayerReportsIsReadInMinutesLeft() {
        fun reported(expiresAt: Double?, mode: String? = null) = ReportedSleepTimer(expiresAt, mode).at(now = 1_000.0)
        assertEquals(SleepTimer.Off, reported(null))
        assertEquals(SleepTimer.Minutes(15), reported(1_900.4))
        assertEquals(SleepTimer.Minutes(15), reported(1_895.0, "duration"))
        assertEquals(SleepTimer.Minutes(14), reported(1_840.0))
        assertEquals(SleepTimer.Minutes(1), reported(990.0))
        assertEquals(SleepTimer.EndOfTrack, reported(1_100.0, "end_of_item"))
        assertEquals(SleepTimer.EndOfTrack, reported(null, "end_of_item"))
    }
}
