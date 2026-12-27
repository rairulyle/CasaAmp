package com.skullpluggery.casaamp.core.playback

import com.skullpluggery.casaamp.core.model.MediaType
import com.skullpluggery.casaamp.core.model.PlayerQueue
import com.skullpluggery.casaamp.core.model.QueueItem
import com.skullpluggery.casaamp.core.model.RepeatMode

/* `at` is the place in the queue between the user's own tracks and those Autoplay added that are still to play. Before
   2.11 the server does not mark those, so it is the queue's end. */
data class Autoplay(val enabled: Boolean, val at: Int)

/* Null where Autoplay has no part: a queue that repeats, an endless mix, a live station at the end, or an end that is
   not loaded yet. From 2.11 the server also refuses to turn it on while the queue repeats. */
internal fun autoplayOf(queue: PlayerQueue?, items: List<QueueItem>): Autoplay? {
    val enabled = queue?.autoplayEnabled ?: return null
    val last = items.lastOrNull() ?: return null
    if (queue.isDynamic || queue.repeatMode in setOf(RepeatMode.ONE, RepeatMode.ALL)) return null
    val current = items.indexOfFirst { it.queueItemId == queue.currentItem?.queueItemId }
    val at = maxOf(current, items.indexOfLast { !it.addedByAutoplay }) + 1
    val endsHere = items.size >= queue.itemCount
    return Autoplay(enabled, at).takeUnless { (at == items.size && !endsHere) || (endsHere && last.mediaItem?.mediaType == MediaType.RADIO) }
}
