package com.skullpluggery.casaamp.ui.common

import com.skullpluggery.casaamp.core.model.PlayOption
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/* `option` is how the user started playback from this app; null for anything else (resume, the media keys).
   Play next and Add to queue start nothing. */
fun opensNowPlaying(option: PlayOption?, succeeded: Boolean, enabled: Boolean, nowPlayingOpen: Boolean): Boolean =
    (option == PlayOption.PLAY || option == PlayOption.REPLACE) && succeeded && enabled && !nowPlayingOpen

/* `resumed`: the app is in front. Out of it nothing counts, so coming back starts a whole minute again. */
data class IdleConditions(
    val playing: Boolean,
    val browsing: Boolean,
    val typing: Boolean,
    val panelOpen: Boolean,
    val enabled: Boolean,
    val resumed: Boolean,
) {
    val counts: Boolean get() = playing && browsing && !typing && !panelOpen && enabled && resumed
}

/* Opens now playing after a minute of music with no key pressed on a browse screen. Every key press, and
   every change of the conditions, starts the minute again. */
class IdleWatch(private val timeout: Duration = 60.seconds) {
    private val presses = MutableStateFlow(0L)

    fun keyPressed() = presses.update { it + 1 }

    suspend fun watch(conditions: Flow<IdleConditions>, onIdle: () -> Unit) {
        combine(conditions, presses) { now, _ -> now.counts }.collectLatest { counts ->
            if (counts) {
                delay(timeout)
                onIdle()
            }
        }
    }
}
