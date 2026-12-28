package com.skullpluggery.casaamp.core.library

import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType

/* Whether an item holds anything that plays. UNKNOWN is for one that may well be empty, until its contents are read. */
enum class Contents { SOME, NONE, UNKNOWN }

/* The library numbers each kind of item from 1, so only with its kind does an id name one. */
data class ItemPlace(val mediaType: MediaType, val provider: String, val itemId: String)

/* What was found about albums, playlists, podcasts and folders when their contents were last read: whether they are empty. */
data class EmptyItems(private val serverId: String? = null, private val found: Map<ItemPlace, Boolean> = emptyMap()) {
    /* The server counts 0 episodes where it has not counted them, so only another count is an answer. */
    fun contentsOf(item: MediaItem): Contents {
        val isPodcast = item.mediaType == MediaType.PODCAST
        if (isPodcast && (item.totalEpisodes ?: 0) > 0) return Contents.SOME
        return when (item.places.firstNotNullOfOrNull(found::get)) {
            true -> Contents.NONE
            false -> Contents.SOME
            null -> if (isPodcast) Contents.UNKNOWN else Contents.SOME
        }
    }

    internal fun of(server: String): EmptyItems = if (server == serverId) this else EmptyItems(server)

    internal fun read(place: ItemPlace, empty: Boolean): EmptyItems = copy(found = found + (place to empty))

    internal fun without(item: MediaItem): EmptyItems = copy(found = found - item.places.toSet())
}

/* A folder's id can be its name alone, and its provider a domain: only its path tells it from another. */
internal fun folderPlace(path: String) = ItemPlace(MediaType.FOLDER, path.substringBefore("://"), path.substringAfter("://"))

private val MediaItem.places: List<ItemPlace>
    get() = if (path != null) {
        listOf(folderPlace(path))
    } else {
        listOf(ItemPlace(mediaType, provider, itemId)) +
            providerMappings.flatMap { listOf(it.providerInstance, it.providerDomain).map { provider -> ItemPlace(mediaType, provider, it.itemId) } }
    }

/* What a screen offers for an item while it shows: actions appear once there is an answer, and none is taken away again
   under the user. `late` is when they were not there from the start, and so go where they move nothing. */
data class Offer(val contents: Contents, val late: Boolean = false) {
    val plays: Boolean get() = contents == Contents.SOME

    fun then(now: Contents): Offer = if (plays) this else Offer(now, late = true)
}
