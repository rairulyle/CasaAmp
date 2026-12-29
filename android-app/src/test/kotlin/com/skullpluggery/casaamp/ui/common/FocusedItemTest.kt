package com.skullpluggery.casaamp.ui.common

import com.skullpluggery.casaamp.R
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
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

private val line = QualityLine(QualityTier.LOSSLESS, FormatParts("FLAC", lossless = true, bitDepth = 16, sampleRate = 44100), ProviderSource("Dev Files", null))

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

    private fun FocusedItem.focused(item: MediaItem) = focused(item, owner = item)

    private fun FocusedItem.opened(item: MediaItem) = opened(item.uri, item)

    private fun FocusedItem.shownAfterReady(): Hero? {
        target.value?.let {
            ready(it.largeArt!!)
            coloursReady(it.smallArt!!)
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
        val hero = FocusedItem(backgroundScope, artUrl, { null }, quality = { line })
        hero.focused(item(MediaType.ALBUM, "Quiet Hours"))
        settle()
        assertEquals(line, hero.target.value?.quality)
        hero.focused(item(MediaType.ARTIST, "The Example Band"))
        settle()
        assertNull(hero.target.value?.quality)
    }

    @Test fun theHeroLeavesOutTheQualityARowAlreadyShows() = runTest {
        val hero = FocusedItem(backgroundScope, artUrl, { null }, quality = { line })
        val track = item(MediaType.TRACK, "Song")
        hero.focused(track, owner = "row", showsQuality = true)
        settle()
        assertEquals("Song", hero.target.value?.name)
        assertNull(hero.target.value?.quality)
        hero.focused(track, owner = "card")
        settle()
        assertEquals(line, hero.target.value?.quality)
    }

    @Test fun aQualityFoundLateJoinsTheHeroAndChangesNothingElse() = runTest {
        val found = CompletableDeferred<QualityLine?>()
        val hero = FocusedItem(backgroundScope, artUrl, { null }, betterQuality = { flow { emit(found.await()) } })
        hero.focused(item(MediaType.ALBUM, "Quiet Hours"))
        settle()
        val before = hero.shownAfterReady()!!
        assertNull(before.quality)
        found.complete(line)
        runCurrent()
        assertEquals(before.copy(quality = line), hero.shown.value)
        assertEquals(hero.shown.value, hero.target.value)
    }

    @Test fun theHeroFollowsAQualityThatChangesWhileItShows() = runTest {
        val quality = MutableStateFlow<QualityLine?>(line)
        val hero = FocusedItem(backgroundScope, artUrl, { null }, quality = { quality.value }, betterQuality = { quality })
        hero.focused(item(MediaType.TRACK, "Song"))
        settle()
        assertEquals(line, hero.shownAfterReady()?.quality)
        quality.value = line.copy(source = null)
        runCurrent()
        assertEquals(line.copy(source = null), hero.shown.value?.quality)
    }

    @Test fun theListedQualityShowsUntilABetterOneIsFound() = runTest {
        val found = CompletableDeferred<QualityLine?>()
        val listed = line.copy(source = null)
        val hero = FocusedItem(backgroundScope, artUrl, { null }, quality = { listed }, betterQuality = { flow { emit(found.await()) } })
        hero.focused(item(MediaType.ALBUM, "Quiet Hours"))
        settle()
        val before = hero.shownAfterReady()!!
        assertEquals(listed, before.quality)
        found.complete(line)
        runCurrent()
        assertEquals(before.copy(quality = line), hero.shown.value)
    }

    @Test fun aQualityFoundBeforeTheColoursDoesNotHoldTheHeroUp() = runTest {
        val found = CompletableDeferred<QualityLine?>()
        val hero = FocusedItem(backgroundScope, artUrl, { null }, betterQuality = { flow { emit(found.await()) } })
        hero.focused(item(MediaType.ALBUM, "Quiet Hours"))
        settle()
        hero.ready("Quiet Hours@1024")
        advanceTimeBy(COLOURS_WAIT.inWholeMilliseconds / 2)
        found.complete(line)
        runCurrent()
        assertNull(hero.shown.value)
        advanceTimeBy(COLOURS_WAIT.inWholeMilliseconds / 2 + 1)
        runCurrent()
        assertEquals(line, hero.shown.value?.quality)
    }

    @Test fun theQualityIsLookedUpOnlyForTheFocusedCardOfAHeroScreen() = runTest {
        val looked = mutableListOf<String>()
        val hero = FocusedItem(backgroundScope, artUrl, { null }, betterQuality = {
            flow {
                delay(HERO_SETTLE)
                looked += it.name
                emit(line)
            }
        })
        hero.focused(item(MediaType.ALBUM, "A"))
        advanceTimeBy(HERO_SETTLE.inWholeMilliseconds / 2)
        hero.focused(item(MediaType.ALBUM, "B"))
        settle()
        assertEquals(listOf("B"), looked)
        hero.opened(item(MediaType.ALBUM, "Page"))
        settle()
        hero.closed("library://album/Page")
        hero.setHeroOnTop(false)
        settle()
        hero.focused(item(MediaType.ALBUM, "Search result"))
        settle()
        assertEquals(listOf("B"), looked)
    }

    private val qualities = listOf("A", "B", "C", "D", "E").mapIndexed { i, name -> name to line.copy(format = line.format.copy(sampleRate = 44_100 + i)) }.toMap()

    /* The app's scope runs on Main.immediate, where a cancelled wait goes on inside the call that cancels it. */
    private fun TestScope.immediate() = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))

    private fun TestScope.passingOverAlbums(scope: CoroutineScope, answersAfter: Long) {
        val hero = FocusedItem(scope, artUrl, { null }, quality = { qualities[it.name] }, betterQuality = {
            flow {
                delay(answersAfter)
                emit(qualities[it.name])
            }
        })
        val seen = mutableListOf<Hero?>()
        scope.launch { hero.shown.collect { seen += it } }
        scope.launch { hero.target.collect { seen += it } }
        hero.focused(item(MediaType.ALBUM, "A"))
        settle()
        hero.shownAfterReady()
        listOf("B", "C", "D", "E").forEach {
            hero.focused(item(MediaType.ALBUM, it))
            advanceTimeBy(HERO_SETTLE.inWholeMilliseconds / 2)
            runCurrent()
            assertEquals("A", hero.shown.value?.name)
        }
        settle()
        advanceTimeBy(answersAfter)
        runCurrent()
        assertEquals("E", hero.shownAfterReady()?.name)
        assertEquals(emptyList(), seen.filterNotNull().filter { it.quality != null && it.quality != qualities[it.name] })
        assertEquals(qualities["E"], hero.shown.value?.quality)
    }

    private val answerTimes = listOf(0L, HERO_SETTLE.inWholeMilliseconds / 4, HERO_SETTLE.inWholeMilliseconds * 3)

    @Test fun passingOverAlbumsNeverShowsTheirQualityUnderAnothersName() = runTest {
        answerTimes.forEach { passingOverAlbums(immediate(), it) }
    }

    @Test fun norWhereACancelledWaitEndsLater() = runTest {
        answerTimes.forEach { passingOverAlbums(backgroundScope, it) }
    }

    @Test fun passingOverAnAlbumLeavesThePlayingTracksHeroAlone() = runTest {
        val hero = FocusedItem(immediate(), artUrl, { null }, betterQuality = { flow { emit(qualities[it.name]) } })
        hero.playing(playingHero)
        listOf("A", "B").forEach { hero.focused(item(MediaType.ALBUM, it)) }
        assertEquals(playingHero, hero.target.value)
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

    @Test fun aCardWithoutArtworkShowsItsNameAtOnceInThePlayingTracksColours() = runTest {
        val hero = holder()
        hero.focused(item(MediaType.ALBUM, "A"))
        settle()
        hero.shownAfterReady()
        hero.focused(item(MediaType.ALBUM, "Bare", art = null, artists = "The Example Band", year = 1984))
        settle()
        assertEquals(Hero("Bare", HeroDetails(null, listOf("The Example Band", "1984")), largeArt = null, smallArt = null, uri = "library://album/Bare"), hero.shown.value)
        assertNull(hero.colours.value)
        hero.focused(item(MediaType.ALBUM, "B"))
        settle()
        assertEquals("Bare", hero.shown.value?.name)
        assertEquals("B", hero.shownAfterReady()?.name)
        assertEquals("B@80", hero.colours.value)
    }

    @Test fun aHeroWhosePictureFailsShowsItsNameWithoutOne() = runTest {
        val hero = holder()
        hero.focused(item(MediaType.ALBUM, "A"))
        settle()
        hero.shownAfterReady()
        hero.focused(item(MediaType.ALBUM, "B"))
        settle()
        hero.failed("elsewhere@1024")
        assertEquals("A", hero.shown.value?.name)
        hero.failed("B@1024")
        assertEquals("B", hero.shown.value?.name)
        assertNull(hero.shown.value?.largeArt)
        assertNull(hero.colours.value)
    }

    @Test fun detailsLineUsesOnlyFieldsPresent() {
        assertEquals(HeroDetails(R.string.item_kind_ep, listOf("The Example Band", "1984")), heroDetails(item(MediaType.ALBUM, "A", artists = "The Example Band", year = 1984).copy(albumType = "ep")))
        assertEquals(HeroDetails(null, emptyList()), heroDetails(item(MediaType.ALBUM, "A")))
        assertEquals(HeroDetails(R.string.item_kind_playlist, listOf("dev")), heroDetails(item(MediaType.PLAYLIST, "P", owner = "dev")))
        assertEquals(HeroDetails(R.string.item_kind_artist, emptyList()), heroDetails(item(MediaType.ARTIST, "The Example Band", artists = "ignored")))
        assertEquals(HeroDetails(R.string.card_radio, emptyList()), heroDetails(item(MediaType.RADIO, "Harbour FM")))
        assertEquals(HeroDetails(R.string.item_kind_track, listOf("The Example Band")), heroDetails(item(MediaType.TRACK, "Song", artists = "The Example Band")))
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

    @Test fun aPlaylistWithNoArtworkAnywhereStillShowsItsName() = runTest {
        val hero = holder()
        hero.focused(item(MediaType.PLAYLIST, "Bare", art = null))
        settle()
        assertEquals("Bare", hero.shown.value?.name)
        firstTrackArt = { error("the server failed") }
        hero.focused(item(MediaType.PLAYLIST, "Broken", art = null))
        settle()
        assertEquals("Broken", hero.shown.value?.name)
    }

    @Test fun theThemeFollowsTheItemInViewWhereThereIsOneElseThePlayingTrack() {
        val page = Destination.Item(MediaType.ALBUM, "B", "library", "B", "library://album/B", artProxyId = null)
        listOf(Destination.Home, Destination.Library, Destination.Search, page).forEach {
            assertEquals("B@80", artworkInView(it, colours = "B@80", playing = "now@80"))
            assertEquals("now@80", artworkInView(it, colours = null, playing = "now@80"))
        }
        listOf(Destination.Settings, Destination.Licences, Destination.Accounts, Destination.NowPlaying, null).forEach {
            assertEquals("now@80", artworkInView(it, colours = "B@80", playing = "now@80"))
        }
    }

    @Test fun awayFromTheHeroTheColoursNeedOnlyThePalette() = runTest {
        val hero = holder()
        hero.setHeroOnTop(false)
        hero.focused(item(MediaType.ALBUM, "A"))
        settle()
        assertNull(hero.colours.value)
        hero.coloursReady("A@80")
        assertEquals("A@80", hero.colours.value)
        assertNull(hero.shown.value)
        hero.focused(item(MediaType.TRACK, "B"))
        settle()
        assertEquals("A@80", hero.colours.value)
        hero.coloursReady("B@80")
        assertEquals("B@80", hero.colours.value)
    }

    @Test fun tracksOfOneAlbumChangeTheNameWithNothingToLoad() = runTest {
        val hero = holder()
        hero.focused(item(MediaType.TRACK, "One", art = "album"))
        settle()
        hero.shownAfterReady()
        hero.focused(item(MediaType.TRACK, "Two", art = "album"))
        settle()
        assertEquals("Two", hero.shown.value?.name)
    }

    @Test fun anImageLeftBehindIsWaitedForAgain() = runTest {
        val hero = holder()
        hero.focused(item(MediaType.ALBUM, "A"))
        settle()
        hero.shownAfterReady()
        hero.focused(item(MediaType.ALBUM, "B"))
        settle()
        hero.ready("B@1024")
        hero.focused(item(MediaType.ALBUM, "C"))
        settle()
        hero.focused(item(MediaType.ALBUM, "B"))
        settle()
        hero.coloursReady("B@80")
        assertEquals("A", hero.shown.value?.name)
        hero.ready("B@1024")
        assertEquals("B", hero.shown.value?.name)
    }

    @Test fun anOpenPageCountsAtOnceAndBeforeFocusOrThePlayingTrack() = runTest {
        val hero = holder()
        val album = item(MediaType.ALBUM, "A")
        hero.focused(album)
        settle()
        val page = item(MediaType.ARTIST, "B")
        hero.opened(page)
        runCurrent()
        assertEquals("B", hero.target.value?.name)
        hero.unfocused(album)
        hero.playing(playingHero)
        settle()
        assertEquals("B", hero.target.value?.name)
        hero.focused(album)
        hero.closed(page.uri)
        settle()
        assertEquals("A", hero.target.value?.name)
    }

    @Test fun aPageAndTheCardItWasOpenedFromAreKeptApart() = runTest {
        val hero = holder()
        hero.playing(playingHero)
        val album = item(MediaType.ALBUM, "A")
        hero.focused(album)
        settle()
        hero.opened(album)
        hero.unfocused(album)
        settle()
        assertEquals("A", hero.target.value?.name)
        hero.focused(album)
        hero.closed(album.uri)
        settle()
        assertEquals("A", hero.target.value?.name)
    }

    @Test fun aPageOpenedOverAnotherIsNotClosedByIt() = runTest {
        val hero = holder()
        val under = item(MediaType.ARTIST, "Under")
        hero.opened(under)
        hero.opened(item(MediaType.ALBUM, "Over"))
        hero.closed(under.uri)
        settle()
        assertEquals("Over", hero.target.value?.name)
    }

    @Test fun whereTheHeroShowsTheColoursChangeWithIt() = runTest {
        val hero = holder()
        hero.focused(item(MediaType.ALBUM, "A"))
        settle()
        hero.shownAfterReady()
        hero.focused(item(MediaType.ALBUM, "B"))
        settle()
        hero.coloursReady("B@80")
        assertEquals("A@80", hero.colours.value)
        hero.ready("B@1024")
        assertEquals("B@80", hero.colours.value)
    }

    @Test fun comingBackNeverShowsAnOldHero() = runTest {
        val hero = holder()
        hero.focused(item(MediaType.ALBUM, "A"))
        settle()
        hero.shownAfterReady()
        hero.setHeroOnTop(false)
        val result = item(MediaType.ALBUM, "B")
        hero.focused(result)
        settle()
        hero.coloursReady("B@80")
        assertEquals("B@80", hero.colours.value)
        hero.unfocused(result)
        hero.setHeroOnTop(true)
        assertNull(hero.shown.value)
        assertNull(hero.target.value)
        assertEquals("B@80", hero.colours.value)
        hero.playing(playingHero)
        settle()
        assertEquals(playingHero, hero.shownAfterReady())
        assertEquals("now@80", hero.colours.value)
    }

    @Test fun byTouchThePlayingTrackIsTheHeroAtOnceOnComingBack() = runTest {
        val hero = holder()
        hero.setHeroOnTop(false)
        hero.playing(playingHero)
        hero.setHeroOnTop(true, settled = true)
        runCurrent()
        assertEquals(playingHero, hero.target.value)
    }

    @Test fun aTrackChangeWhileAwayDropsTheOldTracksHeroEvenIfTheNewImageFails() = runTest {
        val hero = holder()
        hero.playing(playingHero)
        hero.shownAfterReady()
        hero.setHeroOnTop(false)
        hero.playing(Hero("Next", HeroDetails(null, emptyList()), "next@1024", "next@80"))
        hero.coloursReady("next@80")
        hero.setHeroOnTop(true)
        settle()
        assertEquals("Next", hero.target.value?.name)
        assertNull(hero.shown.value)
        assertEquals("next@80", hero.colours.value)
    }

    @Test fun comingBackToTheSameItemKeepsItsHero() = runTest {
        val hero = holder()
        val album = item(MediaType.ALBUM, "A")
        hero.focused(album)
        settle()
        hero.shownAfterReady()
        hero.setHeroOnTop(false)
        hero.opened(album.copy(year = 1984))
        hero.unfocused(album)
        settle()
        hero.closed(album.uri)
        hero.setHeroOnTop(true)
        assertEquals("A", hero.shown.value?.name)
        assertEquals("A@80", hero.colours.value)
    }

    @Test fun aScreenOpenedFromTheBarDoesNotStartWithTheOpenPagesItem() = runTest {
        val hero = holder()
        val album = item(MediaType.ALBUM, "A")
        hero.focused(album)
        settle()
        hero.shownAfterReady()
        hero.setHeroOnTop(false)
        hero.opened(album)
        runCurrent()
        hero.playing(playingHero)
        hero.openedFromBar()
        hero.closed(album.uri)
        hero.setHeroOnTop(true)
        assertNull(hero.shown.value)
        settle()
        assertEquals(playingHero, hero.shownAfterReady())
    }

    @Test fun aClosedPageIsNeverTheHeroOfTheScreenUnderIt() = runTest {
        val hero = holder()
        hero.playing(playingHero)
        hero.setHeroOnTop(false)
        hero.opened(item(MediaType.ALBUM, "B"))
        runCurrent()
        assertEquals("B", hero.target.value?.name)
        hero.closed("library://album/B")
        hero.setHeroOnTop(true)
        assertNull(hero.target.value)
        settle()
        assertEquals(playingHero, hero.target.value)
    }

    @Test fun aPageOpenedByAProviderUriClosesUnderItsLibraryItem() = runTest {
        val hero = holder()
        val uri = "spotify--a://artist/sp-7"
        val opened = item(MediaType.ARTIST, "Band").copy(uri = uri)
        hero.opened(uri, opened)
        hero.opened(uri, opened.copy(uri = "library://artist/7"))
        hero.closed(uri)
        hero.focused(item(MediaType.ALBUM, "A"))
        settle()
        assertEquals("A", hero.target.value?.name)
    }

    @Test fun aPageWithoutArtworkTakesThePlayingTracksColours() = runTest {
        val hero = holder()
        hero.setHeroOnTop(false)
        hero.opened(item(MediaType.ALBUM, "A"))
        runCurrent()
        hero.coloursReady("A@80")
        val bare = item(MediaType.ARTIST, "No Face", art = null)
        hero.opened(bare)
        runCurrent()
        assertNull(hero.colours.value)
        hero.closed(bare.uri)
        hero.setHeroOnTop(true)
        assertNull(hero.shown.value)
    }

    @Test fun aTrackChangeDoesNotReplaceTheHeroOfACardWithoutArtwork() = runTest {
        val hero = holder()
        hero.playing(playingHero)
        hero.focused(item(MediaType.ARTIST, "No Face", art = null))
        settle()
        hero.playing(playingHero.copy(name = "Next"))
        assertEquals("No Face", hero.shown.value?.name)
    }

    @Test fun aPlaylistPageAsksForItsFallbackOnce() = runTest {
        val answer = CompletableDeferred<MediaImage?>()
        firstTrackArt = { answer.await() }
        val hero = holder()
        val mix = item(MediaType.PLAYLIST, "Mix", art = null)
        hero.focused(mix)
        hero.opened(mix)
        runCurrent()
        hero.unfocused(mix)
        hero.opened(mix.copy(owner = "dev"))
        settle()
        answer.complete(image("first-album"))
        runCurrent()
        assertEquals("first-album@80", hero.target.value?.smallArt)
        assertEquals(listOf("Mix"), asked)
    }

    @Test fun onlyTheCardThatHasFocusCanGiveItUp() = runTest {
        val hero = holder()
        val album = item(MediaType.ALBUM, "A")
        val card = Any()
        hero.focused(album, card)
        hero.unfocused(owner = Any())
        settle()
        assertEquals("A", hero.target.value?.name)
        hero.unfocused(card)
        settle()
        assertNull(hero.target.value)
    }

    @Test fun aPlaylistPageUsesTheSameFallback() = runTest {
        firstTrackArt = { image("first-album") }
        val hero = holder()
        hero.opened(item(MediaType.PLAYLIST, "Mix", art = null))
        runCurrent()
        assertEquals("first-album@80", hero.target.value?.smallArt)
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
        assertNull(hero.target.value?.largeArt)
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
        hero.opened(item(MediaType.ARTIST, "Open"))
        runCurrent()
        hero.forget()
        assertNull(hero.colours.value)
        settle()
        assertNull(hero.target.value)
        hero.focused(album)
        settle()
        hero.coloursReady("A@80")
        assertNull(hero.shown.value)
        hero.unfocused(album)
        settle()
        assertNull(hero.target.value)
    }
}
