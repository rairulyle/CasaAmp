package com.skullpluggery.casaamp.playback

import com.skullpluggery.casaamp.core.playback.NowPlaying
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

const val BACKGROUND_GRACE_MS = 30_000L
const val STOPPED_GRACE_MS = 60_000L

/* `asked` is while a car is connected, or something was asked for from outside the app that this device is to play. */
data class PresenceInput(val foreground: Boolean, val playing: Boolean, val msSinceBackgrounded: Long, val msSincePlaybackStopped: Long, val asked: Boolean = false)

data class Presence(val wanted: Boolean, val serviceRunning: Boolean)

fun presenceFor(input: PresenceInput): Presence {
    val wanted = input.foreground || input.playing || input.asked || msUntilPresenceChanges(input) != null
    return Presence(wanted = wanted, serviceRunning = wanted)
}

/* `other` is for the speaker elsewhere that the media controls are for, null without one. It needs the service whether or not
   this device is a speaker, and never this device's own connection as one. */
fun isServiceWanted(signedIn: Boolean, useAsSpeaker: Boolean, own: PresenceInput, other: PresenceInput?): Boolean =
    signedIn && ((useAsSpeaker && presenceFor(own).serviceRunning) || (other != null && presenceFor(other).serviceRunning))

/* Android refuses to promote a service to the foreground for playback that begins while the app is
   in the background, so such playback is paused rather than left to be killed. */
fun isUnprotectedStart(foreground: Boolean, serviceInForeground: Boolean): Boolean = !foreground && !serviceInForeground

fun msUntilPresenceChanges(input: PresenceInput): Long? {
    if (input.foreground || input.playing || input.asked) return null
    val remaining = maxOf(BACKGROUND_GRACE_MS - input.msSinceBackgrounded, STOPPED_GRACE_MS - input.msSincePlaybackStopped)
    return remaining.takeIf { it > 0 }
}

/* The server and this device's own audio each know first, one at the start and one at the end. */
internal fun playsHere(own: Flow<NowPlaying?>, heard: Flow<Boolean>): Flow<Boolean> = combine(own, heard) { now, isHeard -> isHeard || now?.isPlaying == true }
