package com.skullpluggery.casaamp.ui.tv.nowplaying

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.input.key.Key
import com.skullpluggery.casaamp.core.playback.ControlsRest
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class PlayerControlsTest {
    private val rest = ControlsRest()
    private val controls = PlayerControls(rest, mutableStateOf(true))

    private fun TestScope.rested() {
        backgroundScope.launch { rest.watch(flowOf(true)) }
        advanceTimeBy(30_001)
        assertFalse(rest.shown.value)
    }

    @Test
    fun theFirstKeyOnlyBringsTheControlsBackUntilItIsLetGo() = runTest {
        rested()
        assertTrue(controls.takes(Key.DirectionCenter, down = true))
        assertTrue(rest.shown.value)
        assertTrue(controls.takes(Key.DirectionCenter, down = true), "held")
        assertTrue(controls.takes(Key.DirectionCenter, down = false))
        assertFalse(controls.takes(Key.DirectionCenter, down = true))
        assertFalse(controls.takes(Key.DirectionCenter, down = false))
    }

    @Test
    fun backAndThePlayKeyDoWhatTheySayAndBringTheControlsBack() = listOf(Key.Back, Key.MediaPlayPause).forEach { key ->
        runTest {
            rested()
            assertFalse(controls.takes(key, down = true))
            assertTrue(rest.shown.value)
        }
    }

    @Test
    fun aKeyBeforeTheyGoIsForWhatHasTheFocus() = assertFalse(controls.takes(Key.DirectionUp, down = true))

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
