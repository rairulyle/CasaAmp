package com.skullpluggery.casaamp.core.library

import com.skullpluggery.casaamp.core.model.MediaItem

/* What follows the tracks of an album. */
data class AlbumRows(val versions: List<MediaItem> = emptyList(), val moreFromArtist: List<MediaItem> = emptyList())

internal fun albumRowsOf(album: MediaItem, found: List<MediaItem>, releases: ArtistReleases, limit: Int): AlbumRows {
    val versions = found.versionsOf(album, releases.library)
    val more = releases.inOrder(albumsNotAmong(versions + album, releases.all), SortOrder.NEWEST_FIRST).take(limit)
    return AlbumRows(versions, more)
}
