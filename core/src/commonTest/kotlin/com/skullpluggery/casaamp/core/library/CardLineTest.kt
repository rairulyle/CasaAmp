package com.skullpluggery.casaamp.core.library

import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType
import kotlin.test.Test
import kotlin.test.assertEquals

class CardLineTest {
    private val by = listOf(MediaItem(itemId = "1", name = "The Example Band"))

    private fun line(type: MediaType, with: MediaItem.() -> MediaItem = { this }) =
        cardLineOf(MediaItem(itemId = "1", name = "One", mediaType = type).with(), kind = "kind")

    @Test fun itSaysWhomTheItemIsBy() {
        assertEquals("The Example Band", line(MediaType.TRACK) { copy(artists = by) })
        assertEquals("The Example Band", line(MediaType.ALBUM) { copy(artists = by, year = 1984) })
        assertEquals("demo", line(MediaType.PLAYLIST) { copy(owner = "demo") })
        assertEquals("Ada Quill", line(MediaType.AUDIOBOOK) { copy(authors = listOf("Ada Quill")) })
        assertEquals("Kettle House", line(MediaType.PODCAST) { copy(publisher = "Kettle House") })
        assertEquals("The Kettle Hour", line(MediaType.PODCAST_EPISODE) { copy(podcast = MediaItem(itemId = "2", name = "The Kettle Hour")) })
    }

    @Test fun itIsNeverEmpty() {
        MediaType.entries.forEach { assertEquals("kind", line(it), "$it") }
        assertEquals("1984", line(MediaType.ALBUM) { copy(year = 1984) })
    }
}
