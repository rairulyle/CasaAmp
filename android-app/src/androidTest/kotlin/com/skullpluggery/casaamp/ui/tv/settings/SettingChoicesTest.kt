package com.skullpluggery.casaamp.ui.tv.settings

import android.view.KeyEvent
import android.view.KeyEvent.KEYCODE_DPAD_CENTER
import android.view.KeyEvent.KEYCODE_DPAD_DOWN
import android.view.KeyEvent.KEYCODE_DPAD_UP
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.onNodeWithText
import com.skullpluggery.casaamp.core.audio.StreamFormat
import com.skullpluggery.casaamp.theme.AppIcons
import com.skullpluggery.casaamp.ui.frames
import com.skullpluggery.casaamp.ui.press
import com.skullpluggery.casaamp.ui.screenRule
import com.skullpluggery.casaamp.ui.settle
import com.skullpluggery.casaamp.ui.show
import org.junit.Rule
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private const val FIRST = "FLAC or PCM, to suit the audio output"
private const val SECOND = "Lossless, or Opus where data is metered"
private const val LAST = "Lossy, always 16-bit, least data"

private val formats = listOf(StreamFormat.LOSSLESS, StreamFormat.AUTOMATIC, StreamFormat.OPUS)

class SettingChoicesTest {
    @get:Rule val rule = screenRule()

    private var chosen by mutableStateOf(formats.first())

    private val row = FocusRequester()
    private val rowAbove = FocusRequester()

    /* By way of the row above, so that the list is closed. */
    private fun focusRow() {
        listOf(rowAbove, row).forEach {
            rule.runOnUiThread { it.requestFocus() }
            rule.settle()
        }
        rule.onNodeWithText("Format").assertIsFocused()
    }

    private fun showList(motion: Boolean = true) {
        rule.show(motion = motion) {
            SettingRowGroup {
                SettingRow(AppIcons.Sound, "Above", onClick = {}, modifier = Modifier.focusRequester(rowAbove))
                LookSetting(AppIcons.Sound, "Format", formats, chosen, { it.words }, { chosen = it }, Modifier.focusRequester(row))
                SettingRow(AppIcons.Sound, "Below", onClick = {})
                SettingRow(AppIcons.Sound, "Further below", onClick = {})
            }
        }
        focusRow()
    }

    private val focused get() = rule.onAllNodes(isFocused()).fetchSemanticsNodes().flatMap { node -> node.config.getOrNull(SemanticsProperties.Text).orEmpty() }.map { it.text }

    private fun assertFocusOn(text: String, asIt: String) = assertTrue(text in focused, "$asIt: focus is on $focused and not on $text")

    /* Where Down, pressed in each frame of the opening, goes instead of to `wanted`. */
    private fun missedByDown(wanted: String) = (0..40).associateWith { frame ->
        focusRow()
        rule.press(KEYCODE_DPAD_CENTER)
        rule.frames(frame)
        rule.press(KEYCODE_DPAD_DOWN)
        rule.settle()
        focused
    }.filterValues { wanted !in it }

    @Test fun downInAnyFrameOfTheOpeningGoesToTheNextChoice() {
        showList()
        assertEquals(emptyMap(), missedByDown(SECOND))
    }

    @Test fun downInAnyFrameOfTheOpeningGoesFromTheLastChoiceToTheRowBelow() {
        chosen = formats.last()
        showList()
        assertEquals(emptyMap(), missedByDown("Below"))
        rule.onNodeWithText(SECOND).assertDoesNotExist()
    }

    @Test fun severalQuickKeysAllCount() {
        showList()
        rule.press(KEYCODE_DPAD_CENTER, KEYCODE_DPAD_DOWN, KEYCODE_DPAD_DOWN)
        rule.settle()
        assertFocusOn(LAST, "OK, Down, Down")
        rule.press(KEYCODE_DPAD_UP)
        rule.settle()
        assertFocusOn(SECOND, "then Up")
    }

    @Test fun aQuickUpGoesToTheChoiceAbove() {
        chosen = formats.last()
        showList()
        rule.press(KEYCODE_DPAD_CENTER, KEYCODE_DPAD_UP)
        rule.settle()
        assertFocusOn(SECOND, "OK, Up")
    }

    @Test fun aQuickSecondOkLeavesTheListOpen() {
        showList()
        rule.press(KEYCODE_DPAD_CENTER, KEYCODE_DPAD_CENTER)
        rule.settle()
        assertFocusOn(FIRST, "OK, OK")
    }

    @Test fun aSecondOkLetGoOnceTheListIsThereChoosesNothing() {
        showList()
        rule.press(KEYCODE_DPAD_CENTER)
        rule.runOnUiThread { rule.activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KEYCODE_DPAD_CENTER)) }
        rule.press(KEYCODE_DPAD_DOWN)
        rule.settle()
        rule.runOnUiThread { rule.activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KEYCODE_DPAD_CENTER)) }
        rule.settle()
        assertFocusOn(SECOND, "OK, a held OK, Down")
        assertEquals(formats.first(), chosen)
    }

    @Test fun aQuickDownCountsWithoutMotionToo() {
        showList(motion = false)
        rule.press(KEYCODE_DPAD_CENTER, KEYCODE_DPAD_DOWN)
        rule.settle()
        assertFocusOn(SECOND, "OK, Down")
    }
}
