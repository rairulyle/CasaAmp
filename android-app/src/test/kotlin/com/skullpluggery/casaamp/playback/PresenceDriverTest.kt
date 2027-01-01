package com.skullpluggery.casaamp.playback

import com.skullpluggery.casaamp.core.playback.OtherSpeaker
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private val absent = Presence(wanted = false, serviceRunning = false)
private val present = Presence(wanted = true, serviceRunning = true)

@OptIn(ExperimentalCoroutinesApi::class)
private class DriverHarness(scope: TestScope) {
    val foreground = MutableStateFlow(false)
    val isPlaying = MutableStateFlow(false)
    val asked = MutableStateFlow(false)
    val signedIn = MutableStateFlow(true)
    val useAsSpeaker = MutableStateFlow(true)
    val other = MutableStateFlow(OtherSpeaker.NONE)
    val serviceInForeground = MutableStateFlow(false)
    var starts = 0
    var pauses = 0
    val driver = PresenceDriver(
        foreground = foreground,
        playing = isPlaying,
        asked = asked,
        signedIn = signedIn,
        useAsSpeaker = useAsSpeaker,
        other = other,
        serviceInForeground = serviceInForeground,
        now = { scope.testScheduler.currentTime },
        scope = scope.backgroundScope,
        startService = { starts++ },
        pauseUnprotected = { pauses++ },
    )
    val presence: Presence get() = driver.presence.value
    val serviceWanted: Boolean get() = driver.serviceWanted.value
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
        assertTrue(h.serviceWanted)
        assertEquals(1, h.starts)
        advanceTimeBy(600_000)
        assertEquals(present, h.presence)
        assertEquals(1, h.starts)
    }

    @Test
    fun aCarWantsTheSpeakerWithoutTheApp() = test { h ->
        assertEquals(present, h.presence, "just started")
        advanceTimeBy(30_001)
        assertEquals(absent, h.presence)
        h.asked.value = true
        advanceTimeBy(600_000)
        assertEquals(present, h.presence)
        assertEquals(0, h.starts, "the car binds the service, which may not be started from the background")
        h.asked.value = false
        advanceTimeBy(1)
        assertEquals(absent, h.presence)
    }

    @Test
    fun whatIsAskedForInTheBackgroundKeepsTheSpeakerUntilItSoundsAndAfter() = test { h ->
        advanceTimeBy(30_001)
        h.asked.value = true
        advanceTimeBy(20_000)
        val seen = mutableListOf<Presence>()
        backgroundScope.launch { h.driver.presence.collect { seen += it } }
        h.serviceInForeground.value = true
        h.isPlaying.value = true
        h.asked.value = false
        advanceTimeBy(600_000)
        assertEquals(listOf(present), seen, "never let go in between")
        assertEquals(0, h.pauses)
    }

    @Test
    fun leavingWhilePlayingKeepsTheSpeakerAndStartsNothingNew() = test { h ->
        h.foreground.value = true
        h.isPlaying.value = true
        h.serviceInForeground.value = true
        h.foreground.value = false
        advanceTimeBy(600_000)
        assertEquals(present, h.presence)
        h.isPlaying.value = false
        advanceTimeBy(10_000)
        h.isPlaying.value = true
        assertEquals(present, h.presence)
        assertEquals(1, h.starts)
        assertEquals(0, h.pauses)
    }

    @Test
    fun leavingWhilePausedDropsTheSpeakerAfter30Seconds() = test { h ->
        h.foreground.value = true
        h.foreground.value = false
        advanceTimeBy(29_999)
        assertEquals(present, h.presence)
        assertTrue(h.serviceWanted)
        advanceTimeBy(2)
        assertEquals(absent, h.presence)
        assertFalse(h.serviceWanted)
    }

    @Test
    fun playbackStoppingInTheBackgroundDropsTheSpeakerAfter60Seconds() = test { h ->
        h.foreground.value = true
        h.isPlaying.value = true
        h.serviceInForeground.value = true
        h.foreground.value = false
        advanceTimeBy(300_000)
        assertEquals(0, h.pauses)
        h.isPlaying.value = false
        assertEquals(present, h.presence)
        advanceTimeBy(59_999)
        assertEquals(present, h.presence)
        advanceTimeBy(2)
        assertEquals(absent, h.presence)
        assertFalse(h.serviceWanted)
    }

    @Test
    fun returningToTheForegroundRestoresTheSpeaker() = test { h ->
        h.foreground.value = true
        h.foreground.value = false
        advanceTimeBy(31_000)
        assertEquals(absent, h.presence)
        h.foreground.value = true
        assertEquals(present, h.presence)
        assertTrue(h.serviceWanted)
        assertEquals(2, h.starts)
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
        h.serviceInForeground.value = true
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

    @Test
    fun theServiceIsOnlyWantedWhileSignedIn() = test { h ->
        h.signedIn.value = false
        h.foreground.value = true
        assertFalse(h.serviceWanted)
        assertEquals(0, h.starts)
        h.signedIn.value = true
        assertTrue(h.serviceWanted)
        assertEquals(1, h.starts)
        h.signedIn.value = false
        assertFalse(h.serviceWanted)
    }

    @Test
    fun aDeviceThatIsNotASpeakerRunsNothing() = test { h ->
        h.useAsSpeaker.value = false
        h.foreground.value = true
        assertEquals(absent, h.presence)
        assertEquals(0, h.starts)
        h.useAsSpeaker.value = true
        assertEquals(present, h.presence)
        assertEquals(1, h.starts)
        h.useAsSpeaker.value = false
        assertEquals(absent, h.presence)
        assertFalse(h.serviceWanted)
    }

    private fun TestScope.leaveWhileAnotherPlays(h: DriverHarness) {
        h.foreground.value = true
        h.other.value = OtherSpeaker.PLAYING
        h.serviceInForeground.value = true
        h.foreground.value = false
        advanceTimeBy(600_000)
    }

    @Test
    fun anotherSpeakerThatPlaysKeepsTheServiceButNotThisDeviceAsASpeaker() = test { h ->
        leaveWhileAnotherPlays(h)
        assertTrue(h.serviceWanted)
        assertTrue(h.driver.controlsOther.value)
        assertTrue(h.driver.otherPlays)
        assertEquals(absent, h.presence)
        assertEquals(1, h.starts)
        assertEquals(0, h.pauses)
    }

    @Test
    fun aDeviceThatIsNotASpeakerStillControlsAnother() = test { h ->
        h.useAsSpeaker.value = false
        h.foreground.value = true
        assertEquals(0, h.starts)
        h.other.value = OtherSpeaker.PLAYING
        assertEquals(1, h.starts)
        assertTrue(h.serviceWanted)
    }

    @Test
    fun aPauseElsewhereKeepsTheControlsForAMinute() = test { h ->
        leaveWhileAnotherPlays(h)
        h.other.value = OtherSpeaker.SILENT
        assertFalse(h.driver.otherPlays)
        advanceTimeBy(59_999)
        assertTrue(h.serviceWanted)
        h.other.value = OtherSpeaker.PLAYING
        advanceTimeBy(600_000)
        assertTrue(h.serviceWanted, "gone on with in time")
        h.other.value = OtherSpeaker.SILENT
        advanceTimeBy(60_001)
        assertFalse(h.serviceWanted)
        assertFalse(h.driver.controlsOther.value)
    }

    @Test
    fun whatStartsElsewhereWhileTheAppIsAwayWaitsForItToBeOpened() = test { h ->
        leaveWhileAnotherPlays(h)
        h.other.value = OtherSpeaker.SILENT
        advanceTimeBy(61_000)
        h.other.value = OtherSpeaker.PLAYING
        assertFalse(h.serviceWanted)
        assertFalse(h.driver.controlsOther.value)
        advanceTimeBy(600_000)
        assertFalse(h.serviceWanted)
        h.foreground.value = true
        assertTrue(h.driver.controlsOther.value)
        assertEquals(2, h.starts)
    }

    @Test
    fun withoutControlsForOthersTheServiceEndsAsItAlwaysDid() = test { h ->
        leaveWhileAnotherPlays(h)
        h.other.value = OtherSpeaker.NONE
        assertFalse(h.serviceWanted)
        h.foreground.value = true
        h.foreground.value = false
        advanceTimeBy(30_001)
        assertFalse(h.serviceWanted)
    }

    @Test
    fun signingOutEndsTheControlsOfAnotherSpeaker() = test { h ->
        leaveWhileAnotherPlays(h)
        h.signedIn.value = false
        assertFalse(h.serviceWanted)
    }

    @Test
    fun theControlsStayWithThisDeviceWhilePausedThoughAnotherPlays() = test { h ->
        h.foreground.value = true
        h.isPlaying.value = true
        h.serviceInForeground.value = true
        h.foreground.value = false
        h.isPlaying.value = false
        h.other.value = OtherSpeaker.PLAYING
        assertFalse(h.driver.controlsOther.value)
        assertTrue(h.serviceWanted)
        advanceTimeBy(60_001)
        assertFalse(h.serviceWanted)
    }

    @Test
    fun aRefusedPromotionForAnotherSpeakerPausesNothingHere() = test { h ->
        h.foreground.value = true
        h.other.value = OtherSpeaker.PLAYING
        h.driver.refusePlayback()
        assertEquals(0, h.pauses)
        h.other.value = OtherSpeaker.NONE
        h.driver.refusePlayback()
        assertEquals(1, h.pauses)
    }

    @Test
    fun playbackStartingInTheBackgroundWithoutForegroundIsPaused() = test { h ->
        h.foreground.value = true
        h.isPlaying.value = true
        h.isPlaying.value = false
        assertEquals(0, h.pauses)
        h.foreground.value = false
        advanceTimeBy(10_000)
        h.isPlaying.value = true
        advanceTimeBy(2_001)
        assertEquals(1, h.pauses)
        assertEquals(present, h.presence)
    }

    @Test
    fun aStartThatIsPromotedWithinTwoSecondsIsNotPaused() = test { h ->
        h.foreground.value = true
        h.foreground.value = false
        h.isPlaying.value = true
        advanceTimeBy(1_500)
        h.serviceInForeground.value = true
        advanceTimeBy(10_000)
        assertEquals(0, h.pauses)
    }

    @Test
    fun aStartStillUnprotectedAfterTwoSecondsIsPaused() = test { h ->
        h.foreground.value = true
        h.foreground.value = false
        h.isPlaying.value = true
        advanceTimeBy(1_999)
        assertEquals(0, h.pauses)
        advanceTimeBy(2)
        assertEquals(1, h.pauses)
        h.isPlaying.value = false
        advanceTimeBy(60_000)
        assertEquals(1, h.pauses)
    }

    @Test
    fun aPauseThatDoesNotHelpIsTriedAgainForAMinute() = test { h ->
        h.foreground.value = true
        h.foreground.value = false
        h.isPlaying.value = true
        advanceTimeBy(7_001)
        assertEquals(2, h.pauses)
        advanceTimeBy(600_000)
        assertEquals(12, h.pauses)
    }

    @Test
    fun playbackThatLosesItsForegroundServiceInTheBackgroundIsPaused() = test { h ->
        h.foreground.value = true
        h.isPlaying.value = true
        h.serviceInForeground.value = true
        h.foreground.value = false
        advanceTimeBy(300_000)
        assertEquals(0, h.pauses)
        h.serviceInForeground.value = false
        advanceTimeBy(2_001)
        assertEquals(1, h.pauses)
    }

    @Test
    fun aWaitIsCancelledByReturningToTheForeground() = test { h ->
        h.foreground.value = true
        h.foreground.value = false
        h.isPlaying.value = true
        advanceTimeBy(1_000)
        h.foreground.value = true
        advanceTimeBy(500)
        h.foreground.value = false
        advanceTimeBy(600)
        assertEquals(0, h.pauses)
    }

    @Test
    fun leavingAgainBeforeThePromotionStartsTheWaitAgain() = test { h ->
        h.foreground.value = true
        h.foreground.value = false
        h.isPlaying.value = true
        advanceTimeBy(1_000)
        h.foreground.value = true
        advanceTimeBy(500)
        h.foreground.value = false
        advanceTimeBy(2_001)
        assertEquals(1, h.pauses)
    }

    @Test
    fun aStartThatStopsOnItsOwnWithinTwoSecondsDoesNothing() = test { h ->
        h.foreground.value = true
        h.foreground.value = false
        h.isPlaying.value = true
        advanceTimeBy(1_000)
        h.isPlaying.value = false
        advanceTimeBy(10_000)
        assertEquals(0, h.pauses)
    }

    @Test
    fun playbackResumingWhileTheServiceIsForegroundIsAllowed() = test { h ->
        h.foreground.value = true
        h.isPlaying.value = true
        h.serviceInForeground.value = true
        h.foreground.value = false
        h.isPlaying.value = false
        advanceTimeBy(20_000)
        h.isPlaying.value = true
        assertEquals(0, h.pauses)
    }
}
