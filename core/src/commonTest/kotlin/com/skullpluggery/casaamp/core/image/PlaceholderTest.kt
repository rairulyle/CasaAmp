package com.skullpluggery.casaamp.core.image

import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType
import kotlin.test.Test
import kotlin.test.assertEquals

class PlaceholderTest {
    @Test
    fun everyKindHasItsPlaceholder() = assertEquals(
        mapOf(
            MediaType.ARTIST to Placeholder.ARTIST,
            MediaType.ALBUM to Placeholder.ALBUM,
            MediaType.TRACK to Placeholder.MUSIC,
            MediaType.PLAYLIST to Placeholder.PLAYLIST,
            MediaType.RADIO to Placeholder.RADIO,
            MediaType.GENRE to Placeholder.MUSIC,
            MediaType.AUDIOBOOK to Placeholder.AUDIOBOOK,
            MediaType.PODCAST to Placeholder.PODCAST,
            MediaType.PODCAST_EPISODE to Placeholder.PODCAST,
            MediaType.FOLDER to Placeholder.MUSIC,
            MediaType.UNKNOWN to Placeholder.MUSIC,
        ),
        MediaType.entries.associateWith { placeholderOf(it) },
    )

    @Test
    fun whatIsOfNoKnownKindKeepsTheNote() = assertEquals(Placeholder.MUSIC, placeholderOf(null))

    @Test
    fun anItemTellsItsKind() {
        val station = MediaItem(itemId = "1", name = "Quillfield FM", mediaType = MediaType.RADIO)
        assertEquals(Placeholder.RADIO, station.placeholder)
        assertEquals(Placeholder.MUSIC, null.placeholder)
    }
}
