package com.skullpluggery.casaamp.ui.common

import com.skullpluggery.casaamp.core.model.PlayOption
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

private val counting = IdleConditions(playing = true, browsing = true, typing = false, panelOpen = false, enabled = true, resumed = true)

@OptIn(ExperimentalCoroutinesApi::class)
class NowPlayingOpeningTest {
    @Test fun opensAfterAUserPlaySucceeds() {
        assertTrue(opensNowPlaying(PlayOption.PLAY, succeeded = true, enabled = true, nowPlayingOpen = false))
        assertTrue(opensNowPlaying(PlayOption.REPLACE, succeeded = true, enabled = true, nowPlayingOpen = false))
    }

    @Test fun doesNotOpenWhenThePreferenceIsOff() =
        assertFalse(opensNowPlaying(PlayOption.PLAY, succeeded = true, enabled = false, nowPlayingOpen = false))

    @Test fun doesNotOpenWhenTheCommandFails() =
        assertFalse(opensNowPlaying(PlayOption.REPLACE, succeeded = false, enabled = true, nowPlayingOpen = false))

    @Test fun doesNotOpenForResumeOrMediaKeys() {
        assertFalse(opensNowPlaying(null, succeeded = true, enabled = true, nowPlayingOpen = false))
        assertFalse(opensNowPlaying(PlayOption.NEXT, succeeded = true, enabled = true, nowPlayingOpen = false))
        assertFalse(opensNowPlaying(PlayOption.ADD, succeeded = true, enabled = true, nowPlayingOpen = false))
    }

    @Test fun doesNotOpenTwice() =
        assertFalse(opensNowPlaying(PlayOption.PLAY, succeeded = true, enabled = true, nowPlayingOpen = true))

    private class Watched(scope: TestScope, initial: IdleConditions) {
        val conditions = MutableStateFlow(initial)
        val watch = IdleWatch()
        var opened = 0

        init {
            scope.backgroundScope.launch { watch.watch(conditions) { opened++ } }
            scope.runCurrent()
        }
    }

    private fun TestScope.advance(seconds: Int) {
        advanceTimeBy(seconds * 1_000L)
        runCurrent()
    }

    @Test fun idleOpensNowPlayingAfterAMinuteOfPlayback() = runTest {
        val idle = Watched(this, counting)
        advance(59)
        assertEquals(0, idle.opened)
        advance(1)
        assertEquals(1, idle.opened)
    }

    @Test fun aKeyPressRestartsTheIdleCount() = runTest {
        val idle = Watched(this, counting)
        advance(50)
        idle.watch.keyPressed()
        advance(50)
        assertEquals(0, idle.opened)
        advance(10)
        assertEquals(1, idle.opened)
    }

    @Test fun idleNeverFiresWhilePausedTypingOrWithAPanelOpen() = runTest {
        listOf(
            counting.copy(playing = false),
            counting.copy(typing = true),
            counting.copy(panelOpen = true),
            counting.copy(browsing = false),
            counting.copy(resumed = false),
        ).forEach { conditions ->
            val idle = Watched(this, conditions)
            advance(120)
            assertEquals(0, idle.opened, "$conditions")
        }
        val idle = Watched(this, counting.copy(panelOpen = true))
        advance(50)
        idle.conditions.value = counting
        advance(50)
        assertEquals(0, idle.opened)
        advance(10)
        assertEquals(1, idle.opened)
    }

    @Test fun idleRespectsThePreference() = runTest {
        val idle = Watched(this, counting.copy(enabled = false))
        advance(120)
        assertEquals(0, idle.opened)
        idle.conditions.value = counting
        advance(60)
        assertEquals(1, idle.opened)
    }

    @Test fun idleCountsAFullMinuteAgainWhenTheAppComesBack() = runTest {
        val idle = Watched(this, counting)
        advance(50)
        idle.conditions.value = counting.copy(resumed = false)
        advance(120)
        assertEquals(0, idle.opened)
        idle.conditions.value = counting
        advance(59)
        assertEquals(0, idle.opened)
        advance(1)
        assertEquals(1, idle.opened)
    }
}
