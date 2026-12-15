package com.skullpluggery.casaamp.ui.common

import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType
import kotlin.test.Test
import kotlin.test.assertEquals

private fun tracks(vararg seconds: Int) = seconds.mapIndexed { i, s -> MediaItem(itemId = "t$i", mediaType = MediaType.TRACK, duration = s) }

private val tracksLabel = { n: Int -> if (n == 1) "1 track" else "$n tracks" }
private val albumsLabel = { n: Int -> if (n == 1) "1 album" else "$n albums" }

private val album = MediaItem(
    itemId = "al1",
    name = "Quiet Hours",
    mediaType = MediaType.ALBUM,
    artists = listOf(MediaItem(itemId = "ar1", name = "The Example Band"), MediaItem(itemId = "ar2", name = "Guest")),
    year = 1983,
)

class MetaLineTest {
    @Test
    fun albumShowsArtistsYearTrackCountAndTotalTime() =
        assertEquals("The Example Band, Guest · 1983 · 3 tracks · 5:12", albumMetaLine(album, tracks(100, 112, 100), tracksLabel))

    @Test
    fun albumLeavesOutWhatIsMissing() {
        assertEquals("The Example Band, Guest · 1983", albumMetaLine(album, null, tracksLabel))
        assertEquals("1 track · 0:40", albumMetaLine(album.copy(artists = emptyList(), year = null), tracks(40), tracksLabel))
        assertEquals("1983 · 2 tracks", albumMetaLine(album.copy(artists = emptyList()), tracks(0, 0), tracksLabel))
        assertEquals("", albumMetaLine(album.copy(artists = emptyList(), year = null), emptyList(), tracksLabel))
    }

    @Test
    fun playlistShowsTrackCountAndTotalTime() {
        assertEquals("1300 tracks · 10:50:00", playlistMetaLine(tracks(*IntArray(1300) { 30 }), tracksLabel))
        assertEquals("", playlistMetaLine(null, tracksLabel))
    }

    @Test
    fun artistShowsAlbumCount() {
        assertEquals("2 albums", artistMetaLine(listOf(album, album.copy(itemId = "al2")), albumsLabel))
        assertEquals("1 album", artistMetaLine(listOf(album), albumsLabel))
        assertEquals("", artistMetaLine(emptyList(), albumsLabel))
        assertEquals("", artistMetaLine(null, albumsLabel))
    }
}
