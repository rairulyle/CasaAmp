package com.skullpluggery.casaamp.ui.tv.nowplaying

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/* Whose a finger's drag over the lyrics is. Downwards it closes the page while the lines follow the song, since then no one
   is looking for a line; someone who has scrolled away from the song scrolls on, and closes the page from the lines' top.
   A drag that starts upwards scrolls. Positive distances are downwards. */
@Stable
internal class PagePull {
    var linesFollow = false
    var taken by mutableStateOf(false)
        private set

    /* Whether this drag scrolls the lines, once that is decided. */
    var scrolls by mutableStateOf(false)
        private set
    private var mayTake = false

    /* A mouse wheel scrolls without touching, and always means the lines. */
    fun touch(down: Boolean) {
        mayTake = down && linesFollow
        if (down) scrolls = false
    }

    /* Before the lines scroll `by`: whether the page takes it. */
    fun takesBefore(by: Float): Boolean {
        if (taken || by == 0f) return taken
        if (mayTake && !scrolls && by > 0f) taken = true else scrolls = true
        return taken
    }

    /* After they have `scrolled`, with this much `left`. */
    fun takesAfter(scrolled: Float, left: Float): Boolean {
        if (!taken && left > 0f && scrolled == 0f) taken = true
        return taken
    }

    /* Whether the page was held. */
    fun letGo(): Boolean = taken.also { taken = false }
}
