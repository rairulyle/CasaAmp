package com.skullpluggery.casaamp.core.library

import com.skullpluggery.casaamp.core.model.MediaItem

const val POPULAR_TRACK_LIMIT = 10

enum class ReleaseKind { ALBUM, EP, SINGLE }

data class ReleaseSection(val kind: ReleaseKind, val items: List<MediaItem>)

/* Compilations, live albums, soundtracks and any type a newer server adds stay with the albums, so nothing disappears. */
fun releaseKindOf(albumType: String?): ReleaseKind = when (albumType) {
    "ep" -> ReleaseKind.EP
    "single" -> ReleaseKind.SINGLE
    else -> ReleaseKind.ALBUM
}

fun releaseSections(albums: List<MediaItem>, sort: AlbumSort): List<ReleaseSection> {
    val byKind = albums.groupBy { releaseKindOf(it.albumType) }
    return ReleaseKind.entries.mapNotNull { kind -> byKind[kind]?.let { ReleaseSection(kind, it.sortedFor(sort)) } }
}

/* The library's albums, then each provider's that are not already shown. A provider album is the library's when
   a library album maps to it (how the server resolves a provider item to its library item); across providers two
   albums are one when name and version match and their years do not differ (the core of the server's
   `compare_album`, without the external ids and track lists the listings do not carry). */
fun mergeArtistAlbums(library: List<MediaItem>, providerListings: List<List<MediaItem>>): List<MediaItem> =
    providerListings.flatten().fold(library) { shown, candidate ->
        if (shown.any { it.isSameAlbumAs(candidate) }) shown else shown + candidate
    }

private fun MediaItem.isSameAlbumAs(other: MediaItem): Boolean =
    uri == other.uri ||
        providerMappings.any { it.providerInstance == other.provider && it.itemId == other.itemId } ||
        (
            name.equals(other.name, ignoreCase = true) &&
                version.equals(other.version, ignoreCase = true) &&
                (year == null || other.year == null || year == other.year)
            )
