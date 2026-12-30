package com.skullpluggery.casaamp.core.playback

import com.skullpluggery.casaamp.core.model.PlaybackState

/** Whose music Stop ends: that of the speaker alone, or of the group it leads or plays along in, as the server hands a
 *  member's stop to its leader. The queue and the place in it stay, so Play goes on from there. */
enum class StopReach { SPEAKER, GROUP }

/** `name` is the speaker's, or that of its group's leader. */
data class Stopped(val name: String, val reach: StopReach)

/* Null where there is nothing to stop. */
internal val PlaybackSource.stops: StopReach?
    get() = when {
        !player.available || state !in setOf(PlaybackState.PLAYING, PlaybackState.PAUSED) -> null
        playsAlong || followersOf(player).isNotEmpty() -> StopReach.GROUP
        else -> StopReach.SPEAKER
    }
