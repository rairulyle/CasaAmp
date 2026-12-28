package com.skullpluggery.casaamp.core.library

import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType

/* Whether an item holds anything that plays. UNKNOWN is for one that may well be empty, until its contents are read. */
enum class Contents { SOME, NONE, UNKNOWN }

/* What was found about albums, playlists, podcasts and folders when their contents were last read: whether they are empty. */
data class EmptyItems(private val serverId: String? = null, private val found: Map<Pair<String, String>, Boolean> = emptyMap()) {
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

    internal fun read(itemId: String, provider: String, empty: Boolean): EmptyItems = copy(found = found + ((provider to itemId) to empty))

    internal fun readFolder(path: String, empty: Boolean): EmptyItems = folderPlace(path).let { (provider, folder) -> read(folder, provider, empty) }

    internal fun without(item: MediaItem): EmptyItems = copy(found = found - item.places.toSet())
}

/* A folder's id can be its name alone, and its provider a domain: only its path tells it from another. */
private fun folderPlace(path: String) = path.substringBefore("://") to path.substringAfter("://")

private val MediaItem.places: List<Pair<String, String>>
    get() = if (path != null) listOf(folderPlace(path)) else listOf(provider to itemId) + providerMappings.flatMap { listOf(it.providerInstance to it.itemId, it.providerDomain to it.itemId) }

/* What a screen offers for an item while it shows: actions appear once there is an answer, and none is taken away again
   under the user. `late` is when they were not there from the start, and so go where they move nothing. */
data class Offer(val contents: Contents, val late: Boolean = false) {
    val plays: Boolean get() = contents == Contents.SOME

    fun then(now: Contents): Offer = if (plays) this else Offer(now, late = true)
}
