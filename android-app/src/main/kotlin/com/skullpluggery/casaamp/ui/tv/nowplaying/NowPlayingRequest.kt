package com.skullpluggery.casaamp.ui.tv.nowplaying

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

const val ACTION_OPEN_NOW_PLAYING = "com.skullpluggery.casaamp.OPEN_NOW_PLAYING"

/* Now playing asked for from outside the app. One that comes in while signed out waits for the sign-in. */
@Stable
class NowPlayingRequests {
    var pending by mutableStateOf(false)
}

/* The app opened again from the recent apps gets its old intent once more. */
fun asksForNowPlaying(action: String?, fromHistory: Boolean): Boolean = action == ACTION_OPEN_NOW_PLAYING && !fromHistory
