package com.skullpluggery.casaamp.ui.tv.nav

import androidx.navigation3.runtime.NavKey
import com.skullpluggery.casaamp.core.model.MediaType
import kotlin.test.Test
import kotlin.test.assertEquals

class BackStackTest {
    private val home = Destination.Home
    private val nowPlaying = Destination.NowPlaying
    private val album = Destination.Item(MediaType.ALBUM, "3", "library", "Quiet Hours", "library://album/3", artProxyId = "abc")
    private val artist = Destination.Item(MediaType.ARTIST, "3", "library", "The Example Band", "library://artist/3", artProxyId = null)

    private fun after(vararg opened: Destination): List<NavKey> = opened.fold(listOf<NavKey>(home)) { stack, next -> stack.opening(next) }

    @Test fun aSectionStandsOnHome() {
        assertEquals(listOf<NavKey>(home, Destination.Library), after(Destination.Search, album, Destination.Library))
        assertEquals(listOf<NavKey>(home, Destination.Stats), after(Destination.Library, album, Destination.Stats))
        assertEquals(listOf<NavKey>(home), after(Destination.Library, album, home))
    }

    @Test fun aFullRowStandsOnHomeAndAnAlbumOnIt() {
        val row = Destination.Row("recently_added_albums", "recommendations", "Recently added albums")
        assertEquals(listOf(home, row, album), after(row, album))
    }

    @Test fun aPageOpenedFromNowPlayingGoesBackToIt() =
        assertEquals(listOf(home, Destination.Library, nowPlaying, artist), after(Destination.Library, nowPlaying, artist))

    @Test fun settingsOpenedFromNowPlayingGoBackToIt() {
        assertEquals(listOf(home, album, nowPlaying, Destination.Settings), after(album, nowPlaying).openingOver(Destination.Settings))
        assertEquals(listOf(home, nowPlaying, Destination.Settings), after(Destination.Settings, nowPlaying).openingOver(Destination.Settings))
    }

    @Test fun nowPlayingStandsInItOnce() =
        assertEquals(listOf(home, artist, nowPlaying), after(nowPlaying, artist, nowPlaying))

    @Test fun playingAnAlbumAndOpeningItFromNowPlayingNeverPilesUp() {
        val laps = after(album, nowPlaying, album, nowPlaying, album, nowPlaying)
        assertEquals(listOf(home, album, nowPlaying), laps)
        assertEquals(listOf(home, nowPlaying, album), laps.opening(album))
    }

    @Test fun aPageIsTheSameWhateverArtworkItWasOpenedWith() {
        val fromQueue = album.copy(name = "Quiet Hours (Deluxe)", artProxyId = null)
        assertEquals(listOf(home, nowPlaying, album), after(album, nowPlaying, fromQueue))
        assertEquals(listOf(home, album), after(album, fromQueue))
    }

    @Test fun anAlbumAndAnArtistWithOneIdAreTwoPages() =
        assertEquals(listOf(home, album, artist), after(album, artist))

    @Test fun pagesThatLeadToEachOtherStandInItOnce() =
        assertEquals(listOf(home, artist, album), after(album, artist, album))
}
