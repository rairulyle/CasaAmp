package com.skullpluggery.casaamp.core.library

import com.skullpluggery.casaamp.core.model.MediaItem

/* Albums, playlists, podcasts and folders found to hold nothing that could be played, when their contents were last read. */
data class EmptyItems(private val serverId: String? = null, private val places: Set<Pair<String, String>> = emptySet()) {
    fun holds(item: MediaItem): Boolean = places.isNotEmpty() && item.places.any { it in places }

    internal fun of(server: String): EmptyItems = if (server == serverId) this else EmptyItems(server)

    internal fun read(itemId: String, provider: String, empty: Boolean): EmptyItems =
        (provider to itemId).let { place -> copy(places = if (empty) places + place else places - place) }

    internal fun readFolder(path: String, empty: Boolean): EmptyItems = folderPlace(path).let { (provider, folder) -> read(folder, provider, empty) }

    internal fun without(item: MediaItem): EmptyItems = copy(places = places - item.places.toSet())
}

/* A folder's id can be its name alone, and its provider a domain: only its path tells it from another. */
private fun folderPlace(path: String) = path.substringBefore("://") to path.substringAfter("://")

private val MediaItem.places: List<Pair<String, String>>
    get() = if (path != null) listOf(folderPlace(path)) else listOf(provider to itemId) + providerMappings.flatMap { listOf(it.providerInstance to it.itemId, it.providerDomain to it.itemId) }
