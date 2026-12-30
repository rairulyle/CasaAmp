package com.skullpluggery.casaamp.core.playback

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/* Whether now playing's controls may go once they have not been used for a while: only while music plays, never `inUse`,
   with something open over the player (its actions, the looks, a panel, the lyrics' timing) or one of them held, and never
   for someone who finds them by touch exploration, who could not know where they went. */
fun controlsMayRest(playing: Boolean, inUse: Boolean, exploredByTouch: Boolean): Boolean = playing && !inUse && !exploredByTouch

/** How long now playing's controls stay without use. */
enum class ControlsStay(val time: Duration?) { SECONDS_3(3.seconds), SECONDS_10(10.seconds), SECONDS_30(30.seconds), ALWAYS(null) }

/* A remote's own keys, whatever a client calls them. */
enum class RemoteKey { CENTER, LEFT, RIGHT, UP, DOWN }

/* What a key does while the controls rest, besides bringing them back. */
sealed interface RestingKey {
    /* It is for what has the focus, as ever. */
    data object Goes : RestingKey

    /* It does nothing else, or only `action` to the music. The center pauses and resumes, as Google Play asks of a player on a
       television (TV-PC); an arrow is how one looks for the controls, which must not cost the place in the track. */
    data class Shows(val action: PlayerAction?) : RestingKey
}

/* `key` is null for one that is no remote's own, such as a media key, which does what it says. */
fun keyWhile(resting: Boolean, key: RemoteKey?): RestingKey = when {
    !resting || key == null -> RestingKey.Goes
    key == RemoteKey.CENTER -> RestingKey.Shows(PlayerAction.PLAY_PAUSE)
    else -> RestingKey.Shows(action = null)
}

/* Now playing's controls show, and after a while without use only the artwork, the words and the lyrics are left. Any use,
   and whatever keeps them from resting, brings them back at once. */
class ControlsRest(private val stay: Flow<ControlsStay> = flowOf(ControlsStay.SECONDS_3)) {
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
        combine(mayRest, stay, uses) { may, stays, _ -> stays.time.takeIf { may } }.collectLatest { after ->
            _shown.value = true
            if (after == null) return@collectLatest
            delay(after)
            _shown.value = false
        }
    } finally {
        _shown.value = true
    }
}
