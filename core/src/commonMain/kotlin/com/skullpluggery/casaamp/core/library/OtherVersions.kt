package com.skullpluggery.casaamp.core.library

import com.skullpluggery.casaamp.core.model.MediaItem

/* The server finds versions at the services, also those the library has: the library's own item stands for these. */
internal fun List<MediaItem>.versionsOf(item: MediaItem, library: List<MediaItem>): List<MediaItem> =
    map { version -> library.firstOrNull { it.isSameItemAs(version) } ?: version }.othersThan(item)

internal fun List<MediaItem>.othersThan(item: MediaItem): List<MediaItem> =
    filterNot { it.isSameItemAs(item) || item.isSameItemAs(it) }.distinctBy { it.uri }
