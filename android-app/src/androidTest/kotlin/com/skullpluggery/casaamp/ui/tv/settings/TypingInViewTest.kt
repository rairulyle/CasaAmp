package com.skullpluggery.casaamp.ui.tv.settings

import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.skullpluggery.casaamp.ui.common.ExpandableRowHeight
import com.skullpluggery.casaamp.ui.openKeyboard
import com.skullpluggery.casaamp.ui.screenRule
import com.skullpluggery.casaamp.ui.settle
import com.skullpluggery.casaamp.ui.window
import org.junit.Rule
import kotlin.test.Test
import kotlin.test.assertTrue

/* How much of a television its keyboard covers where it does not say so. */
private const val COVERED = 0.45f
private val sized = 250.dp

class TypingInViewTest {
    @get:Rule val rule = screenRule()

    private fun theFieldShowsWhole(setting: Setting, fontScale: Float, keyboard: Dp, motion: Boolean = true) {
        rule.openSetting(setting, fontScale, motion)
        rule.openKeyboard(keyboard)
        rule.settle()
        val field = rule.onNode(isFocused()).assert(hasSetTextAction()).fetchSemanticsNode()
        val at = field.boundsInRoot
        val pane = rule.settingsRows.fetchSemanticsNode().boundsInRoot
        val floor = with(rule.density) { minOf((window.height - maxOf(keyboard, window.height * COVERED)).toPx(), pane.bottom) - ExpandableRowHeight.toPx() }
        assertTrue(at.height >= field.size.height - 1 && at.bottom <= floor + 1, "$at of ${field.size} in $pane")
    }

    @Test fun theServersAddress() = theFieldShowsWhole(Setting.ServerAddress, fontScale = 1f, keyboard = 0.dp)

    @Test fun theServersAddressInLargeText() = theFieldShowsWhole(Setting.ServerAddress, fontScale = 1.5f, keyboard = 0.dp)

    @Test fun theSpeakersName() = theFieldShowsWhole(Setting.SpeakerName, fontScale = 1f, keyboard = 0.dp)

    @Test fun theSpeakersNameInLargeText() = theFieldShowsWhole(Setting.SpeakerName, fontScale = 1.5f, keyboard = 0.dp)

    @Test fun theServersAddressWithReducedEffects() = theFieldShowsWhole(Setting.ServerAddress, fontScale = 1f, keyboard = 0.dp, motion = false)

    @Test fun theSpeakersNameWithReducedEffects() = theFieldShowsWhole(Setting.SpeakerName, fontScale = 1f, keyboard = 0.dp, motion = false)

    @Test fun theServersAddressOverAKeyboardThatTellsItsSize() = theFieldShowsWhole(Setting.ServerAddress, fontScale = 1.5f, keyboard = sized)

    @Test fun theSpeakersNameOverAKeyboardThatTellsItsSize() = theFieldShowsWhole(Setting.SpeakerName, fontScale = 1.5f, keyboard = sized)
}
