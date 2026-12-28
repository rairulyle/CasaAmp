package com.skullpluggery.casaamp.ui.common

import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.api.MaException
import com.skullpluggery.casaamp.core.api.NoReplyException
import com.skullpluggery.casaamp.core.api.NotConnectedException
import com.skullpluggery.casaamp.core.model.Player
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PlaybackMessageTest {
    @Test
    fun aStartedCommandConfirmsInTheInfoTone() {
        assertEquals(
            PlaybackMessage(R.string.playback_added_to_queue, MessageTone.Info),
            playMediaMessage(started = true, connecting = false, done = R.string.playback_added_to_queue),
        )
    }

    @Test
    fun aStartedCommandWithoutAConfirmationShowsNothing() {
        assertNull(playMediaMessage(started = true, connecting = true, done = null))
    }

    @Test
    fun noSpeakerIsAnErrorEvenWhenAConfirmationWasAsked() {
        assertEquals(
            PlaybackMessage(R.string.playback_pick_speaker, MessageTone.Error),
            playMediaMessage(started = false, connecting = false, done = R.string.playback_playing_next),
        )
    }

    @Test
    fun aPlayWhileTheSpeakerIsStillConnectingSaysSo() {
        assertEquals(
            PlaybackMessage(R.string.playback_still_connecting, MessageTone.Error),
            playMediaMessage(started = false, connecting = true, done = null),
        )
    }

    @Test
    fun failuresAreErrors() {
        assertEquals(PlaybackMessage(R.string.playback_failed, MessageTone.Error), failureMessage(MaException(1, "boom")))
        assertEquals(PlaybackMessage(R.string.playback_not_connected, MessageTone.Error), failureMessage(NotConnectedException()))
        assertEquals(PlaybackMessage(R.string.playback_not_allowed, MessageTone.Error), failureMessage(MaException(22, "scope")))
        assertEquals(PlaybackMessage(R.string.audio_fix_not_allowed, MessageTone.Error), fixFailureMessage(MaException(22, "scope")))
        assertEquals(PlaybackMessage(R.string.playback_failed, MessageTone.Error), fixFailureMessage(MaException(1, "boom")))
    }

    @Test
    fun aCommandWithoutAReplyIsNotCalledDisconnected() {
        assertEquals(PlaybackMessage(R.string.playback_no_reply, MessageTone.Error), failureMessage(NoReplyException()))
        assertEquals(PlaybackMessage(R.string.playback_not_connected, MessageTone.Error), failureMessage(NotConnectedException()))
    }

    @Test
    fun waitingForThisTvShowsConnecting() {
        val room = Player(playerId = "kitchen", name = "Kitchen")
        assertEquals(R.string.speakers_connecting, noSpeakerMessage(loaded = true, listOf(room), waitingForOwn = true))
        assertEquals(R.string.speakers_connecting, noSpeakerMessage(loaded = false, emptyList(), waitingForOwn = false))
        assertEquals(R.string.mini_no_speakers, noSpeakerMessage(loaded = true, emptyList(), waitingForOwn = false))
        assertEquals(R.string.mini_no_speaker_available, noSpeakerMessage(loaded = true, listOf(room.copy(available = false)), waitingForOwn = false))
        assertEquals(R.string.mini_speaker_not_here, noSpeakerMessage(loaded = true, listOf(room), waitingForOwn = false))
    }

    @Test
    fun theReconnectBannerReplacesTheNotConnectedMessage() {
        val notConnected = PlaybackMessage(R.string.playback_not_connected, MessageTone.Error)
        assertNull(shownMessage(notConnected, reconnecting = true, panelOpen = false))
        assertEquals(notConnected, shownMessage(notConnected, reconnecting = false, panelOpen = false))
        val failed = PlaybackMessage(R.string.playback_failed, MessageTone.Error)
        assertEquals(failed, shownMessage(failed, reconnecting = true, panelOpen = false))
        assertNull(shownMessage(null, reconnecting = true, panelOpen = false))
    }

    @Test
    fun anOpenPanelTakesTheMessageFromTheScreenUnderIt() {
        val failed = PlaybackMessage(R.string.playback_failed, MessageTone.Error)
        assertNull(shownMessage(failed, reconnecting = false, panelOpen = true))
    }
}
