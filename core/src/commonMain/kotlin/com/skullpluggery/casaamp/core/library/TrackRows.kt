package com.skullpluggery.casaamp.core.library

import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.detailsLine

/* What the page of a track shows under it. `albums` leaves out the track's own, which its page names already. */
data class TrackRows(
    val similar: List<MediaItem> = emptyList(),
    val versions: List<MediaItem> = emptyList(),
    val albums: List<MediaItem> = emptyList(),
)

/* Tells a version of a track from the others, which share its name and artist. */
fun trackVersionLine(track: MediaItem): String = detailsLine(track.version, track.album?.name)

internal fun trackRowsOf(track: MediaItem, similar: List<MediaItem>, versions: List<MediaItem>, inLibrary: List<MediaItem>, albums: List<MediaItem>) =
    TrackRows(
        similar = similar.othersThan(track),
        versions = versions.versionsOf(track, inLibrary),
        albums = track.album?.let(albums::othersThan) ?: albums.distinctBy { it.uri },
    )
