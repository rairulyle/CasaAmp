package com.skullpluggery.casaamp.ui.tv.nowplaying

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.input.key.Key
import com.skullpluggery.casaamp.core.playback.ControlsRest
import com.skullpluggery.casaamp.core.playback.PlayerAction
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
class PlayerControlsTest {
    private val rest = ControlsRest()
    private val controls = PlayerControls(rest, mutableStateOf(true))

    private val done = mutableListOf<PlayerAction>()

    private fun down(key: Key, again: Boolean = true) = controls.takes(key, down = true, again, canSeek = true, act = done::add)

    private fun up(key: Key) = controls.takes(key, down = false, again = false, canSeek = true, act = done::add)

    private fun TestScope.rested() {
        backgroundScope.launch { rest.watch(flowOf(true)) }
        advanceTimeBy(30_001)
        assertFalse(rest.shown.value)
    }

    @Test
    fun whileTheyRestOkPausesOnceAndBringsThemBack() = runTest {
        rested()
        assertTrue(down(Key.DirectionCenter))
        assertTrue(rest.shown.value)
        assertTrue(down(Key.DirectionCenter), "held")
        assertTrue(up(Key.DirectionCenter))
        assertEquals(listOf(PlayerAction.PLAY_PAUSE), done)
        assertFalse(down(Key.DirectionCenter), "the next one is for what has the focus")
        assertFalse(up(Key.DirectionCenter))
        assertEquals(1, done.size)
    }

    @Test
    fun whileTheyRestAHeldArrowGoesOnSeeking() = runTest {
        rested()
        assertTrue(down(Key.DirectionRight))
        assertTrue(down(Key.DirectionRight, again = false))
        assertTrue(down(Key.DirectionRight))
        assertTrue(up(Key.DirectionRight))
        assertEquals(listOf(PlayerAction.SKIP_FORWARD, PlayerAction.SKIP_FORWARD), done)
        assertFalse(down(Key.DirectionRight))
    }

    @Test
    fun upAndDownOnlyBringThemBack() = listOf(Key.DirectionUp, Key.DirectionDown).forEach { key ->
        runTest {
            rested()
            assertTrue(down(key))
            assertTrue(rest.shown.value)
            assertTrue(up(key))
            assertEquals(emptyList(), done)
        }
    }

    @Test
    fun backDoesWhatItSaysAndBringsThemBack() = runTest {
        rested()
        assertFalse(down(Key.Back))
        assertTrue(rest.shown.value)
    }

    @Test
    fun aKeyBeforeTheyGoIsForWhatHasTheFocus() {
        assertFalse(down(Key.DirectionLeft))
        assertFalse(up(Key.DirectionLeft))
        assertEquals(emptyList(), done)
    }

    @Test
    fun theFingerThatBringsThemBackIsNoPressUntilItIsLifted() = runTest {
        rested()
        controls.touched(down = true)
        assertTrue(controls.bringsBack)
        controls.touched(down = true)
        assertTrue(controls.bringsBack)
        controls.touched(down = false)
        assertFalse(controls.bringsBack)
        controls.touched(down = true)
        assertFalse(controls.bringsBack)
    }

    @Test
    fun whatIsInUseKeepsThemUntilAllOfItIsOver() {
        val done = listOf(controls.keep(), controls.keep())
        assertTrue(controls.inUse)
        done.first()()
        assertTrue(controls.inUse)
        done.last()()
        assertFalse(controls.inUse)
    }
}
