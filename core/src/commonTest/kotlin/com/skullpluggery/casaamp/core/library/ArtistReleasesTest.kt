package com.skullpluggery.casaamp.core.library

import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType
import com.skullpluggery.casaamp.core.model.ProviderMapping
import kotlin.test.Test
import kotlin.test.assertEquals

private fun release(
    name: String,
    type: String?,
    year: Int? = 2020,
    provider: String = "library",
    itemId: String = name,
    version: String = "",
    mappings: List<ProviderMapping> = emptyList(),
) = MediaItem(
    itemId = itemId,
    provider = provider,
    name = name,
    version = version,
    uri = "$provider://album/$itemId",
    mediaType = MediaType.ALBUM,
    year = year,
    albumType = type,
    providerMappings = mappings,
)

private fun mapping(instance: String, itemId: String) = ProviderMapping(itemId = itemId, providerInstance = instance)

class ArtistReleasesTest {
    @Test fun albumsEpsAndSinglesAreSeparated() {
        val sections = releaseSections(
            listOf(release("Long Player", "album"), release("Short Player", "ep"), release("One Song", "single"), release("Second Song", "single", 2021)),
            AlbumSort.NEWEST_FIRST,
        )
        assertEquals(
            listOf(
                ReleaseKind.ALBUM to listOf("Long Player"),
                ReleaseKind.EP to listOf("Short Player"),
                ReleaseKind.SINGLE to listOf("Second Song", "One Song"),
            ),
            sections.map { section -> section.kind to section.items.map { it.name } },
        )
    }

    @Test fun unknownTypesStayWithAlbums() {
        val types = listOf("album", "compilation", "unknown", "live", "soundtrack", "something_new", null)
        assertEquals(List(types.size) { ReleaseKind.ALBUM }, types.map(::releaseKindOf))
    }

    @Test fun anEmptySectionIsLeftOut() {
        assertEquals(listOf(ReleaseKind.SINGLE), releaseSections(listOf(release("One Song", "single")), AlbumSort.NEWEST_FIRST).map { it.kind })
        assertEquals(emptyList(), releaseSections(emptyList(), AlbumSort.NEWEST_FIRST))
    }

    @Test fun everySectionFollowsTheSameSort() {
        val sections = releaseSections(
            listOf(release("Beta Album", "album", 2001), release("Alpha Album", "album", 2002), release("Beta EP", "ep", 2001), release("Alpha EP", "ep", 2002)),
            AlbumSort.NAME_A_TO_Z,
        )
        assertEquals(listOf(listOf("Alpha Album", "Beta Album"), listOf("Alpha EP", "Beta EP")), sections.map { s -> s.items.map { it.name } })
    }

    @Test fun aProviderAlbumAlreadyInTheLibraryIsShownOnceAsTheLibraryItem() {
        val owned = release("Weather for Two", "album", mappings = listOf(mapping("filesystem--x", "7"), mapping("spotify--x", "sp7")))
        val providerCopy = release("Weather for Two", "album", provider = "spotify--x", itemId = "sp7")
        val notOwned = release("Lantern Weather", "album", 2025, provider = "spotify--x", itemId = "sp9")
        assertEquals(listOf(owned, notOwned), mergeArtistAlbums(listOf(owned), listOf(listOf(providerCopy, notOwned))))
    }

    @Test fun theSameAlbumFromTwoProvidersIsShownOnce() {
        val fromSpotify = release("Lantern Weather", "album", 2025, provider = "spotify--x", itemId = "sp9")
        val fromTidal = release("lantern weather", "album", 2025, provider = "tidal--x", itemId = "td9")
        assertEquals(listOf(fromSpotify), mergeArtistAlbums(emptyList(), listOf(listOf(fromSpotify), listOf(fromTidal))))
    }

    @Test fun anotherVersionOrAnotherYearIsAnotherAlbum() {
        val original = release("Lantern Weather", "album", 2025, provider = "spotify--x", itemId = "sp9")
        val live = release("Lantern Weather", "album", 2025, provider = "spotify--x", itemId = "sp10", version = "Live")
        val reissue = release("Lantern Weather", "album", 2030, provider = "tidal--x", itemId = "td11")
        val undated = release("Lantern Weather", "album", null, provider = "tidal--x", itemId = "td12")
        assertEquals(listOf(original, live, reissue), mergeArtistAlbums(emptyList(), listOf(listOf(original, live), listOf(reissue, undated))))
    }
}
