package com.skullpluggery.casaamp.core.library

import com.skullpluggery.casaamp.core.model.MediaItem

/* What follows the tracks of an album. */
data class AlbumRows(val versions: List<MediaItem> = emptyList(), val moreFromArtist: List<MediaItem> = emptyList())

/* The server finds versions at the services, also those the library has: the library's own item stands for these. */
internal fun albumRowsOf(album: MediaItem, found: List<MediaItem>, releases: ArtistReleases, limit: Int): AlbumRows {
    val versions = found
        .map { version -> releases.library.firstOrNull { it.isSameItemAs(version) } ?: version }
        .filterNot { it.isSameItemAs(album) || album.isSameItemAs(it) }
        .distinctBy { it.uri }
    val more = albumsNotAmong(versions + album, releases.all).releasesInOrder(SortOrder.NEWEST_FIRST).take(limit)
    return AlbumRows(versions, more)
}
