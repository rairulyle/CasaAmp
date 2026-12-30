package com.skullpluggery.casaamp.ui.tv.nav

import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner

const val ACTION_OPEN_NOW_PLAYING = "com.skullpluggery.casaamp.OPEN_NOW_PLAYING"
const val ACTION_OPEN_LIBRARY = "com.skullpluggery.casaamp.OPEN_LIBRARY"

/* A page asked for from outside the app. One that comes in while signed out waits for the sign-in. */
@Stable
class PageRequests {
    var pending by mutableStateOf<Destination?>(null)

    fun take(resumed: Boolean): Destination? = pending.askedOf(resumed).also { if (it != null) pending = null }
}

/* A launcher shortcut clears the task: the closing activity still runs when the new one, which the request is for, has
   brought it. Only the new one gets to resume. */
fun <T> T?.askedOf(resumed: Boolean): T? = takeIf { resumed }

@Composable
internal fun activityResumed(): Boolean {
    val activity = LocalActivity.current as? LifecycleOwner ?: return true
    val state by activity.lifecycle.currentStateFlow.collectAsState()
    return state.isAtLeast(Lifecycle.State.RESUMED)
}

/* The app opened again from the recent apps gets its old intent once more. */
fun pageAskedFor(action: String?, fromHistory: Boolean): Destination? = when {
    fromHistory -> null
    action == ACTION_OPEN_NOW_PLAYING -> Destination.NowPlaying
    action == ACTION_OPEN_LIBRARY -> Destination.Library
    else -> null
}
