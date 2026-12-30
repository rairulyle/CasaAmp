package com.skullpluggery.casaamp.core.library

import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType
import com.skullpluggery.casaamp.core.model.isSpoken
import com.skullpluggery.casaamp.core.model.plainTextOf

/* The biography of an artist, the notes on an album, or what a book or podcast is about, as plain text. */
val MediaItem.about: String?
    get() = metadata?.description
        ?.takeIf { mediaType == MediaType.ARTIST || mediaType == MediaType.ALBUM || mediaType.isSpoken }
        ?.let(::plainTextOf)
        ?.takeIf { it.isNotEmpty() }
