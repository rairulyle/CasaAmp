package com.skullpluggery.casaamp.core.library

import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType

/** What a card says under an item's name: whom or what it is by, else what it is, which is `kind` in the app's words. */
fun cardLineOf(item: MediaItem, kind: String): String = when (item.mediaType) {
    MediaType.PLAYLIST -> item.owner.ifEmpty { kind }
    MediaType.ALBUM -> item.byline.ifEmpty { item.year?.toString() ?: kind }
    else -> item.byline.ifEmpty { kind }
}
