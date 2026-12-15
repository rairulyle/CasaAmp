package com.skullpluggery.casaamp.playback

const val BACKGROUND_GRACE_MS = 30_000L
const val STOPPED_GRACE_MS = 60_000L

data class PresenceInput(val foreground: Boolean, val playing: Boolean, val msSinceBackgrounded: Long, val msSincePlaybackStopped: Long)

data class Presence(val wanted: Boolean, val serviceRunning: Boolean)

fun presenceFor(input: PresenceInput): Presence = when {
    input.playing -> Presence(wanted = true, serviceRunning = true)
    input.foreground -> Presence(wanted = true, serviceRunning = false)
    else -> Presence(wanted = msUntilPresenceChanges(input) != null, serviceRunning = false)
}

fun msUntilPresenceChanges(input: PresenceInput): Long? {
    if (input.foreground || input.playing) return null
    val remaining = maxOf(BACKGROUND_GRACE_MS - input.msSinceBackgrounded, STOPPED_GRACE_MS - input.msSincePlaybackStopped)
    return remaining.takeIf { it > 0 }
}
