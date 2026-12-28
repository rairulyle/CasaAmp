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

/* A finished item can still carry the position it ended at. */
val MediaItem.listened: Listened?
    get() = when {
        !mediaType.isSpoken -> null
        fullyPlayed == true -> Listened.Played
        (resumePositionMs ?: 0) >= MILLIS_PER_SECOND -> Listened.Partly(resumePositionMs!! / MILLIS_PER_SECOND)
        else -> Listened.New
    }
