package com.skullpluggery.casaamp.playback

private const val RETRY_WINDOW_MS = 30_000L

enum class DecoderRecovery { Restart, Pause, Leave }

/* One restart is cheap and fixes a decoder that a stall upset; a decoder that fails again soon after
   would fail on, so the TV pauses instead of looping. A pause the user made is theirs to end. */
fun decoderRecovery(nowMs: Long, lastRestartMs: Long?, userPaused: Boolean): DecoderRecovery = when {
    userPaused -> DecoderRecovery.Leave
    lastRestartMs != null && nowMs - lastRestartMs < RETRY_WINDOW_MS -> DecoderRecovery.Pause
    else -> DecoderRecovery.Restart
}

/** What the server last said about this TV's own player: the item it plays (any stable key), whether it plays, and
 *  whether it is still getting ready to, which it can be without playing yet. */
data class OwnPlayback(val itemKey: String?, val playing: Boolean, val starting: Boolean = false)

/* After the restart's own pause, the resume is skipped when someone else acted in between: another
   item means a track change, and playing again after the pause was seen means someone resumed. A
   pause the user adds in that moment looks the same as ours and cannot be told apart. */
fun shouldResume(before: OwnPlayback?, after: OwnPlayback?, pauseSeen: Boolean): Boolean =
    after == null || (after.itemKey == before?.itemKey && !(pauseSeen && after.playing))
