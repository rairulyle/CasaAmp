package com.skullpluggery.casaamp.core.playback

import com.skullpluggery.casaamp.core.library.KnownListened
import com.skullpluggery.casaamp.core.library.Listened
import com.skullpluggery.casaamp.core.library.matches
import com.skullpluggery.casaamp.core.model.MediaItem

/* The server counts an item that still plays as played this close to its end. */
private const val PLAYED_WITH_LEFT = 10

fun NowPlaying?.isOn(item: MediaItem): Boolean = this?.playingItem?.matches(item) == true

/* How far `item` is listened to: for the one that is on, where it is now, as its saved position is from before. */
fun NowPlaying?.listenedTo(item: MediaItem, known: KnownListened = KnownListened(), position: () -> Double): Listened? {
    val saved = known.of(item) ?: return null
    val now = this?.takeIf { it.isOn(item) } ?: return saved
    val seconds = position().toInt()
    return when {
        now.isPlaying -> Listened.Playing(seconds)
        seconds <= 0 -> saved
        seconds >= (now.duration ?: Int.MAX_VALUE) - PLAYED_WITH_LEFT -> Listened.Played
        else -> Listened.Partly(seconds)
    }
}
