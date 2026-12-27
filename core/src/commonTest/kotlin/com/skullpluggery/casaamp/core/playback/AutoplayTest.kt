package com.skullpluggery.casaamp.core.playback

import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType
import com.skullpluggery.casaamp.core.model.PlayerQueue
import com.skullpluggery.casaamp.core.model.QueueItem
import com.skullpluggery.casaamp.core.model.RepeatMode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class AutoplayTest {
    /* One letter per item: `u` the user's, `a` Autoplay's. */
    private fun items(kinds: String) = kinds.mapIndexed { i, kind -> QueueItem("$i", "q", addedByAutoplay = kind == 'a') }

    private fun queue(items: List<QueueItem>, current: Int) =
        PlayerQueue("q", itemCount = items.size, autoplayEnabled = true, currentItem = items.getOrNull(current))

    private fun at(kinds: String, current: Int) = items(kinds).let { autoplayOf(queue(it, current), it, toEnd = true)?.at }

    @Test fun standsBeforeTheFirstTrackAutoplayAdded() = assertEquals(3, at("uuuaa", current = 1))

    @Test fun standsAtTheEndWithoutAny() = assertEquals(3, at("uuu", current = 1))

    @Test fun standsAfterTheTrackThatPlaysOnceAutoplayIsPlaying() = assertEquals(4, at("uuaaaa", current = 3))

    @Test fun aTrackTheUserMovedAmongAutoplaysIsStillTheUsers() = assertEquals(4, at("uuauaa", current = 0))

    @Test fun aQueueThatPlayedToItsEndHasNoCurrentTrack() = assertEquals(2, at("uu", current = -1))

    @Test fun waitsForTheEndToLoad() {
        val loaded = items("uuu")
        assertNull(autoplayOf(queue(loaded, 0).copy(itemCount = 9), loaded, toEnd = false))
        val withAutoplay = items("uua")
        assertEquals(2, autoplayOf(queue(withAutoplay, 0).copy(itemCount = 9), withAutoplay, toEnd = false)?.at)
    }

    @Test fun isAbsentWhereAutoplayHasNoPart() {
        val items = items("uu")
        val queue = queue(items, 0)
        val station = items.dropLast(1) + items.last().copy(mediaItem = MediaItem("r", mediaType = MediaType.RADIO))
        assertNull(autoplayOf(queue.copy(autoplayEnabled = null), items, toEnd = true))
        assertNull(autoplayOf(queue.copy(isDynamic = true), items, toEnd = true))
        assertNull(autoplayOf(queue.copy(repeatMode = RepeatMode.ALL), items, toEnd = true))
        assertNull(autoplayOf(queue.copy(repeatMode = RepeatMode.ONE), items, toEnd = true))
        assertNull(autoplayOf(queue, emptyList(), toEnd = true))
        assertNull(autoplayOf(queue(station, 0), station, toEnd = true))
        assertNull(autoplayOf(null, items, toEnd = true))
    }
}
