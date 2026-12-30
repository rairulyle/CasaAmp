package com.skullpluggery.casaamp.core.image

import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType

/* What stands in for a picture that an item does not have. */
enum class Placeholder { ARTIST, ALBUM, MUSIC, PLAYLIST, RADIO, AUDIOBOOK, PODCAST }

/* Null for what is of no known kind, as music from outside Music Assistant is. */
fun placeholderOf(type: MediaType?): Placeholder = when (type) {
    MediaType.ARTIST -> Placeholder.ARTIST
    MediaType.ALBUM -> Placeholder.ALBUM
    MediaType.PLAYLIST -> Placeholder.PLAYLIST
    MediaType.RADIO -> Placeholder.RADIO
    MediaType.AUDIOBOOK -> Placeholder.AUDIOBOOK
    MediaType.PODCAST, MediaType.PODCAST_EPISODE -> Placeholder.PODCAST
    MediaType.TRACK, MediaType.GENRE, MediaType.FOLDER, MediaType.UNKNOWN, null -> Placeholder.MUSIC
}

val MediaItem?.placeholder: Placeholder get() = placeholderOf(this?.mediaType)
