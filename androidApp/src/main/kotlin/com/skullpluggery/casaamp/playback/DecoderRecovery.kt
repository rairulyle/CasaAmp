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
