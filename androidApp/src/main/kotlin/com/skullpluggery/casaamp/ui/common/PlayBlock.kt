package com.skullpluggery.casaamp.ui.common

import android.os.SystemClock

private const val BLOCKED_MILLIS = 500L

/* An action that hands focus to a row, or opens a page on its Play button, can be followed by a second OK press, or the
   first one's key repeat, which lands there and would play it. */
class PlayBlock(private val now: () -> Long = SystemClock::uptimeMillis) {
    private var until = 0L

    fun start() {
        until = now() + BLOCKED_MILLIS
    }

    fun unlessBlocked(play: () -> Unit) {
        if (now() >= until) play()
    }
}
