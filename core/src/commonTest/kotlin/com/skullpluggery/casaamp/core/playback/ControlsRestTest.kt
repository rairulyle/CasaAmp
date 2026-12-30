package com.skullpluggery.casaamp.core.playback

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
class ControlsRestTest {
    private val mayRest = MutableStateFlow(true)
    private val rest = ControlsRest(flowOf(ControlsStay.SECONDS_30))

    private fun TestScope.watching() = backgroundScope.launch { rest.watch(mayRest) }.also { runCurrent() }

    @Test fun theyGoAfterThirtySecondsWithoutUse() = runTest {
        watching()
        advanceTimeBy(30_000)
        assertTrue(rest.shown.value)
        runCurrent()
        assertFalse(rest.shown.value)
    }

    @Test fun everyUseStartsTheTimeAgain() = runTest {
        watching()
        repeat(3) {
            advanceTimeBy(29_000)
            assertFalse(rest.used())
        }
        advanceTimeBy(29_000)
        assertTrue(rest.shown.value)
        advanceTimeBy(1_001)
        assertFalse(rest.shown.value)
    }

    @Test fun theUseThatBringsThemBackSaysSoOnce() = runTest {
        watching()
        advanceTimeBy(30_001)
        assertEquals(listOf(true, false), listOf(rest.used(), rest.used()))
        assertTrue(rest.shown.value)
        advanceTimeBy(30_001)
        assertFalse(rest.shown.value)
    }

    @Test fun whatKeepsThemBringsThemBackAndTheTimeStartsOnceItIsOver() = runTest {
        watching()
        advanceTimeBy(30_001)
        mayRest.value = false
        runCurrent()
        assertTrue(rest.shown.value)
        advanceTimeBy(300_000)
        assertTrue(rest.shown.value)
        mayRest.value = true
        advanceTimeBy(29_000)
        assertTrue(rest.shown.value)
        advanceTimeBy(1_001)
        assertFalse(rest.shown.value)
    }

    @Test fun aPlayerOpenedAgainShowsThem() = runTest {
        val watch = watching()
        advanceTimeBy(30_001)
        watch.cancel()
        runCurrent()
        assertTrue(rest.shown.value)
    }

    @Test fun theyStayForTheTimeChosenAndForeverIfThatIsChosen() = ControlsStay.entries.forEach { stay ->
        runTest {
            val rest = ControlsRest(flowOf(stay))
            backgroundScope.launch { rest.watch(mayRest) }
            runCurrent()
            val time = stay.time?.inWholeMilliseconds
            advanceTimeBy(time ?: 3_600_000)
            assertTrue(rest.shown.value, "$stay")
            runCurrent()
            assertEquals(time == null, rest.shown.value, "$stay")
        }
    }

    @Test fun aTimeChosenMeanwhileCounts() = runTest {
        val stay = MutableStateFlow(ControlsStay.ALWAYS)
        val rest = ControlsRest(stay)
        backgroundScope.launch { rest.watch(mayRest) }
        advanceTimeBy(60_000)
        assertTrue(rest.shown.value)
        stay.value = ControlsStay.SECONDS_3
        advanceTimeBy(3_001)
        assertFalse(rest.shown.value)
    }

    @Test fun whileTheyRestTheCenterPausesAndAnArrowOnlyShowsThem() {
        assertEquals(RestingKey.Shows(PlayerAction.PLAY_PAUSE), keyWhile(resting = true, RemoteKey.CENTER))
        (RemoteKey.entries - RemoteKey.CENTER).forEach { assertEquals(RestingKey.Shows(null), keyWhile(resting = true, it), "$it") }
    }

    @Test fun aKeyThatIsNoRemotesOwnAndEveryKeyWhileTheyShowGoesOn() {
        assertEquals(RestingKey.Goes, keyWhile(resting = true, key = null))
        (RemoteKey.entries + null).forEach { assertEquals(RestingKey.Goes, keyWhile(resting = false, it), "$it") }
    }

    @Test fun theyRestOnlyWhileMusicPlaysAndNothingElseIsGoingOn() {
        assertTrue(controlsMayRest(playing = true, inUse = false, exploredByTouch = false))
        assertFalse(controlsMayRest(playing = false, inUse = false, exploredByTouch = false))
        assertFalse(controlsMayRest(playing = true, inUse = true, exploredByTouch = false))
        assertFalse(controlsMayRest(playing = true, inUse = false, exploredByTouch = true))
    }
}
