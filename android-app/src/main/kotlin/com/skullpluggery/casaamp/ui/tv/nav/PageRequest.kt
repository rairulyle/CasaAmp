package com.skullpluggery.casaamp.ui.tv.nav

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

const val ACTION_OPEN_NOW_PLAYING = "com.skullpluggery.casaamp.OPEN_NOW_PLAYING"
const val ACTION_OPEN_LIBRARY = "com.skullpluggery.casaamp.OPEN_LIBRARY"

/* A page asked for from outside the app. One that comes in while signed out waits for the sign-in. */
@Stable
class PageRequests {
    var pending by mutableStateOf<Destination?>(null)
}

/* The app opened again from the recent apps gets its old intent once more. */
fun pageAskedFor(action: String?, fromHistory: Boolean): Destination? = when {
    fromHistory -> null
    action == ACTION_OPEN_NOW_PLAYING -> Destination.NowPlaying
    action == ACTION_OPEN_LIBRARY -> Destination.Library
    else -> null
}
