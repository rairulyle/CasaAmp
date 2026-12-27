package com.skullpluggery.casaamp.core.library

import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType
import com.skullpluggery.casaamp.core.model.ProviderMapping
import kotlin.test.Test
import kotlin.test.assertEquals

private const val SPOTIFY = "spotify--x"

private fun item(type: MediaType, id: String, provider: String = SPOTIFY, spotifyId: String? = null) = MediaItem(
    itemId = id,
    provider = provider,
    name = "Weather for Two",
    uri = "$provider://${type.name.lowercase()}/$id",
    mediaType = type,
    providerMappings = listOfNotNull(spotifyId?.let { ProviderMapping(itemId = it, providerInstance = SPOTIFY) }),
)

private fun track(id: String, provider: String = SPOTIFY, spotifyId: String? = null) = item(MediaType.TRACK, id, provider, spotifyId)

private fun album(id: String, provider: String = SPOTIFY, spotifyId: String? = null) = item(MediaType.ALBUM, id, provider, spotifyId)

private val shown = track("1", "library", spotifyId = "sp1").copy(album = album("a1", "library"))

private fun rowsOf(
    track: MediaItem = shown,
    similar: List<MediaItem> = emptyList(),
    versions: List<MediaItem> = emptyList(),
    inLibrary: List<MediaItem> = emptyList(),
    albums: List<MediaItem> = emptyList(),
) = trackRowsOf(track, similar, versions, inLibrary, albums)

class TrackRowsTest {
    @Test fun theTrackItselfAndRepeatsAreNeitherSimilarNorVersions() {
        val other = track("sp2")
        val found = listOf(shown, track("sp1"), other, other)
        assertEquals(TrackRows(similar = listOf(other), versions = listOf(other)), rowsOf(similar = found, versions = found))
    }

    @Test fun aVersionTheLibraryHasIsTheLibrarysItem() {
        val live = track("2", "library", spotifyId = "sp2")
        assertEquals(listOf(live), rowsOf(versions = listOf(track("sp2"), live), inLibrary = listOf(live)).versions)
        assertEquals(emptyList(), rowsOf(versions = listOf(track("sp1")), inLibrary = listOf(shown)).versions)
    }

    @Test fun itsOwnAlbumIsNotAmongTheAlbums() {
        val single = album("sp-a2")
        assertEquals(listOf(single), rowsOf(albums = listOf(album("a1", "library"), single, single)).albums)
        val fromSpotify = track("sp1").copy(album = album("sp-a1"))
        assertEquals(listOf(single), rowsOf(fromSpotify, albums = listOf(album("a1", "library", spotifyId = "sp-a1"), single)).albums)
        assertEquals(listOf(single), rowsOf(shown.copy(album = null), albums = listOf(single, single)).albums)
    }

    @Test fun aVersionNamesItselfAndItsAlbum() {
        assertEquals("Live · Weather for Two", trackVersionLine(shown.copy(version = "Live")))
        assertEquals("Weather for Two", trackVersionLine(shown))
        assertEquals("", trackVersionLine(shown.copy(album = null)))
    }
}
