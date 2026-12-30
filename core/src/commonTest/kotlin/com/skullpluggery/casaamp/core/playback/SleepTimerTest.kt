package com.skullpluggery.casaamp.core.playback

import kotlin.test.Test
import kotlin.test.assertEquals

class SleepTimerTest {
    @Test fun aRunningTimerCanBeTurnedOff() {
        val times = listOf(15, 30, 45, 60).map(SleepTimer::Minutes)
        assertEquals(times, sleepTimerChoices(SleepTimer.Off, endOfTrack = false))
        assertEquals(times + SleepTimer.EndOfTrack, sleepTimerChoices(SleepTimer.Off, endOfTrack = true))
        assertEquals(listOf(SleepTimer.Off) + times + SleepTimer.EndOfTrack, sleepTimerChoices(SleepTimer.Minutes(12), endOfTrack = true))
        assertEquals(listOf(SleepTimer.Off) + times, sleepTimerChoices(SleepTimer.EndOfTrack, endOfTrack = false))
    }

    @Test fun aLengthOfOnesOwnStartsFromWhatIsLeft() {
        assertEquals(SleepTimer.Minutes(60), ownSleepLength(SleepTimer.Off))
        assertEquals(SleepTimer.Minutes(60), ownSleepLength(SleepTimer.EndOfTrack))
        assertEquals(SleepTimer.Minutes(15), ownSleepLength(SleepTimer.Minutes(12)))
        assertEquals(SleepTimer.Minutes(50), ownSleepLength(SleepTimer.Minutes(50)))
    }

    @Test fun itIsSteppedInFiveMinutesWithinItsLimits() {
        assertEquals(SleepTimer.Minutes(55), SleepTimer.Minutes(60).stepped(longer = false))
        assertEquals(SleepTimer.Minutes(5), SleepTimer.Minutes(5).stepped(longer = false))
        assertEquals(SleepTimer.Minutes(720), SleepTimer.Minutes(720).stepped(longer = true))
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
