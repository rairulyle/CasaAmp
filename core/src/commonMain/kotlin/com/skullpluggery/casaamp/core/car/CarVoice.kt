package com.skullpluggery.casaamp.core.car

import com.skullpluggery.casaamp.core.library.SearchResults
import com.skullpluggery.casaamp.core.library.foldAccents
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType

private fun plain(text: String) = foldAccents(text.trim().lowercase())

/* What "play ..." means: something of the `wanted` type where the car heard one, else what goes by exactly that name, else the
   best song, else the best of anything. */
fun spokenPick(results: SearchResults, query: String, wanted: MediaType? = null): MediaItem? {
    val all = with(results) { listOf(artists, playlists, albums, tracks, radio, audiobooks, podcasts) }.flatten().filter { carItemOf(it) != null }
    val named = { item: MediaItem -> plain(item.name) == plain(query) }
    return all.filter { it.mediaType == wanted }.let { ofType -> ofType.firstOrNull(named) ?: ofType.firstOrNull() }
        ?: all.firstOrNull(named)
        ?: all.firstOrNull { it.mediaType == MediaType.TRACK }
        ?: all.firstOrNull()
}
