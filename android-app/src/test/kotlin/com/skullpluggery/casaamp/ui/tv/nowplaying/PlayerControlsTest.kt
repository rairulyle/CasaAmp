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
    private val controls = PlayerControls(rest, mutableStateOf(true)) { 0 }

    private val done = mutableListOf<PlayerAction>()

    private fun down(key: Key) = controls.takes(key, down = true, act = done::add)

    private fun up(key: Key) = controls.takes(key, down = false, act = done::add)

    private fun TestScope.rested() {
        backgroundScope.launch { rest.watch(flowOf(true)) }
        advanceTimeBy(3_001)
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
    fun anArrowOnlyBringsThemBackHoweverLongItIsHeld() = listOf(Key.DirectionUp, Key.DirectionDown, Key.DirectionLeft, Key.DirectionRight).forEach { key ->
        runTest {
            rested()
            assertTrue(down(key))
            assertTrue(rest.shown.value)
            assertTrue(down(key), "held")
            assertTrue(up(key))
            assertEquals(emptyList(), done)
            assertFalse(down(key), "the next one is for what has the focus")
        }
    }

    @Test
    fun aMediaKeyDoesWhatItSaysAndBringsThemBack() = runTest {
        rested()
        assertFalse(down(Key.MediaPlayPause))
        assertTrue(rest.shown.value)
    }

    @Test
    fun aFingerThatStaysDownKeepsThem() {
        controls.touched(down = true)
        controls.touched(down = true)
        assertTrue(controls.inUse)
        controls.touched(down = false)
        assertFalse(controls.inUse)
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

    @Test
    fun aFingerSeesThemComeOnceItLifts() = runTest {
        val gone = PlayerControls(rest, mutableStateOf(true)) { testScheduler.currentTime }
        rested()
        gone.touched(down = true)
        assertTrue(rest.shown.value)
        assertFalse(gone.shown, "nothing moves from under it")
        gone.touched(down = false)
        assertTrue(gone.shown)
    }

    @Test
    fun whatWouldMoveThemWaitsUntilTheFingerIsGoneForAWhile() = runTest {
        val controls = PlayerControls(rest, mutableStateOf(true)) { testScheduler.currentTime }
        controls.leftAlone()
        assertEquals(0, testScheduler.currentTime, "no finger was there")
        advanceTimeBy(100)
        controls.touched(down = true)
        controls.touched(down = false)
        controls.leftAlone()
        assertEquals(3_100, testScheduler.currentTime)
    }
}
