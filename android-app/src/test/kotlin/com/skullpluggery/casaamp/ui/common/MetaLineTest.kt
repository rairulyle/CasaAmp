package com.skullpluggery.casaamp.ui.common

import com.skullpluggery.casaamp.core.library.Listened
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
    fun anEpisodeSaysHowFarItWasListenedTo() {
        fun line(listened: Listened?, new: String = "New") = listenedLine(listened, played = "Played", stoppedAt = { "Stopped at $it" }, playingAt = { "Playing at $it" }, new = new)
        assertEquals("New", line(Listened.New))
        assertEquals("Stopped at 1:05:05", line(Listened.Partly(3_905)))
        assertEquals("Playing at 1:17", line(Listened.Playing(77)))
        assertEquals("Played", line(Listened.Played))
        assertEquals("", line(Listened.New, new = ""))
    }

    @Test
    fun aTrackShowsItsVersionAndItsTime() {
        val track = tracks(212).single()
        assertEquals("3:32", trackMetaLine(track))
        assertEquals("Live · 3:32", trackMetaLine(track.copy(version = "Live")))
        assertEquals("", trackMetaLine(track.copy(duration = 0)))
    }

    @Test
    fun albumShowsYearTrackCountAndTotalTime() =
        assertEquals("1983 · 3 tracks · 5:12", albumMetaLine(album, tracks(100, 112, 100), tracksLabel))

    @Test
    fun albumLeavesOutWhatIsMissing() {
        assertEquals("1983", albumMetaLine(album, null, tracksLabel))
        assertEquals("1 track · 0:40", albumMetaLine(album.copy(year = null), tracks(40), tracksLabel))
        assertEquals("1983 · 2 tracks", albumMetaLine(album, tracks(0, 0), tracksLabel))
        assertEquals("", albumMetaLine(album.copy(year = null), emptyList(), tracksLabel))
    }

    @Test
    fun playlistShowsTrackCountAndTotalTime() {
        assertEquals("1300 tracks · 10:50:00", playlistMetaLine(tracks(*IntArray(1300) { 30 }), tracksLabel))
        assertEquals("", playlistMetaLine(null, tracksLabel))
    }

    @Test
    fun artistShowsAlbumCount() {
        assertEquals("2 albums", countMetaLine(listOf(album, album.copy(itemId = "al2")), albumsLabel))
        assertEquals("1 album", countMetaLine(listOf(album), albumsLabel))
        assertEquals("", countMetaLine(emptyList(), albumsLabel))
        assertEquals("", countMetaLine(null, albumsLabel))
    }
}
