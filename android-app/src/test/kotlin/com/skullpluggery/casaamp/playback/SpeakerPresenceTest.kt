package com.skullpluggery.casaamp.playback

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private const val NEVER = Long.MAX_VALUE

class SpeakerPresenceTest {
    private fun presence(foreground: Boolean, playing: Boolean, sinceBackgrounded: Long = NEVER, sinceStopped: Long = NEVER) =
        presenceFor(PresenceInput(foreground, playing, sinceBackgrounded, sinceStopped))

    private val away = PresenceInput(foreground = false, playing = false, msSinceBackgrounded = 600_000, msSincePlaybackStopped = NEVER)
    private val playing = away.copy(playing = true)

    private fun service(signedIn: Boolean = true, useAsSpeaker: Boolean = true, own: PresenceInput = away, other: PresenceInput? = null) =
        isServiceWanted(signedIn, useAsSpeaker, own, other)

    @Test
    fun theServiceIsForThisDeviceOrForTheControlsOfAnother() {
        assertTrue(service(own = playing), "this device plays")
        assertTrue(service(other = playing), "another speaker plays")
        assertTrue(service(useAsSpeaker = false, other = playing), "and this device is no speaker")
        assertFalse(service(useAsSpeaker = false, own = playing))
        assertFalse(service(other = null), "switched off, or a television")
        assertFalse(service(other = away), "nothing plays")
        assertTrue(service(other = away.copy(msSincePlaybackStopped = STOPPED_GRACE_MS - 1)), "paused, or the connection lost, a moment ago")
        assertFalse(service(other = away.copy(msSincePlaybackStopped = STOPPED_GRACE_MS)))
        assertFalse(service(signedIn = false, own = playing, other = playing))
        assertTrue(service(own = away.copy(asked = true)), "a car is connected")
    }

    @Test
    fun foregroundIdle() {
        assertEquals(Presence(wanted = true, serviceRunning = true), presence(foreground = true, playing = false))
    }

    @Test
    fun foregroundPlaying() {
        assertEquals(Presence(wanted = true, serviceRunning = true), presence(foreground = true, playing = true))
    }

    @Test
    fun backgroundPlaying() {
        assertEquals(Presence(wanted = true, serviceRunning = true), presence(foreground = false, playing = true, sinceBackgrounded = 600_000))
    }

    @Test
    fun backgroundJustLeftPaused() {
        assertEquals(Presence(wanted = true, serviceRunning = true), presence(foreground = false, playing = false, sinceBackgrounded = 10_000))
    }

    @Test
    fun backgroundLongPaused() {
        assertEquals(
            Presence(wanted = false, serviceRunning = false),
            presence(foreground = false, playing = false, sinceBackgrounded = 31_000, sinceStopped = 61_000),
        )
        assertEquals(Presence(wanted = false, serviceRunning = false), presence(foreground = false, playing = false, sinceBackgrounded = 30_000))
    }

    @Test
    fun backgroundStoppedRecently() {
        assertEquals(
            Presence(wanted = true, serviceRunning = true),
            presence(foreground = false, playing = false, sinceBackgrounded = 300_000, sinceStopped = 20_000),
        )
    }
}
