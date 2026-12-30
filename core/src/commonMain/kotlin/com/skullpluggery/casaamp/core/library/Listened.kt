package com.skullpluggery.casaamp.core.library

import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.isSpoken

private const val MILLIS_PER_SECOND = 1000

/* How far the user has listened to an audiobook or a podcast episode. */
sealed interface Listened {
    data object New : Listened
    data class Partly(val seconds: Int) : Listened
    data class Playing(val seconds: Int) : Listened
    data object Played : Listened
}

/* As the item was read; `KnownListened.of` also knows what changed since. */
val MediaItem.listened: Listened?
    get() = if (mediaType.isSpoken) listenedOf(fullyPlayed == true, (resumePositionMs ?: 0) / MILLIS_PER_SECOND) else null

/* A finished item can still carry the position it ended at. */
internal fun listenedOf(fullyPlayed: Boolean, seconds: Int): Listened = when {
    fullyPlayed -> Listened.Played
    seconds >= 1 -> Listened.Partly(seconds)
    else -> Listened.New
}
