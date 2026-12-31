package com.skullpluggery.casaamp.ui.tv.nowplaying

import android.content.Context
import android.view.KeyEvent
import android.view.KeyEvent.KEYCODE_DPAD_CENTER
import android.view.View
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.requestFocus
import androidx.core.view.allViews
import androidx.test.core.app.ApplicationProvider
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.lyrics.LyricLine
import com.skullpluggery.casaamp.core.lyrics.Lyrics
import com.skullpluggery.casaamp.core.playback.SleepTimer
import com.skullpluggery.casaamp.core.theme.NowPlayingLook
import com.skullpluggery.casaamp.ui.common.WindowLayout
import com.skullpluggery.casaamp.ui.common.previewPlaylists
import com.skullpluggery.casaamp.ui.phone
import com.skullpluggery.casaamp.ui.screenRule
import com.skullpluggery.casaamp.ui.settle
import com.skullpluggery.casaamp.ui.show
import com.skullpluggery.casaamp.ui.tv.frame.PlayerGrows
import com.skullpluggery.casaamp.ui.tv.frame.PlayerSheet
import com.skullpluggery.casaamp.ui.tv.frame.PlayerSheetHost
import com.skullpluggery.casaamp.ui.tv.frame.previewNowPlaying
import com.skullpluggery.casaamp.ui.window
import org.junit.Rule
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private val actions = NowPlayingActions({}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, previewPlaylists, {}, { _, _ -> }, {}, {})
private val words = Lyrics.Synced(listOf(LyricLine(0, "Under the northern lights")))
private val lyrics = LyricsShown(words, present = true, on = true, toggle = {}, shiftMs = 0, stepShift = {})

class ScreenStaysOnTest {
    @get:Rule val rule = screenRule()

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private var track by mutableStateOf(previewNowPlaying)
    private var open by mutableStateOf(true)
    private var picking = false
    private var lyricsOpen = false
    private var stage: LyricsStage? = null

    private val staysOn get() = rule.runOnUiThread { rule.activity.window.decorView.allViews.any(View::getKeepScreenOn) }

    private fun shows(layout: WindowLayout = window) {
        rule.show(layout) {
            val scope = rememberCoroutineScope()
            val sheet = remember { PlayerSheet(open, scope) }
            LaunchedEffect(open) { sheet.settle(open, motion = true) }
            PlayerGrows(sheet, track) {
                PlayerSheetHost(sheet, panelOpen = { false }) {
                    LookPicker(NowPlayingLook.COVER, hasTrack = true, panelOpen = false, onChoose = {}, onLeave = {}) { shown ->
                        if (!shown.still) picking = shown.picking
                        WithLyrics(shown.look, track, lyrics, position = { 55.0 }, actions, panelOpen = false) { covered ->
                            if (!shown.still) {
                                lyricsOpen = covered
                                stage = LocalLyricsStage.current
                            }
                            NowPlayingScreen(
                                look = shown.look,
                                state = track,
                                quality = null,
                                noSpeaker = null,
                                position = { 55.0 },
                                lyrics = lyrics,
                                sleepTimer = SleepTimer.Off,
                                canStopAtEnd = false,
                                like = null,
                                volume = null,
                                actions = actions,
                                covered = shown.picking || covered,
                                onOpenQueue = {},
                                onOpenSpeakers = {},
                                onOpenAudioPath = {},
                                partyOffered = false,
                                onOpenParty = {},
                                onHold = shown.onHold,
                            )
                        }
                    }
                }
            }
        }
        rule.settle()
    }

    private fun changes(change: () -> Unit) {
        rule.runOnUiThread(change)
        rule.settle()
    }

    private fun holdNext() {
        rule.onNode(hasContentDescription(context.getString(R.string.action_next)) and hasClickAction()).requestFocus()
        changes {
            listOf(0, 1).forEach { rule.activity.dispatchKeyEvent(KeyEvent(0, 0, KeyEvent.ACTION_DOWN, KEYCODE_DPAD_CENTER, it)) }
            rule.activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KEYCODE_DPAD_CENTER))
        }
    }

    @Test fun onATelevisionItStaysOnOnlyWhileMusicPlays() {
        shows()
        assertEquals(true, staysOn, "playing")
        changes { track = previewNowPlaying.copy(isPlaying = false) }
        assertEquals(false, staysOn, "paused")
        changes { track = previewNowPlaying }
        assertEquals(true, staysOn, "playing again")
        changes { track = previewNowPlaying.copy(isStarting = true, showsStarting = true) }
        assertEquals(false, staysOn, "nothing is heard yet")
    }

    @Test fun onlyWhileNowPlayingIsInFront() {
        shows()
        assertEquals(true, staysOn, "in front")
        changes { open = false }
        assertEquals(false, staysOn, "left")
        changes { open = true }
        assertEquals(true, staysOn, "opened again")
    }

    @Test fun theOpenLyricsAndTheLooksKeepItOnToo() {
        shows()
        changes { stage!!.show() }
        assertTrue(lyricsOpen, "the lyrics are not open")
        assertEquals(true, staysOn, "lyrics")
        changes { stage!!.hide() }
        holdNext()
        assertTrue(picking, "the looks are not offered")
        assertEquals(true, staysOn, "looks")
    }

    @Test fun onATouchDeviceItDoesNot() {
        shows(phone)
        assertEquals(false, staysOn)
    }
}
