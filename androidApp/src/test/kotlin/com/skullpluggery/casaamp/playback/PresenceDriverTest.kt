package com.skullpluggery.casaamp.playback

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

private val absent = Presence(wanted = false, serviceRunning = false)
private val present = Presence(wanted = true, serviceRunning = false)
private val playing = Presence(wanted = true, serviceRunning = true)

@OptIn(ExperimentalCoroutinesApi::class)
private class DriverHarness(scope: TestScope) {
    val foreground = MutableStateFlow(false)
    val isPlaying = MutableStateFlow(false)
    var starts = 0
    val driver = PresenceDriver(
        foreground = foreground,
        playing = isPlaying,
        now = { scope.testScheduler.currentTime },
        scope = scope.backgroundScope,
        startService = { starts++ },
    )
    val presence: Presence get() = driver.presence.value
}

@OptIn(ExperimentalCoroutinesApi::class)
class PresenceDriverTest {
    private fun test(body: suspend TestScope.(DriverHarness) -> Unit) = runTest(UnconfinedTestDispatcher()) {
        body(DriverHarness(this))
    }

    @Test
    fun foregroundIsWanted() = test { h ->
        h.foreground.value = true
        assertEquals(present, h.presence)
        advanceTimeBy(600_000)
        assertEquals(present, h.presence)
        assertEquals(0, h.starts)
    }

    @Test
    fun leavingWhilePlayingKeepsTheSpeakerAndStartsNothingNew() = test { h ->
        h.foreground.value = true
        h.isPlaying.value = true
        assertEquals(playing, h.presence)
        assertEquals(1, h.starts)
        h.foreground.value = false
        advanceTimeBy(600_000)
        assertEquals(playing, h.presence)
        h.isPlaying.value = false
        advanceTimeBy(10_000)
        h.isPlaying.value = true
        assertEquals(playing, h.presence)
        assertEquals(1, h.starts)
    }

    @Test
    fun leavingWhilePausedDropsTheSpeakerAfter30Seconds() = test { h ->
        h.foreground.value = true
        h.foreground.value = false
        advanceTimeBy(29_999)
        assertEquals(present, h.presence)
        advanceTimeBy(2)
        assertEquals(absent, h.presence)
    }

    @Test
    fun playbackStoppingInTheBackgroundDropsTheSpeakerAfter60Seconds() = test { h ->
        h.foreground.value = true
        h.isPlaying.value = true
        h.foreground.value = false
        advanceTimeBy(300_000)
        h.isPlaying.value = false
        advanceTimeBy(5_001)
        assertEquals(present, h.presence)
        advanceTimeBy(54_998)
        assertEquals(present, h.presence)
        advanceTimeBy(2)
        assertEquals(absent, h.presence)
    }

    @Test
    fun aBriefGapInPlaybackKeepsTheService() = test { h ->
        h.foreground.value = true
        h.isPlaying.value = true
        h.isPlaying.value = false
        advanceTimeBy(4_999)
        assertEquals(playing, h.presence)
        h.isPlaying.value = true
        assertEquals(1, h.starts)
        h.isPlaying.value = false
        advanceTimeBy(5_001)
        assertEquals(present, h.presence)
    }

    @Test
    fun returningToTheForegroundRestoresTheSpeaker() = test { h ->
        h.foreground.value = true
        h.foreground.value = false
        advanceTimeBy(31_000)
        assertEquals(absent, h.presence)
        h.foreground.value = true
        assertEquals(present, h.presence)

        h.foreground.value = false
        h.isPlaying.value = true
        assertEquals(playing, h.presence)
        assertEquals(0, h.starts)
        h.foreground.value = true
        assertEquals(1, h.starts)
    }

    @Test
    fun deadlinesAreRescheduledWhenInputsChange() = test { h ->
        h.foreground.value = true
        h.foreground.value = false
        advanceTimeBy(20_000)
        h.foreground.value = true
        advanceTimeBy(5_000)
        h.foreground.value = false
        advanceTimeBy(29_999)
        assertEquals(present, h.presence)
        advanceTimeBy(2)
        assertEquals(absent, h.presence)

        h.foreground.value = true
        h.foreground.value = false
        advanceTimeBy(20_000)
        h.isPlaying.value = true
        advanceTimeBy(5_000)
        h.isPlaying.value = false
        advanceTimeBy(59_999)
        assertEquals(present, h.presence)
        advanceTimeBy(2)
        assertEquals(absent, h.presence)
    }
}
