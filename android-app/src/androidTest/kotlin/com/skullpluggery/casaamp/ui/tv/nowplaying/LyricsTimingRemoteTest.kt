package com.skullpluggery.casaamp.ui.tv.nowplaying

import android.view.KeyEvent
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.requestFocus
import com.skullpluggery.casaamp.core.lyrics.steppedShift
import com.skullpluggery.casaamp.ui.press
import com.skullpluggery.casaamp.ui.screenRule
import com.skullpluggery.casaamp.ui.settle
import com.skullpluggery.casaamp.ui.show
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.Test

class LyricsTimingRemoteTest {
    @get:Rule
    val rule = screenRule()

    private val timing = TimingState()
    private var shiftMs by mutableIntStateOf(0)
    private val control = hasContentDescription("Lyrics timing")

    private fun shows(motion: Boolean = true) {
        rule.show(motion = motion) {
            Column {
                LyricsTiming(shiftMs, timing, onStep = { shiftMs = steppedShift(shiftMs, it) }, onReset = { shiftMs = 0 })
                SpeakerLine("Under it", available = true, onClick = {})
            }
        }
        rule.onNode(control).requestFocus()
    }

    private fun presses(vararg keys: Int) = keys.forEach {
        rule.press(it)
        rule.settle()
    }

    @Test
    fun okOpensItLeftAndRightMoveTheLyricsAndOkClosesItWithTheFocusStillThere() {
        shows()
        presses(KeyEvent.KEYCODE_DPAD_CENTER)
        assertTrue(timing.open)
        rule.onNode(control).assertIsFocused()
        rule.onNode(hasText("0 s"), useUnmergedTree = true).assertExists()
        presses(KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_RIGHT)
        assertEquals(1_000, shiftMs)
        rule.onNode(hasText("+1.0 s"), useUnmergedTree = true).assertExists()
        presses(KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_LEFT)
        assertEquals(-500, shiftMs)
        presses(KeyEvent.KEYCODE_DPAD_CENTER)
        assertFalse(timing.open)
        rule.onNode(control and hasStateDescription("0.5 s earlier")).assertIsFocused()
    }

    @Test
    fun goingOnWithTheRemoteClosesIt() {
        shows(motion = false)
        presses(KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_DPAD_DOWN)
        rule.onNode(hasText("Under it")).assertIsFocused()
        assertFalse(timing.open)
    }

    @Test
    fun closedItLeavesLeftAndRightToTheFocus() {
        shows()
        presses(KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_LEFT)
        assertEquals(0, shiftMs)
    }
}
