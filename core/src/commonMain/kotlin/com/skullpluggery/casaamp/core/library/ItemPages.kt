package com.skullpluggery.casaamp.core.library

import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType

/* The provider Music Assistant 2.11 gives an item it knows only by an id from MusicBrainz, such as the album of a top
   track that is on none of the user's services. It can play such a track, but not list what an album or artist holds. */
internal const val EXTERNAL = "external"

/* The first artist and the album of an item, and a track itself, when they have a page: only what opening it needs, so nothing else that
   changes in them counts as a change. */
val MediaItem.artistPage: MediaItem? get() = artists.firstOrNull()?.pageOf(MediaType.ARTIST)

val MediaItem.albumPage: MediaItem? get() = album?.pageOf(MediaType.ALBUM)

val MediaItem.trackPage: MediaItem? get() = pageOf(MediaType.TRACK)

val MediaItem.podcastPage: MediaItem? get() = podcast?.pageOf(MediaType.PODCAST)

private val pageTypes = setOf(MediaType.ARTIST, MediaType.ALBUM, MediaType.PLAYLIST, MediaType.GENRE, MediaType.AUDIOBOOK, MediaType.PODCAST)

internal val MediaItem.ownPage: MediaItem? get() = mediaType.takeIf { it in pageTypes }?.let(::pageOf)

private fun MediaItem.pageOf(type: MediaType): MediaItem? {
    if (mediaType != type || itemId.isEmpty() || provider.isEmpty() || provider == EXTERNAL) return null
    return MediaItem(itemId = itemId, provider = provider, name = name, uri = uri, mediaType = type, image = art)
}

/* One item can go by its library id or by the id of any provider that has it. */
fun MediaItem.isSameItemAs(other: MediaItem): Boolean =
    mediaType == other.mediaType &&
        (itemId == other.itemId && provider == other.provider ||
            providerMappings.any { it.itemId == other.itemId && other.provider in listOf(it.providerInstance, it.providerDomain) })

/* Whichever of the two lists the other's id: how a listed item is known to be the one that plays. */
fun MediaItem.matches(other: MediaItem): Boolean = isSameItemAs(other) || other.isSameItemAs(this)
