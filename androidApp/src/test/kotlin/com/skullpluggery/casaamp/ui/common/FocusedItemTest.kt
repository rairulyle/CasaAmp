package com.skullpluggery.casaamp.ui.common

import com.skullpluggery.casaamp.core.api.NotConnectedException
import com.skullpluggery.casaamp.core.audio.FormatParts
import com.skullpluggery.casaamp.core.audio.QualityLine
import com.skullpluggery.casaamp.core.audio.QualityTier
import com.skullpluggery.casaamp.core.image.ArtSize
import com.skullpluggery.casaamp.core.model.MediaImage
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType
import com.skullpluggery.casaamp.core.providers.ProviderSource
import com.skullpluggery.casaamp.ui.tv.nav.Destination
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

private fun image(path: String) = MediaImage(type = "thumb", path = path, provider = "library", remotelyAccessible = true)

private fun item(type: MediaType, name: String, art: String? = name, artists: String = "", year: Int? = null, owner: String = "") = MediaItem(
    itemId = name,
    provider = "library",
    name = name,
    uri = "library://${type.name.lowercase()}/$name",
    mediaType = type,
    image = art?.let(::image),
    artists = if (artists.isEmpty()) emptyList() else listOf(MediaItem(itemId = artists, name = artists)),
    year = year,
    owner = owner,
)

private val artUrl = { image: MediaImage, size: ArtSize -> "${image.path}@${size.px}" }

private val playingHero = Hero(name = "Now", details = HeroDetails(null, listOf("Band")), largeArt = "now@1024", smallArt = "now@80")

@OptIn(ExperimentalCoroutinesApi::class)
class FocusedItemTest {
    private val asked = mutableListOf<String>()
    private var firstTrackArt: suspend (MediaItem) -> MediaImage? = { null }

    private fun TestScope.holder() = FocusedItem(backgroundScope, artUrl, { playlist ->
        asked += playlist.name
        firstTrackArt(playlist)
    })

    private fun TestScope.settle() {
        advanceTimeBy(HERO_SETTLE.inWholeMilliseconds + 1)
        runCurrent()
    }

    private fun FocusedItem.shownAfterReady(): Hero? {
        target.value?.let {
            ready(it.largeArt)
            coloursReady(it.smallArt)
        }
        return shown.value
    }

    @Test fun becomesTheHeroAfterTheSettleDelay() = runTest {
        val hero = holder()
        hero.focused(item(MediaType.ALBUM, "Quiet Hours"))
        advanceTimeBy(HERO_SETTLE.inWholeMilliseconds - 1)
        assertNull(hero.target.value)
        settle()
        assertEquals("Quiet Hours@1024", hero.target.value?.largeArt)
        assertEquals("Quiet Hours@80", hero.target.value?.smallArt)
        assertEquals("Quiet Hours", hero.shownAfterReady()?.name)
    }

    @Test fun theHeroCarriesTheFocusedItemsListedQuality() = runTest {
        val line = QualityLine(QualityTier.LOSSLESS, FormatParts("FLAC", lossless = true, bitDepth = 16, sampleRate = 44100), ProviderSource("Dev Files", null))
        val hero = FocusedItem(backgroundScope, artUrl, { null }, quality = { if (it.mediaType == MediaType.ALBUM) line else null })
        hero.focused(item(MediaType.ALBUM, "Quiet Hours"))
        settle()
        assertEquals(line, hero.target.value?.quality)
        hero.focused(item(MediaType.ARTIST, "The Example Band"))
        settle()
        assertNull(hero.target.value?.quality)
    }

    @Test fun fastMovementLoadsNothing() = runTest {
        val hero = holder()
        listOf("A", "B", "C", "D").forEach {
            hero.focused(item(MediaType.ALBUM, it))
            advanceTimeBy(HERO_SETTLE.inWholeMilliseconds / 2)
            assertNull(hero.target.value)
        }
        settle()
        assertEquals("D", hero.target.value?.name)
    }

    @Test fun keepsThePreviousHeroUntilTheNextIsReady() = runTest {
        val hero = holder()
        hero.focused(item(MediaType.ALBUM, "A"))
        settle()
        hero.shownAfterReady()
        hero.focused(item(MediaType.ALBUM, "B"))
        settle()
        assertEquals("B", hero.target.value?.name)
        assertEquals("A", hero.shown.value?.name)
        hero.ready("A@1024")
        hero.coloursReady("A@80")
        assertEquals("A", hero.shown.value?.name)
        hero.ready("elsewhere@1024")
        assertEquals("A", hero.shown.value?.name)
        assertEquals("B", hero.shownAfterReady()?.name)
    }

    @Test fun focusOnTheBarFallsBackToThePlayingTrack() = runTest {
        val hero = holder()
        hero.playing(playingHero)
        val album = item(MediaType.ALBUM, "A")
        hero.focused(album)
        settle()
        assertEquals("A", hero.target.value?.name)
        hero.unfocused(album)
        settle()
        assertEquals(playingHero, hero.target.value)
        hero.playing(null)
        assertNull(hero.target.value)
        assertNull(hero.shown.value)
    }

    @Test fun aCardWithoutArtworkKeepsThePreviousHero() = runTest {
        val hero = holder()
        hero.focused(item(MediaType.ALBUM, "A"))
        settle()
        hero.focused(item(MediaType.ARTIST, "No Face", art = null))
        settle()
        assertEquals("A", hero.target.value?.name)
    }

    @Test fun detailsLineUsesOnlyFieldsPresent() {
        assertEquals(HeroDetails(MediaType.ALBUM, listOf("The Example Band", "1984")), heroDetails(item(MediaType.ALBUM, "A", artists = "The Example Band", year = 1984)))
        assertEquals(HeroDetails(MediaType.ALBUM, emptyList()), heroDetails(item(MediaType.ALBUM, "A")))
        assertEquals(HeroDetails(MediaType.PLAYLIST, listOf("dev")), heroDetails(item(MediaType.PLAYLIST, "P", owner = "dev")))
        assertEquals(HeroDetails(MediaType.ARTIST, emptyList()), heroDetails(item(MediaType.ARTIST, "The Example Band", artists = "ignored")))
        assertEquals(HeroDetails(MediaType.RADIO, emptyList()), heroDetails(item(MediaType.RADIO, "Harbour FM")))
        assertEquals(HeroDetails(MediaType.TRACK, listOf("The Example Band")), heroDetails(item(MediaType.TRACK, "Song", artists = "The Example Band")))
    }

    @Test fun aPlaylistWithoutArtworkUsesItsFirstTracksAlbumArt() = runTest {
        firstTrackArt = { image("first-album") }
        val hero = holder()
        hero.focused(item(MediaType.PLAYLIST, "Mix", art = null, owner = "dev"))
        settle()
        assertEquals("first-album@1024", hero.target.value?.largeArt)
        assertEquals("Mix", hero.target.value?.name)
        assertEquals(listOf("Mix"), asked)
    }

    @Test fun aPlaylistWithItsOwnArtworkAsksNothing() = runTest {
        val hero = holder()
        hero.focused(item(MediaType.PLAYLIST, "Mix"))
        settle()
        assertEquals("Mix@1024", hero.target.value?.largeArt)
        assertEquals(emptyList(), asked)
    }

    @Test fun thePlaylistFallbackIsAskedOncePerPlaylist() = runTest {
        firstTrackArt = { image("first-album") }
        val hero = holder()
        val mix = item(MediaType.PLAYLIST, "Mix", art = null)
        val empty = item(MediaType.PLAYLIST, "Empty", art = null)
        repeat(2) {
            hero.focused(mix)
            settle()
            hero.focused(empty)
            settle()
        }
        assertEquals(listOf("Mix", "Empty"), asked)
    }

    @Test fun thePlaylistFallbackIsNotAskedWhileFocusKeepsMoving() = runTest {
        val hero = holder()
        listOf("P1", "P2", "P3").forEach {
            hero.focused(item(MediaType.PLAYLIST, it, art = null))
            advanceTimeBy(HERO_SETTLE.inWholeMilliseconds / 2)
        }
        assertEquals(emptyList(), asked)
        val answer = CompletableDeferred<MediaImage?>()
        firstTrackArt = { answer.await() }
        settle()
        assertEquals(listOf("P3"), asked)
        hero.focused(item(MediaType.ALBUM, "A"))
        answer.complete(image("late"))
        settle()
        assertEquals("A", hero.target.value?.name)
    }

    @Test fun aPlaylistWithNoArtworkAnywhereKeepsThePreviousHero() = runTest {
        val hero = holder()
        hero.focused(item(MediaType.ALBUM, "A"))
        settle()
        hero.focused(item(MediaType.PLAYLIST, "Bare", art = null))
        settle()
        assertEquals("A", hero.target.value?.name)
        firstTrackArt = { error("the server failed") }
        hero.focused(item(MediaType.PLAYLIST, "Broken", art = null))
        settle()
        assertEquals("A", hero.target.value?.name)
    }

    @Test fun theThemeFollowsTheHeroOnlyOnHomeAndLibrary() = runTest {
        val hero = holder()
        hero.focused(item(MediaType.ALBUM, "A"))
        settle()
        val shown = hero.shownAfterReady()
        assertEquals("A@80", artworkInView(Destination.Home, shown, playing = "now@80"))
        assertEquals("A@80", artworkInView(Destination.Library, shown, playing = "now@80"))
        listOf(Destination.Search, Destination.Settings, Destination.NowPlaying, null).forEach {
            assertEquals("now@80", artworkInView(it, shown, playing = "now@80"))
        }
        assertEquals("now@80", artworkInView(Destination.Home, null, playing = "now@80"))
    }

    @Test fun theNameAndColoursWaitForBothTheImageAndThePalette() = runTest {
        val hero = holder()
        hero.focused(item(MediaType.ALBUM, "A"))
        settle()
        hero.ready("A@1024")
        assertNull(hero.shown.value)
        hero.coloursReady("B@80")
        assertNull(hero.shown.value)
        hero.coloursReady("A@80")
        assertEquals("A", hero.shown.value?.name)
    }

    @Test fun aSlowPaletteHoldsTheHeroOnlyBriefly() = runTest {
        val hero = holder()
        hero.focused(item(MediaType.ALBUM, "A"))
        settle()
        hero.ready("A@1024")
        advanceTimeBy(COLOURS_WAIT.inWholeMilliseconds - 1)
        assertNull(hero.shown.value)
        advanceTimeBy(2)
        runCurrent()
        assertEquals("A", hero.shown.value?.name)
    }

    @Test fun aPlaylistsFallbackIsItsFirstTracksAlbumImageBeforeTheTracksOwn() {
        val album = MediaItem(itemId = "al", name = "Album", mediaType = MediaType.ALBUM, image = image("album-art"))
        val bare = MediaItem(itemId = "t0", name = "Bare", mediaType = MediaType.TRACK)
        val track = MediaItem(itemId = "t1", name = "Song", mediaType = MediaType.TRACK, image = image("track-art"), album = album)
        assertEquals("album-art", playlistArtOf(listOf(bare, track))?.path)
        assertEquals("track-art", playlistArtOf(listOf(track.copy(album = null)))?.path)
        assertNull(playlistArtOf(listOf(bare)))
    }

    @Test fun aFailedPlaylistFetchIsAskedAgainLater() = runTest {
        var fails = true
        firstTrackArt = { if (fails) throw NotConnectedException() else image("late-art") }
        val hero = holder()
        val mix = item(MediaType.PLAYLIST, "Mix", art = null)
        hero.focused(mix)
        settle()
        assertNull(hero.target.value)
        fails = false
        hero.focused(item(MediaType.ALBUM, "A"))
        settle()
        hero.focused(mix)
        settle()
        assertEquals("late-art@1024", hero.target.value?.largeArt)
        assertEquals(listOf("Mix", "Mix"), asked)
    }

    @Test fun aHeroWhoseWaitWasCutShortByTheNextIsNeverShown() = runTest {
        val hero = holder()
        hero.focused(item(MediaType.ALBUM, "A"))
        settle()
        hero.shownAfterReady()
        hero.focused(item(MediaType.ALBUM, "B"))
        settle()
        hero.ready("B@1024")
        hero.focused(item(MediaType.ALBUM, "C"))
        settle()
        advanceTimeBy(COLOURS_WAIT.inWholeMilliseconds * 2)
        runCurrent()
        assertEquals("A", hero.shown.value?.name)
    }

    @Test fun afterSigningOutNothingLoadedInTheLastSessionCounts() = runTest {
        val hero = holder()
        hero.playing(playingHero)
        val album = item(MediaType.ALBUM, "A")
        hero.focused(album)
        settle()
        assertEquals("A", hero.shownAfterReady()?.name)
        hero.forget()
        hero.focused(album)
        settle()
        hero.coloursReady("A@80")
        assertNull(hero.shown.value)
        hero.unfocused(album)
        settle()
        assertNull(hero.target.value)
    }
}
