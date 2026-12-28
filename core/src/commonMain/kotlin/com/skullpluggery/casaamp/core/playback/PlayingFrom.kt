package com.skullpluggery.casaamp.core.playback

import com.skullpluggery.casaamp.core.library.albumNameKey
import com.skullpluggery.casaamp.core.library.matches
import com.skullpluggery.casaamp.core.library.ownPage
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType
import com.skullpluggery.casaamp.core.model.PlayerQueue

internal const val ENDLESS_MIX_PROVIDER = "radio_playlist"
private const val ENDLESS_MIX_SUFFIX = " Endless Mix"
private val itemUri = Regex("([^:/]+)://([a-z_]+)/(.+)")

/* `page` is null where there is none to open, or several sources to choose from. */
data class PlayingFrom(val name: String, val endless: Boolean, val page: MediaItem?, val namedByTrack: Boolean = false)

/* The queue's sources are all that was added to it. From 2.11 the item that plays names its own, which is then the
   answer, except in an endless mix: that blends all of its sources. */
internal fun playingFromOf(queue: PlayerQueue): PlayingFrom? {
    val playing = queue.currentItem ?: return null
    val origin = playing.origin?.container
    val containers = when {
        queue.isDynamic -> queue.sources
        origin != null -> listOf(origin)
        playing.addedByAutoplay -> emptyList()
        else -> queue.sources
    }
    val sources = containers.filter { it.uri.isEmpty() || it.uri != playing.mediaItem?.uri }.map { it.mixSeed ?: it }.filter { it.name.isNotEmpty() }
    if (sources.isEmpty()) return null
    return PlayingFrom(
        name = sources.map { it.name }.distinct().joinToString(", "),
        endless = queue.isDynamic,
        page = sources.singleOrNull()?.ownPage,
        namedByTrack = !queue.isDynamic && sources.all { playing.mediaItem?.names(it) == true },
    )
}

private fun MediaItem.names(source: MediaItem): Boolean = when (source.mediaType) {
    MediaType.ALBUM -> listOfNotNull(album)
    MediaType.ARTIST -> artists
    MediaType.PODCAST -> listOfNotNull(podcast)
    else -> emptyList()
}.any { it.matches(source) || albumNameKey(it.name) == albumNameKey(source.name) }

/* The server names an endless mix after the item it is made from, and gives it that item's uri as its id. */
private val MediaItem.mixSeed: MediaItem?
    get() {
        if (provider.substringBefore("--") != ENDLESS_MIX_PROVIDER) return null
        val name = name.removeSuffix(ENDLESS_MIX_SUFFIX)
        val (provider, type, id) = itemUri.matchEntire(itemId)?.destructured ?: return MediaItem(itemId = "", name = name)
        val mediaType = MediaType.entries.firstOrNull { it.name.lowercase() == type } ?: MediaType.UNKNOWN
        return MediaItem(itemId = id, provider = provider, name = name, uri = itemId, mediaType = mediaType, image = image)
    }
