package com.skullpluggery.casaamp.core.playback

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/* Whether now playing's controls may go once they have not been used for a while: only while music plays, never `inUse`,
   with something open over the player (its actions, the looks, a panel, the lyrics' timing) or one of them held, and never
   for someone who finds them by touch exploration, who could not know where they went. */
fun controlsMayRest(playing: Boolean, inUse: Boolean, exploredByTouch: Boolean): Boolean = playing && !inUse && !exploredByTouch

/* A remote's own keys, whatever a client calls them. */
enum class RemoteKey { CENTER, LEFT, RIGHT, UP, DOWN }

/* What a key does to the music while the controls rest; it brings them back as well, and to them it does nothing. Google
   Play asks this of a player on a television (TV-PC): the center pauses and resumes, Left and Right go back and forward.
   Null for a key that only brings them back. */
fun actionWhileResting(key: RemoteKey, canSeek: Boolean): PlayerAction? = when (key) {
    RemoteKey.CENTER -> PlayerAction.PLAY_PAUSE
    RemoteKey.LEFT -> PlayerAction.SKIP_BACK.takeIf { canSeek }
    RemoteKey.RIGHT -> PlayerAction.SKIP_FORWARD.takeIf { canSeek }
    RemoteKey.UP, RemoteKey.DOWN -> null
}

/* Now playing's controls show, and after a while without use only the artwork, the words and the lyrics are left. Any use,
   and whatever keeps them from resting, brings them back at once. */
class ControlsRest(private val after: Duration = 30.seconds) {
    private val uses = MutableStateFlow(0L)
    private val _shown = MutableStateFlow(true)
    val shown: StateFlow<Boolean> = _shown.asStateFlow()

    /* Whether this use found them gone. */
    fun used(): Boolean {
        val gone = !_shown.value
        _shown.value = true
        uses.update { it + 1 }
        return gone
    }

    /* Runs as long as the player shows. */
    suspend fun watch(mayRest: Flow<Boolean>) = try {
        combine(mayRest, uses) { may, _ -> may }.collectLatest { may ->
            _shown.value = true
            if (!may) return@collectLatest
            delay(after)
            _shown.value = false
        }
    } finally {
        _shown.value = true
    }
}
