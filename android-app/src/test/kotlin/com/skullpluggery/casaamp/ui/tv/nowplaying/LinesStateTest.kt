package com.skullpluggery.casaamp.ui.tv.nowplaying

import androidx.compose.runtime.snapshots.Snapshot
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalCoroutinesApi::class)
class LinesStateTest {
    private val state = LinesState().apply { current = 2 }

    private fun TestScope.following() = backgroundScope.launch { state.followAgain() }.also { runCurrent() }

    private fun TestScope.change(block: LinesState.() -> Unit) {
        state.block()
        Snapshot.sendApplyNotifications()
        runCurrent()
    }

    @Test
    fun aHighlightedLineHoldsTheLyricsForAFewSecondsAfterTheLastKey() = runTest {
        following()
        change { choose(5, seeks = false) }
        advanceTimeBy(LYRICS_USE_MILLIS - 1)
        change { choose(6, seeks = false) }
        advanceTimeBy(LYRICS_USE_MILLIS - 1)
        assertEquals(6, state.centre)
        advanceTimeBy(2)
        assertEquals(2, state.centre)
    }

    @Test
    fun aLineSoughtHoldsUntilTheSongIsThere() = runTest {
        following()
        change { choose(6, seeks = true) }
        change { leave() }
        change { current = 5 }
        assertEquals(6, state.centre)
        change { current = 6 }
        change { current = 7 }
        assertEquals(7, state.centre)
    }

    @Test
    fun aSeekThatFailsGivesTheLyricsBackToTheSong() = runTest {
        following()
        change { choose(6, seeks = true) }
        advanceTimeBy(LYRICS_USE_MILLIS + 1)
        assertEquals(2, state.centre)
    }

    @Test
    fun leavingTheLyricsFollowsTheSongAtOnce() = runTest {
        following()
        change { choose(5, seeks = false) }
        change { leave() }
        assertEquals(2, state.centre)
    }

    @Test
    fun aLineMovedToIsLookedAroundFromAndOneSoughtIsNot() {
        state.choose(5, seeks = false)
        assertEquals(true, state.looksAround)
        state.choose(5, seeks = true)
        assertEquals(false, state.looksAround)
        state.follow()
        assertEquals(false, state.looksAround)
    }
}
