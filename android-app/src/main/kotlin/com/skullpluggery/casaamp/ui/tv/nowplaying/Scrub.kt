package com.skullpluggery.casaamp.ui.tv.nowplaying

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/* Where the progress bar stands while it does not follow the music, as a part of the track: under a finger, and after it
   until the player has gone where it was asked to. One for each track. */
@Stable
class Scrub {
    private var dragged by mutableStateOf<Double?>(null)
    var asked by mutableStateOf<Double?>(null)
        private set

    val held: Boolean get() = dragged != null
    val place: Double? get() = dragged ?: asked

    fun hold(place: Double) {
        dragged = place.coerceIn(0.0, 1.0)
    }

    fun move(by: Double) {
        dragged = dragged?.let { (it + by).coerceIn(0.0, 1.0) }
    }

    /* The place to go to, if a finger held one. */
    fun letGo(): Double? = dragged?.let(::goTo)

    fun goTo(place: Double): Double {
        dragged = null
        return place.coerceIn(0.0, 1.0).also { asked = it }
    }

    fun drop() {
        dragged = null
    }

    fun answered() {
        asked = null
    }
}

/* The last second is the least that is left of a track. */
internal fun secondsAt(place: Double, duration: Int): Int = (place * duration).toInt().coerceAtMost(duration - 1)
