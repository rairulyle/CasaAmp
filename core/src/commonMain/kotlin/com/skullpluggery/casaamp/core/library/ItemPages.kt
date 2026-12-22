package com.skullpluggery.casaamp.core.library

import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType

/* The first artist and the album of an item, when they have a page: only what opening it needs, so nothing else that
   changes in them counts as a change. */
val MediaItem.artistPage: MediaItem? get() = artists.firstOrNull()?.pageOf(MediaType.ARTIST)

val MediaItem.albumPage: MediaItem? get() = album?.pageOf(MediaType.ALBUM)

private fun MediaItem.pageOf(type: MediaType): MediaItem? {
    if (mediaType != type || itemId.isEmpty() || provider.isEmpty()) return null
    return MediaItem(itemId = itemId, provider = provider, name = name, uri = uri, mediaType = type, image = art)
}

/* One item can go by its library id or by the id of any provider that has it. */
fun MediaItem.isSameItemAs(other: MediaItem): Boolean =
    mediaType == other.mediaType &&
        (itemId == other.itemId && provider == other.provider ||
            providerMappings.any { it.itemId == other.itemId && other.provider in listOf(it.providerInstance, it.providerDomain) })
