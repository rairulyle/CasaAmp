package com.skullpluggery.casaamp.playback

import kotlin.test.Test
import kotlin.test.assertEquals

private const val NEVER = Long.MAX_VALUE

class SpeakerPresenceTest {
    private fun presence(foreground: Boolean, playing: Boolean, sinceBackgrounded: Long = NEVER, sinceStopped: Long = NEVER) =
        presenceFor(PresenceInput(foreground, playing, sinceBackgrounded, sinceStopped))

    @Test
    fun foregroundIdle() {
        assertEquals(Presence(wanted = true, serviceRunning = false), presence(foreground = true, playing = false))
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
        assertEquals(Presence(wanted = true, serviceRunning = false), presence(foreground = false, playing = false, sinceBackgrounded = 10_000))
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
            Presence(wanted = true, serviceRunning = false),
            presence(foreground = false, playing = false, sinceBackgrounded = 300_000, sinceStopped = 20_000),
        )
    }
}
