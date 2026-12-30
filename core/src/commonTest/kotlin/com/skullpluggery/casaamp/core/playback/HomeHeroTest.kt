package com.skullpluggery.casaamp.core.playback

import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType
import com.skullpluggery.casaamp.core.model.PlayOption
import com.skullpluggery.casaamp.core.model.RepeatMode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class HomeHeroTest {
    private val album = item("Quiet Hours", MediaType.ALBUM)
    private val radio = item("Quillfield FM", MediaType.RADIO)
    private val shelves = listOf(HeroShelf("Recently played", listOf(album, radio)), HeroShelf("Random artists", listOf(radio)))

    private fun item(name: String, type: MediaType) =
        MediaItem(itemId = name, provider = "library", name = name, uri = "library://$name", mediaType = type)

    private fun track(isPlaying: Boolean, title: String = "Northern Lights", artist: String = "The Example Band", album: String = "Quiet Hours") = NowPlaying(
        speakerId = "living",
        speakerName = "Living Room",
        speakerAvailable = true,
        queueId = "living",
        shuffle = false,
        repeat = RepeatMode.OFF,
        queueItemCount = 1,
        title = title,
        artist = artist,
        album = album,
        baseUrl = "https://music.example.com",
        image = null,
        imageUrl = null,
        duration = 212,
        isPlaying = isPlaying,
        canSeek = true,
        hasQueue = true,
        trackRef = null,
        artistPage = null,
        albumPage = null,
    )

    @Test fun theTrackStandsThereWhileItPlaysAndWhileItIsPaused() {
        assertEquals(HomeHero.Track("Northern Lights", "The Example Band", isPlaying = true), homeHeroOf(track(isPlaying = true), shelves))
        assertEquals(HomeHero.Track("Northern Lights", "The Example Band", isPlaying = false), homeHeroOf(track(isPlaying = false), shelves))
    }

    @Test fun theTrackDoesNotWaitForTheShelves() {
        assertIs<HomeHero.Track>(homeHeroOf(track(isPlaying = true), null))
        assertIs<HomeHero.Track>(homeHeroOf(track(isPlaying = true), emptyList()))
    }

    @Test fun withoutAnArtistTheNextBestDetailStandsInItsPlace() {
        assertEquals("Quiet Hours", assertIs<HomeHero.Track>(homeHeroOf(track(isPlaying = true, artist = ""), shelves)).byline)
        assertEquals("", assertIs<HomeHero.Track>(homeHeroOf(track(isPlaying = true, artist = "", album = ""), shelves)).byline)
    }

    @Test fun whileNothingPlaysTheFirstItemOfTheFirstShelfStandsUnderThatShelfsName() {
        listOf(null, track(isPlaying = false, title = "")).forEach { nothing ->
            assertEquals(HomeHero.Suggestion("Recently played", album), homeHeroOf(nothing, shelves))
        }
    }

    @Test fun theFirstShelfIsWaitedForSoTheHeroDoesNotChangeAsShelvesArrive() {
        assertEquals(HomeHero.Awaited, homeHeroOf(null, null))
        assertEquals(HomeHero.Awaited, homeHeroOf(null, listOf(HeroShelf("Recently played", null)) + shelves.drop(1)))
        assertIs<HomeHero.Suggestion>(homeHeroOf(null, shelves.take(1) + HeroShelf("Random artists", null)))
    }

    @Test fun anEmptyShelfIsPassedOver() {
        assertEquals(HomeHero.Suggestion("Random artists", radio), homeHeroOf(null, listOf(HeroShelf("Recently played", emptyList())) + shelves.drop(1)))
    }

    @Test fun nothingPlayingAndNothingInTheLibraryLeavesNoHero() {
        assertNull(homeHeroOf(null, emptyList()))
        assertNull(homeHeroOf(null, listOf(HeroShelf("Recently played", emptyList()))))
    }

    private val heroes = listOf(homeHeroOf(track(isPlaying = true), shelves), homeHeroOf(track(isPlaying = false), shelves), homeHeroOf(null, shelves), HomeHero.Awaited, null)

    @Test fun theCompactPlayerIsAwayWhileHomesHeroShowsTheSameTrack() {
        listOf(true, false).forEach { playing ->
            assertFalse(compactPlayerShown(atBottom = true, onHome = true, homeHeroOf(track(playing), shelves), heroInView = true))
        }
    }

    @Test fun theCompactPlayerIsThereOnceTheHeroIsOutOfView() =
        heroes.forEach { assertTrue(compactPlayerShown(atBottom = true, onHome = true, it, heroInView = false), "$it") }

    @Test fun aHeroWithoutTheTrackLeavesTheCompactPlayerAlone() =
        heroes.filterNot { it is HomeHero.Track }.forEach { assertTrue(compactPlayerShown(atBottom = true, onHome = true, it, heroInView = true), "$it") }

    @Test fun theCompactPlayerStaysOnEveryOtherPageAndInTheBarAtTheTop() = heroes.forEach {
        assertTrue(compactPlayerShown(atBottom = true, onHome = false, it, heroInView = true), "$it")
        assertTrue(compactPlayerShown(atBottom = false, onHome = true, it, heroInView = true), "$it")
    }

    @Test
    fun theSuggestionThatWasPressedSaysThatItIsStarting() {
        val shelves = listOf(HeroShelf("Recently played", listOf(album)))
        val asked = AskedMusic.Media(listOf(album.uri), PlayOption.REPLACE)
        assertEquals(HomeHero.Suggestion("Recently played", album, showsStarting = true), homeHeroOf(null, shelves, asked))
        assertEquals(HomeHero.Suggestion("Recently played", album), homeHeroOf(null, shelves, asked.copy(uris = listOf("library://album/999"))))
    }
}
