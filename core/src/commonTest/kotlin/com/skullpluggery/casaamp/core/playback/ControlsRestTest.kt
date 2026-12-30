package com.skullpluggery.casaamp.core.playback

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ControlsRestTest {
    private val mayRest = MutableStateFlow(true)
    private val rest = ControlsRest()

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

    @Test fun theyRestOnlyWhileMusicPlaysAndNothingElseIsGoingOn() {
        assertTrue(controlsMayRest(playing = true, inUse = false, exploredByTouch = false))
        assertFalse(controlsMayRest(playing = false, inUse = false, exploredByTouch = false))
        assertFalse(controlsMayRest(playing = true, inUse = true, exploredByTouch = false))
        assertFalse(controlsMayRest(playing = true, inUse = false, exploredByTouch = true))
    }
}
