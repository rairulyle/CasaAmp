package com.skullpluggery.casaamp.core.library

import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType
import com.skullpluggery.casaamp.core.model.Metadata
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AboutTest {
    private fun item(type: MediaType, description: String?) = MediaItem(itemId = "1", mediaType = type, metadata = Metadata(description = description))

    @Test fun artistsAlbumsAndWhatIsSpokenAreDescribedInPlainText() =
        listOf(MediaType.ARTIST, MediaType.ALBUM, MediaType.AUDIOBOOK, MediaType.PODCAST).forEach { assertEquals("Born in Ostrel.", item(it, "<p>Born in <b>Ostrel</b>.</p>").about) }

    @Test fun nothingIsSaidOfTheRestOrWithoutWords() {
        assertNull(item(MediaType.PLAYLIST, "Songs").about)
        listOf(null, "", "<p> </p>", "&nbsp;").forEach { assertNull(item(MediaType.ARTIST, it).about) }
    }

    @Test fun onlyWhatTheServerMarksIsExplicit() {
        assertTrue(MediaItem(itemId = "1", metadata = Metadata(explicit = true)).isExplicit)
        listOf(null, Metadata(), Metadata(explicit = false)).forEach { assertFalse(MediaItem(itemId = "1", metadata = it).isExplicit) }
    }
}
