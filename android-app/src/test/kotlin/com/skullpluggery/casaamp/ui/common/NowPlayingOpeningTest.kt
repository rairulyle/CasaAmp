package com.skullpluggery.casaamp.ui.common

import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.api.MaException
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
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private val counting = IdleConditions(playing = true, browsing = true, typing = false, panelOpen = false, enabled = true, resumed = true)

@OptIn(ExperimentalCoroutinesApi::class)
class NowPlayingOpeningTest {
    @Test fun opensAfterAUserPlay() {
        assertTrue(opensNowPlaying(PlayOption.PLAY, enabled = true, nowPlayingOpen = false))
        assertTrue(opensNowPlaying(PlayOption.REPLACE, enabled = true, nowPlayingOpen = false))
    }

    @Test fun doesNotOpenWhenThePreferenceIsOff() =
        assertFalse(opensNowPlaying(PlayOption.PLAY, enabled = false, nowPlayingOpen = false))

    @Test fun doesNotOpenForPlayNextOrAddToQueue() {
        assertFalse(opensNowPlaying(PlayOption.NEXT, enabled = true, nowPlayingOpen = false))
        assertFalse(opensNowPlaying(PlayOption.ADD, enabled = true, nowPlayingOpen = false))
    }

    @Test fun doesNotOpenTwice() =
        assertFalse(opensNowPlaying(PlayOption.PLAY, enabled = true, nowPlayingOpen = true))

    @Test fun aPlayTheSpeakerTookIsReportedOnce() = runTest {
        val played = mutableListOf<PlayOption>()
        startPlay(PlayOption.PLAY, done = null, connecting = { false }, play = { true }, show = {}, played = { played += it })
        assertEquals(listOf(PlayOption.PLAY), played)
    }

    @Test fun aPlayWithNoSpeakerToStartIsNotReported() = runTest {
        val played = mutableListOf<PlayOption>()
        val shown = mutableListOf<PlaybackMessage>()
        startPlay(PlayOption.PLAY, done = null, connecting = { false }, play = { false }, show = { shown += it }, played = { played += it })
        assertTrue(played.isEmpty())
        assertEquals(R.string.playback_pick_speaker, shown.single().text)
    }

    @Test fun aPlayWhoseCommandFailedIsNotReported() = runTest {
        val played = mutableListOf<PlayOption>()
        assertFailsWith<MaException> {
            startPlay(PlayOption.PLAY, done = null, connecting = { false }, play = { throw MaException(999, "failed") }, show = {}, played = { played += it })
        }
        assertTrue(played.isEmpty())
    }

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

    @Test fun whatWasAskedForCountsOnlyIfNothingWasTouchedMeanwhile() = runTest {
        val idle = IdleWatch()
        idle.keyPressed()
        assertEquals("found", idle.ifUntouched { "found" })
        assertEquals(null, idle.ifUntouched { "found".also { idle.keyPressed() } })
    }
}
