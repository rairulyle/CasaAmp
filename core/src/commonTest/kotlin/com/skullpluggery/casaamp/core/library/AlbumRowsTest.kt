package com.skullpluggery.casaamp.core.library

import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType
import com.skullpluggery.casaamp.core.model.ProviderMapping
import kotlin.test.Test
import kotlin.test.assertEquals

private const val SPOTIFY = "spotify--x"

private fun album(id: String, provider: String = SPOTIFY, name: String = "Weather for Two", version: String = "", year: Int? = 2021, spotifyId: String? = null) = MediaItem(
    itemId = id,
    provider = provider,
    name = name,
    version = version,
    uri = "$provider://album/$id",
    mediaType = MediaType.ALBUM,
    year = year,
    albumType = "album",
    providerMappings = listOfNotNull(spotifyId?.let { ProviderMapping(itemId = it, providerInstance = SPOTIFY) }),
)

private val shown = album("1", "library", spotifyId = "sp1")

private fun rowsOf(found: List<MediaItem> = emptyList(), releases: ArtistReleases = ArtistReleases(emptyList()), album: MediaItem = shown, limit: Int = 25) =
    albumRowsOf(album, found, releases, limit).let { rows -> rows.versions.map { it.uri } to rows.moreFromArtist.map { it.uri } }

class AlbumRowsTest {
    @Test fun theAlbumItselfAndRepeatsAreNoVersions() {
        val deluxe = album("sp2", version = "Deluxe")
        assertEquals(listOf(deluxe.uri), rowsOf(listOf(shown, album("sp1"), deluxe, deluxe)).first)
        assertEquals(listOf(deluxe.uri), rowsOf(listOf(shown, deluxe), album = album("sp1")).first)
    }

    @Test fun theSameAlbumOnAnotherServiceIsAVersion() {
        val elsewhere = album("t1", provider = "tidal--x")
        assertEquals(listOf(elsewhere.uri), rowsOf(listOf(elsewhere)).first)
    }

    @Test fun aVersionTheLibraryHasIsTheLibrarysItem() {
        val deluxe = album("2", "library", version = "Deluxe", spotifyId = "sp2")
        assertEquals(listOf(deluxe.uri) to emptyList(), rowsOf(listOf(album("sp2", version = "Deluxe")), ArtistReleases(listOf(shown, deluxe))))
    }

    @Test fun moreFromTheArtistIsNewestFirstWithoutTheAlbumAndItsVersions() {
        val deluxe = album("sp2", version = "Deluxe", year = 2022)
        val old = album("3", "library", name = "Attic Light", year = 1999)
        val new = album("sp4", name = "Lantern Weather", year = 2025)
        val undated = album("5", "library", name = "Compass", year = null)
        val releases = ArtistReleases(listOf(undated, old, shown), mapOf(SPOTIFY to listOf(album("sp1"), deluxe, new)))
        assertEquals(listOf(deluxe.uri) to listOf(new.uri, old.uri, undated.uri), rowsOf(listOf(deluxe), releases))
        assertEquals(listOf(new.uri), rowsOf(listOf(deluxe), releases, limit = 1).second)
    }

    @Test fun anAlbumWithNothingElseHasNoRows() {
        assertEquals(emptyList<String>() to emptyList(), rowsOf(releases = ArtistReleases(listOf(shown))))
    }
}
