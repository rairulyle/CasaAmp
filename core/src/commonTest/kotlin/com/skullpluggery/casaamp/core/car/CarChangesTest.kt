package com.skullpluggery.casaamp.core.car

import com.skullpluggery.casaamp.core.library.LibraryChange
import com.skullpluggery.casaamp.core.library.LibraryKind
import com.skullpluggery.casaamp.core.library.Outdated
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType
import kotlin.test.Test
import kotlin.test.assertEquals

class CarChangesTest {
    private val artist = MediaItem("5", "library", uri = "library://artist/5", mediaType = MediaType.ARTIST)
    private val album = MediaItem("7", "library", uri = "library://album/7", mediaType = MediaType.ALBUM, artists = listOf(artist))
    private val page = CarNode.Page(MediaType.ARTIST, "5", "library", "library://artist/5", "Five")
    private val places = listOf(CarNode.Home, CarNode.Library, CarNode.Kind(LibraryKind.ALBUMS), CarNode.Kind(LibraryKind.RADIO), page)

    private fun outdatedBy(change: LibraryChange) = places.filter { change.outdates(it) == Outdated.YES }

    @Test fun whatACarListsFollowsTheLibrary() {
        listOf(LibraryChange.Added(album), LibraryChange.Removed(album)).forEach {
            assertEquals(places - CarNode.Kind(LibraryKind.RADIO), outdatedBy(it))
        }
        assertEquals(places, outdatedBy(LibraryChange.Unheard))
        assertEquals(Outdated.NO, LibraryChange.Unheard.outdates(CarNode.Root))
    }

    @Test fun aSongThatEndsChangesNoListInACar() = assertEquals(emptyList(), outdatedBy(LibraryChange.Played(album)))
}
