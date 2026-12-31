package com.skullpluggery.casaamp.ui.tv.settings

import android.content.Context
import android.view.KeyEvent.KEYCODE_DPAD_DOWN
import android.view.KeyEvent.KEYCODE_DPAD_UP
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.test.core.app.ApplicationProvider
import com.skullpluggery.casaamp.core.audio.StreamFormat
import com.skullpluggery.casaamp.core.playback.ControlsStay
import com.skullpluggery.casaamp.core.theme.LyricsLook
import com.skullpluggery.casaamp.core.theme.NowPlayingLook
import com.skullpluggery.casaamp.ui.common.ExpandableRowHeight
import com.skullpluggery.casaamp.ui.press
import com.skullpluggery.casaamp.ui.screenRule
import com.skullpluggery.casaamp.ui.settle
import org.junit.Rule
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class OpenChoicesInViewTest {
    @get:Rule val rule = screenRule()

    private val context = ApplicationProvider.getApplicationContext<Context>()

    private val fade get() = with(rule.density) { ExpandableRowHeight.toPx() }

    private val list get() = rule.settingsRows

    private fun open(setting: Setting, fontScale: Float) = rule.openSetting(setting, fontScale)

    private fun assertFocusClear(name: String) {
        val node = rule.onNode(isFocused()).fetchSemanticsNode()
        assertTrue(name in node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }, "focus is not on $name")
        val pane = list.fetchSemanticsNode().boundsInRoot
        val at = node.boundsInRoot
        assertTrue(at.height >= node.size.height - 1, "$name is cut: $at in $pane")
        assertTrue(at.bottom + fade <= pane.bottom + 1, "$name is in the fade: $at in $pane")
    }

    private fun everyChoiceIsClear(setting: Setting, choices: List<LookWords>, fontScale: Float = 1f) {
        open(setting, fontScale)
        val names = choices.map { context.getString(it.name) }
        assertFocusClear(names.last())
        listOf(KEYCODE_DPAD_UP to names.reversed(), KEYCODE_DPAD_DOWN to names).forEach { (key, way) ->
            way.drop(1).forEach { name ->
                rule.press(key)
                rule.settle()
                assertFocusClear(name)
            }
        }
    }

    @Test fun everyStreamFormat() = everyChoiceIsClear(Setting.StreamFormat, StreamFormat.entries.map { it.words })

    @Test fun everyStreamFormatInLargeText() = everyChoiceIsClear(Setting.StreamFormat, StreamFormat.entries.map { it.words }, fontScale = 1.5f)

    @Test fun everyLyricsStyle() = everyChoiceIsClear(Setting.LyricsLook, LyricsLook.entries.map { it.words })

    @Test fun everyLyricsStyleInLargeText() = everyChoiceIsClear(Setting.LyricsLook, LyricsLook.entries.map { it.words }, fontScale = 1.5f)

    @Test fun everyTimeTheButtonsHideAfter() = everyChoiceIsClear(Setting.HideButtons, ControlsStay.entries.map { it.words })

    @Test fun everyTimeTheButtonsHideAfterInLargeText() = everyChoiceIsClear(Setting.HideButtons, ControlsStay.entries.map { it.words }, fontScale = 1.5f)

    @Test fun everyLookOfNowPlaying() = everyChoiceIsClear(Setting.NowPlayingLook, NowPlayingLook.entries.map { it.words })

    @Test fun aListThatFitsShowsAllItsChoicesAtOnce() {
        open(Setting.HideButtons, fontScale = 1f)
        val pane = list.fetchSemanticsNode().boundsInRoot
        val seen = ControlsStay.entries.map { rule.onAllNodes(hasText(context.getString(it.words.name)) and hasClickAction()).fetchSemanticsNodes().last().boundsInRoot }
        assertEquals(seen, seen.filter { it.height > 0 && it.top >= pane.top && it.bottom <= pane.bottom - fade })
    }

    private fun theRowAboveIsNotCut(setting: Setting, lastAbove: Setting) {
        open(setting, fontScale = 1f)
        val pane = list.fetchSemanticsNode().boundsInRoot
        val above = rule.onAllNodes(hasText(context.getString(lastAbove.label))).fetchSemanticsNodes().filter { it.positionInRoot.x >= pane.left }
        assertEquals(emptyList(), above.filter { it.boundsInRoot.height > 0 && it.boundsInRoot.height < it.size.height - 1 }.map { it.boundsInRoot })
    }

    @Test fun noCutRowShowsOverTheLyrics() = theRowAboveIsNotCut(Setting.ShowLyrics, lastAbove = Setting.VolumeInPlayer)

    @Test fun noCutRowShowsOverTheServer() = theRowAboveIsNotCut(Setting.Server, lastAbove = Setting.AutoSignIn)
}
