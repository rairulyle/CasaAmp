package com.skullpluggery.casaamp.ui.tv.nowplaying

import android.content.Context
import android.view.KeyEvent
import android.view.KeyEvent.KEYCODE_DPAD_CENTER
import android.view.KeyEvent.KEYCODE_DPAD_RIGHT
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.requestFocus
import androidx.test.core.app.ApplicationProvider
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.lyrics.Lyrics
import com.skullpluggery.casaamp.core.playback.SleepTimer
import com.skullpluggery.casaamp.core.theme.NowPlayingLook
import com.skullpluggery.casaamp.ui.common.previewPlaylists
import com.skullpluggery.casaamp.ui.press
import com.skullpluggery.casaamp.ui.screenRule
import com.skullpluggery.casaamp.ui.settle
import com.skullpluggery.casaamp.ui.show
import com.skullpluggery.casaamp.ui.tv.frame.previewNowPlaying
import com.skullpluggery.casaamp.ui.window
import org.junit.Rule
import kotlin.test.Test
import kotlin.test.assertEquals

private val actions = NowPlayingActions({}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, previewPlaylists, {}, { _, _ -> }, {}, {})
private val noLyrics = LyricsShown(Lyrics.None, present = false, on = true, toggle = {}, shiftMs = 0, stepShift = {})

class LookPickerFocusTest {
    @get:Rule val rule = screenRule()

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private var look by mutableStateOf(NowPlayingLook.COVER)
    private var picking = false

    private fun shows(motion: Boolean = true) {
        rule.show(window, motion) {
            LookPicker(look, hasTrack = true, panelOpen = false, onChoose = { look = it }, onLeave = {}) { shown ->
                if (!shown.still) picking = shown.picking
                NowPlayingScreen(
                    look = shown.look,
                    state = previewNowPlaying,
                    quality = null,
                    noSpeaker = null,
                    position = { 55.0 },
                    lyrics = noLyrics,
                    sleepTimer = SleepTimer.Off,
                    canStopAtEnd = false,
                    like = null,
                    volume = null,
                    actions = actions,
                    covered = shown.picking,
                    onOpenQueue = {},
                    onOpenSpeakers = {},
                    onOpenAudioPath = {},
                    partyOffered = false,
                    onOpenParty = {},
                    onHold = shown.onHold,
                )
            }
        }
        rule.settle()
    }

    private val focused get() = rule.onAllNodes(isFocused()).fetchSemanticsNodes().map { node ->
        node.config.getOrNull(SemanticsProperties.Text)?.joinToString() ?: node.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString()
    }

    private fun hold() {
        rule.runOnUiThread {
            listOf(0, 1).forEach { rule.activity.dispatchKeyEvent(KeyEvent(0, 0, KeyEvent.ACTION_DOWN, KEYCODE_DPAD_CENTER, it)) }
            rule.activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KEYCODE_DPAD_CENTER))
        }
        rule.settle()
        assertEquals(true, picking, "the looks are not offered")
    }

    private fun openFromTheList() {
        rule.onNode(hasContentDescription(context.getString(R.string.action_more)) and hasClickAction()).requestFocus()
        rule.press(KEYCODE_DPAD_CENTER)
        rule.settle()
        rule.onNode(hasText(context.getString(R.string.action_change_look)) and hasClickAction()).requestFocus()
        rule.press(KEYCODE_DPAD_CENTER)
        rule.settle()
        assertEquals(true, picking, "the looks are not offered")
    }

    private fun back() {
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.settle()
        assertEquals(false, picking, "the looks are still offered")
    }

    private val more get() = listOf(context.getString(R.string.action_more))
    private val next get() = listOf(context.getString(R.string.action_next))

    private fun focusNext() {
        rule.onNode(hasContentDescription(next.single()) and hasClickAction()).requestFocus()
        rule.settle()
        assertEquals(next, focused)
    }

    @Test fun backGoesToWhatOpenedTheListThatOfferedTheLooks() {
        shows()
        openFromTheList()
        back()
        assertEquals(more, focused)
    }

    @Test fun backGoesToTheControlThatWasHeld() {
        shows()
        focusNext()
        hold()
        back()
        assertEquals(next, focused)
    }

    @Test fun soItIsWithReducedEffects() {
        shows(motion = false)
        focusNext()
        hold()
        back()
        assertEquals(next, focused)
        openFromTheList()
        back()
        assertEquals(more, focused)
    }

    @Test fun anotherLookGoesThereToo() {
        shows()
        openFromTheList()
        rule.press(KEYCODE_DPAD_RIGHT)
        rule.settle()
        rule.press(KEYCODE_DPAD_CENTER)
        rule.settle()
        assertEquals(NowPlayingLook.VINYL, look)
        assertEquals(more, focused)
    }
}
