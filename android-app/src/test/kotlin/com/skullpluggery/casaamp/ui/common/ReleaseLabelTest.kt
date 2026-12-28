package com.skullpluggery.casaamp.ui.common

import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

private fun release(type: String?, year: Int?) = MediaItem(itemId = "r", mediaType = MediaType.ALBUM, albumType = type, year = year)

private val names = mapOf(R.string.album_type_live to "Live", R.string.album_type_compilation to "Compilation", R.string.album_type_soundtrack to "Soundtrack")

class ReleaseLabelTest {
    @Test
    fun anAlbumPageNamesItsRealType() {
        assertEquals(R.string.item_kind_single, albumKindOf("single"))
        assertEquals(R.string.item_kind_ep, albumKindOf("ep"))
        assertEquals(R.string.album_type_compilation, albumKindOf("compilation"))
        assertEquals(R.string.album_type_live, albumKindOf("live"))
        assertEquals(R.string.album_type_soundtrack, albumKindOf("soundtrack"))
        assertEquals(R.string.item_kind_album, albumKindOf("album"))
        assertEquals(R.string.item_kind_album, albumKindOf("unknown"))
        assertEquals(R.string.item_kind_album, albumKindOf(null))
    }

    @Test
    fun theHeroNamesTheTypeTheAlbumsPageNames() {
        listOf("single", "ep", "compilation", "live", "soundtrack", "album").forEach { type ->
            assertEquals(albumKindOf(type), itemKindOf(release(type, 2020)))
        }
    }

    @Test
    fun aListedAlbumWhoseTypeIsNotKnownIsNotCalledAnything() {
        listOf("unknown", "something_new", null).forEach { type ->
            assertNull(itemKindOf(release(type, 2020)))
            assertEquals("2020", versionCardLine(release(type, 2020)) { names.getValue(it) })
        }
    }

    @Test
    fun aReleaseFoldedIntoAlbumsNamesItsTypeBeforeItsYear() {
        assertEquals("Live · 2020", releaseCardLine(release("live", 2020)) { names.getValue(it) })
        assertEquals("Compilation · 2019", releaseCardLine(release("compilation", 2019)) { names.getValue(it) })
        assertEquals("Soundtrack", releaseCardLine(release("soundtrack", null)) { names.getValue(it) })
    }

    @Test
    fun aReleaseItsSectionNamesShowsOnlyItsYear() {
        listOf("album", "ep", "single", "unknown", null).forEach { type ->
            assertEquals("2021", releaseCardLine(release(type, 2021)) { names.getValue(it) })
        }
        assertEquals("", releaseCardLine(release("album", null)) { names.getValue(it) })
        assertNull(foldedTypeOf("album"))
    }

    @Test
    fun aVersionNamesItselfOrElseItsType() {
        assertEquals("Deluxe Edition · 2022", versionCardLine(release("live", 2022).copy(version = "Deluxe Edition")) { names.getValue(it) })
        assertEquals("Live · 2020", versionCardLine(release("live", 2020)) { names.getValue(it) })
        assertEquals("Single · 2021", versionCardLine(release("single", 2021)) { mapOf(R.string.item_kind_single to "Single").getValue(it) })
    }
}
