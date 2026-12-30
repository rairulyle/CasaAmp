package com.skullpluggery.casaamp.core.playback

import com.skullpluggery.casaamp.core.model.MediaImage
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
    private val artist = item("The Example Band", MediaType.ARTIST)
    private val played = HeroShelf("Recently played", listOf(album, radio))
    private val artists = HeroShelf("Random artists", listOf(artist))
    private val shelves = listOf(played, artists)

    private fun item(name: String, type: MediaType = MediaType.ALBUM, art: Boolean = true) = MediaItem(
        itemId = name,
        provider = "library",
        name = name,
        uri = "library://$name",
        mediaType = type,
        image = if (art) MediaImage(type = "thumb", path = "$name.jpg") else null,
    )

    private fun shelf(name: String, size: Int) = HeroShelf(name, List(size) { item("$name $it") })

    @Test fun theShortLineLeavesOutTheAlbumUnlessThatIsAllThereIs() {
        assertEquals("The Example Band", track().shortSubtitle)
        assertEquals("Quiet Hours", track(artist = "").shortSubtitle)
        assertEquals("", track(artist = "", album = "").shortSubtitle)
    }

    private fun track(isPlaying: Boolean = true, title: String = "Northern Lights", artist: String = "The Example Band", album: String = "Quiet Hours") = NowPlaying(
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

    private fun pagesOf(nowPlaying: NowPlaying?, shelves: List<HeroShelf>?, asked: AskedMusic? = null) = homeHeroOf(nowPlaying, shelves, asked)?.pages.orEmpty()
    private fun namesOf(nowPlaying: NowPlaying?, shelves: List<HeroShelf>?) = pagesOf(nowPlaying, shelves).filterIsInstance<HeroPage.Suggestion>().map { it.item.name }

    @Test fun whatPlaysOrIsPausedComesFirst() = listOf(true, false).forEach { playing ->
        assertEquals(HeroPage.Track("Northern Lights", "The Example Band", isPlaying = playing), pagesOf(track(playing), shelves).first())
        assertEquals(1, pagesOf(track(playing), shelves).count { it is HeroPage.Track })
    }

    @Test fun theTrackDoesNotWaitForTheShelves() = listOf(null, emptyList<HeroShelf>()).forEach {
        assertIs<HeroPage.Track>(pagesOf(track(), it).single())
    }

    @Test fun withoutAnArtistTheNextBestDetailStandsInItsPlace() {
        assertEquals("Quiet Hours", assertIs<HeroPage.Track>(pagesOf(track(artist = ""), shelves).first()).byline)
        assertEquals("", assertIs<HeroPage.Track>(pagesOf(track(artist = "", album = ""), shelves).first()).byline)
    }

    @Test fun whileNothingPlaysTheFirstSuggestionComesFirstUnderItsShelfsName() = listOf(null, track(isPlaying = false, title = "")).forEach { nothing ->
        assertEquals(HeroPage.Suggestion("Recently played", album), pagesOf(nothing, shelves).first())
    }

    @Test fun theShelvesTakeTurns() {
        assertEquals(listOf("a 0", "b 0", "a 1", "b 1", "a 2"), namesOf(null, listOf(shelf("a", 9), shelf("b", 9))))
        assertEquals(listOf("a 0", "b 0", "a 1", "a 2", "a 3"), namesOf(null, listOf(shelf("a", 9), shelf("b", 1))))
        assertEquals(List(5) { "$it 0" }, namesOf(null, List(8) { shelf("$it", 9) }))
    }

    @Test fun thereAreAsManyAsTheShelvesHaveAndNoMoreThanAHandful() {
        assertEquals(listOf(album, artist, radio).map { it.name }, namesOf(null, shelves))
        assertEquals(HERO_SUGGESTIONS + 1, pagesOf(track(), List(9) { shelf("$it", 9) }).size)
    }

    @Test fun anItemOnTwoShelvesStandsThereOnce() =
        assertEquals(listOf("Quiet Hours", "Quillfield FM"), namesOf(null, listOf(played, HeroShelf("Recently added", listOf(album)))))

    @Test fun whatPlaysIsNotSuggestedAsWell() {
        assertEquals(listOf(album.name, artist.name), namesOf(track().copy(playingItem = radio), shelves))
        assertEquals(listOf(radio.name, artist.name), namesOf(track().copy(albumPage = album), shelves))
        assertEquals(listOf(album.name, radio.name), namesOf(track().copy(playingFrom = PlayingFrom(artist.name, endless = false, page = artist)), shelves))
    }

    @Test fun aFolderIsNoSuggestion() =
        assertEquals(listOf(album.name), namesOf(null, listOf(HeroShelf("Folders", listOf(item("Music", MediaType.FOLDER), album)))))

    @Test fun whatHasNoArtworkStandsThereOnlyWhereNothingHasAny() {
        val bare = item("Bare", art = false)
        assertEquals(listOf(album.name), namesOf(null, listOf(HeroShelf("Recently played", listOf(bare, album)))))
        assertEquals(listOf(bare.name), namesOf(null, listOf(HeroShelf("Recently played", listOf(bare)))))
        assertEquals(HomeHero(), homeHeroOf(null, listOf(HeroShelf("Recently played", listOf(bare)), HeroShelf("Random artists", null))))
    }

    @Test fun pagesAreOnlyAddedBehindTheOthersAsShelvesArrive() {
        val all = List(4) { shelf("$it", 3) }
        val arrivals = (0..15).map { arrived -> all.mapIndexed { i, shelf -> shelf.takeIf { arrived and (1 shl i) != 0 } ?: shelf.copy(items = null) } }
        val complete = namesOf(null, all)
        arrivals.map { namesOf(null, it) }.forEach { assertEquals(complete.take(it.size), it) }
        assertEquals(HomeHero(), homeHeroOf(null, arrivals[14]))
    }

    @Test fun theFirstPageIsWaitedFor() {
        assertEquals(HomeHero(), homeHeroOf(null, null))
        assertEquals(HomeHero(), homeHeroOf(null, listOf(played.copy(items = null), artists)))
    }

    @Test fun anEmptyShelfIsPassedOver() =
        assertEquals(HeroPage.Suggestion("Random artists", artist), pagesOf(null, listOf(played.copy(items = emptyList()), artists)).single())

    @Test fun nothingPlayingAndNothingInTheLibraryLeavesNoHero() {
        assertNull(homeHeroOf(null, emptyList()))
        assertNull(homeHeroOf(null, listOf(played.copy(items = emptyList()))))
    }

    @Test fun onlyTheSuggestionThatWasPressedSaysThatItIsStarting() {
        val asked = AskedMusic.Media(listOf(artist.uri), PlayOption.REPLACE)
        assertEquals(listOf(false, true, false), pagesOf(null, shelves, asked).map { it.showsStarting })
        assertFalse(pagesOf(null, shelves, asked.copy(uris = listOf("library://album/999"))).any { it.showsStarting })
    }

    @Test fun theFirstPageStaysTheFirstWhenMusicStartsOrEnds() {
        val silent = pagesOf(null, shelves)
        val playing = pagesOf(track(), shelves)
        assertEquals(0, heroPageAfter(silent, playing, current = 0))
        assertEquals(0, heroPageAfter(playing, silent, current = 0))
    }

    @Test fun aSuggestionInViewIsFollowedToItsNewPlace() {
        val silent = pagesOf(null, shelves)
        val playing = pagesOf(track(), shelves)
        assertEquals(2, heroPageAfter(silent, playing, current = 1))
        assertEquals(1, heroPageAfter(playing, silent, current = 2))
        assertEquals(2, heroPageAfter(playing, playing, current = 2))
    }

    @Test fun aSuggestionThatPlaysNowGivesWayToWhatPlays() {
        val before = pagesOf(track(), shelves)
        val after = pagesOf(track().copy(playingItem = radio), shelves)
        assertEquals(radio, assertIs<HeroPage.Suggestion>(before[3]).item)
        assertEquals(0, heroPageAfter(before, after, current = 3))
        assertEquals(0, heroPageAfter(emptyList(), after, current = 3))
    }

    @Test fun theCompactPlayerIsAwayWhileHomesHeroShowsTheSameTrack() = listOf(true, false).forEach { playing ->
        assertFalse(compactPlayerShown(onHome = true, homeHeroOf(track(playing), shelves), page = 0, heroInView = true))
    }

    @Test fun theCompactPlayerIsThereOnceTheHeroIsOnAnotherPageOrOutOfView() {
        val hero = homeHeroOf(track(), shelves)
        assertTrue(compactPlayerShown(onHome = true, hero, page = 1, heroInView = true))
        assertTrue(compactPlayerShown(onHome = true, hero, page = 0, heroInView = false))
    }

    @Test fun aHeroWithoutTheTrackLeavesTheCompactPlayerAlone() = listOf(homeHeroOf(null, shelves), HomeHero(), null).forEach {
        assertTrue(compactPlayerShown(onHome = true, it, page = 0, heroInView = true), "$it")
    }

    @Test fun theCompactPlayerStaysOnEveryOtherPage() =
        assertTrue(compactPlayerShown(onHome = false, homeHeroOf(track(), shelves), page = 0, heroInView = true))
}
