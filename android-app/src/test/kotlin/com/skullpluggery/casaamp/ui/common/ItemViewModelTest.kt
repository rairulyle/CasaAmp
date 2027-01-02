package com.skullpluggery.casaamp.ui.common

import com.skullpluggery.casaamp.core.api.MaException
import com.skullpluggery.casaamp.core.api.NotConnectedException
import com.skullpluggery.casaamp.core.api.ServerInfo
import com.skullpluggery.casaamp.core.image.heroArt
import com.skullpluggery.casaamp.core.library.AlbumRows
import com.skullpluggery.casaamp.core.library.ArtistReleases
import com.skullpluggery.casaamp.core.library.ArtistTracks
import com.skullpluggery.casaamp.core.library.ArtistTracksKind
import com.skullpluggery.casaamp.core.library.GenreShelf
import com.skullpluggery.casaamp.core.library.LibraryChange
import com.skullpluggery.casaamp.core.library.ReleaseKind
import com.skullpluggery.casaamp.core.library.SortOrder
import com.skullpluggery.casaamp.core.library.SortSection
import com.skullpluggery.casaamp.core.library.TrackRows
import com.skullpluggery.casaamp.core.model.MediaImage
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType
import com.skullpluggery.casaamp.core.model.Metadata
import com.skullpluggery.casaamp.core.model.ProviderMapping
import com.skullpluggery.casaamp.core.model.RepeatMode
import com.skullpluggery.casaamp.core.playback.NowPlaying
import com.skullpluggery.casaamp.core.prefs.AccountChoices
import com.skullpluggery.casaamp.core.providers.ProviderNames
import com.skullpluggery.casaamp.core.session.SessionState
import com.skullpluggery.casaamp.ui.tv.nav.Destination
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

private val SERVER = ServerInfo("srv", "2.10.16", 65, "Home")

private fun ready(seq: Int) = SessionState.Ready(SERVER, "demo", seq, "https://music.example.com")

private fun mediaItem(type: MediaType, id: String, name: String = id) = MediaItem(
    itemId = id,
    provider = "library",
    name = name,
    uri = "library://${type.name.lowercase()}/$id",
    mediaType = type,
)

private fun destinationOf(type: MediaType, id: String) =
    Destination.Item(type, id, "library", "Card $id", "library://${type.name.lowercase()}/$id", "proxy-$id")

private val sampleAlbumTracks = listOf(mediaItem(MediaType.TRACK, "t1"), mediaItem(MediaType.TRACK, "t2"))
private val sampleArtistAlbums = listOf(
    mediaItem(MediaType.ALBUM, "a1").copy(year = 2001, albumType = "album"),
    mediaItem(MediaType.ALBUM, "a2").copy(year = 2010, albumType = "album"),
    mediaItem(MediaType.ALBUM, "e1").copy(year = 2005, albumType = "ep"),
)
private val artistMappings = listOf(ProviderMapping(itemId = "sp1", providerInstance = "spotify--x"))
private val sampleArtistTracks = listOf(mediaItem(MediaType.TRACK, "t3"))
private val samplePlaylistTracks = listOf(mediaItem(MediaType.TRACK, "t4"), mediaItem(MediaType.TRACK, "t4"), mediaItem(MediaType.TRACK, "t5"))

private class FakeItemLibrary {
    val calls = mutableListOf<String>()
    var itemReply: suspend (MediaType, String) -> MediaItem = { type, id -> mediaItem(type, id, "Full $id").copy(year = 1983) }
    var albumTracksReply: suspend () -> List<MediaItem> = { sampleAlbumTracks }
    var releasesReply: suspend () -> List<MediaItem> = { sampleArtistAlbums }
    var providerReleases = emptyMap<String, List<MediaItem>>()
    val mappingsSeen = mutableListOf<List<ProviderMapping>>()
    val listsSeen = mutableListOf<Boolean>()

    suspend fun item(type: MediaType, id: String, provider: String): MediaItem {
        calls += "item $type $id $provider"
        return itemReply(type, id)
    }

    suspend fun albumTracks(id: String, provider: String): List<MediaItem> {
        calls += "albumTracks $id $provider"
        return albumTracksReply()
    }

    var albumRowsReply: suspend () -> AlbumRows = { AlbumRows(moreFromArtist = sampleArtistAlbums) }

    suspend fun albumRows(album: MediaItem, lists: (String) -> Boolean): AlbumRows {
        calls += "albumRows ${album.itemId} ${album.provider} ${lists("spotify--x")}"
        return albumRowsReply()
    }

    var trackRowsReply: suspend () -> TrackRows = { TrackRows(similar = sampleAlbumTracks) }

    suspend fun trackRows(track: MediaItem): TrackRows {
        calls += "trackRows ${track.itemId} ${track.provider}"
        return trackRowsReply()
    }

    suspend fun artistReleases(id: String, provider: String, artist: suspend () -> MediaItem?, lists: (String) -> Boolean): ArtistReleases {
        calls += "artistReleases $id $provider"
        mappingsSeen += artist()?.providerMappings.orEmpty()
        listsSeen += lists("spotify--x")
        return ArtistReleases(releasesReply(), providerReleases)
    }

    var topTracksReply: ArtistTracks = ArtistTracks(ArtistTracksKind.POPULAR, sampleArtistTracks)
    var topTracksAnswer: suspend () -> ArtistTracks = { topTracksReply }

    suspend fun artistTopTracks(id: String, provider: String): ArtistTracks {
        calls += "artistTopTracks $id $provider"
        return topTracksAnswer()
    }

    var appearsOnReply: suspend () -> List<MediaItem> = { listOf(mediaItem(MediaType.ALBUM, "a1"), mediaItem(MediaType.ALBUM, "guest")) }
    var similarReply: suspend () -> List<MediaItem> = { listOf(mediaItem(MediaType.ARTIST, "ar2")) }

    suspend fun appearsOn(id: String, provider: String): List<MediaItem> {
        calls += "appearsOn $id $provider"
        return appearsOnReply()
    }

    suspend fun similarArtists(id: String, provider: String): List<MediaItem> {
        calls += "similarArtists $id $provider"
        return similarReply()
    }

    var genreReply: suspend () -> List<GenreShelf> = { listOf(GenreShelf(MediaType.ALBUM, sampleArtistAlbums)) }

    suspend fun genreShelves(id: String, provider: String): List<GenreShelf> {
        calls += "genreShelves $id $provider"
        return genreReply()
    }

    suspend fun playlistTracks(id: String, provider: String): List<MediaItem> {
        calls += "playlistTracks $id $provider"
        return samplePlaylistTracks
    }

    var episodes = listOf(mediaItem(MediaType.PODCAST_EPISODE, "e2"), mediaItem(MediaType.PODCAST_EPISODE, "e1"))

    suspend fun podcastEpisodes(id: String, provider: String): List<MediaItem> {
        calls += "podcastEpisodes $id $provider"
        return episodes
    }
}

private fun playing(item: MediaItem) = NowPlaying(
    speakerId = "living", speakerName = "Living Room", speakerAvailable = true, queueId = "living", shuffle = false, repeat = RepeatMode.OFF, queueItemCount = 1,
    title = item.name, artist = "", album = "", baseUrl = "", image = null, imageUrl = null, duration = 600, isPlaying = true, canSeek = true, hasQueue = true,
    trackRef = null, artistPage = null, albumPage = null, playingItem = item,
)

@OptIn(ExperimentalCoroutinesApi::class)
class ItemViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val library = FakeItemLibrary()
    private val session = MutableStateFlow<SessionState>(ready(1))
    private val choices = MutableStateFlow(AccountChoices())
    private val names = ProviderNames(mapOf("spotify--x" to "Spotify"), emptyMap(), artistAlbums = setOf("spotify--x"), domains = mapOf("spotify--x" to "spotify"))

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private val changes = MutableSharedFlow<LibraryChange>()
    private var known = emptyMap<String, List<MediaImage>>()

    private fun TestScope.viewModel(destination: Destination.Item) = ItemViewModel(
        destination = destination,
        loadItem = library::item,
        knownImages = { itemId, _ -> known[itemId].orEmpty() },
        albumTracks = library::albumTracks,
        loadAlbumRows = library::albumRows,
        loadTrackRows = library::trackRows,
        artistReleases = library::artistReleases,
        artistTopTracks = library::artistTopTracks,
        playlistTracks = library::playlistTracks,
        podcastEpisodes = library::podcastEpisodes,
        appearsOn = library::appearsOn,
        similarArtists = library::similarArtists,
        genreShelves = library::genreShelves,
        providers = MutableStateFlow(names),
        choices = choices,
        storeOrder = { section, order -> choices.value = choices.value.withSort(section, order) },
        storeSource = { choices.value = choices.value.copy(artistSource = it) },
        sessionState = session,
        changes = changes,
    ).also { runCurrent() }

    @Test
    fun headerStartsFromTheDestinationThenBecomesTheFullItem() = runTest(dispatcher) {
        library.itemReply = { type, id ->
            delay(1_000)
            mediaItem(type, id, "Full $id")
        }
        val viewModel = viewModel(destinationOf(MediaType.ALBUM, "al1"))

        assertEquals(
            MediaItem(
                itemId = "al1",
                provider = "library",
                name = "Card al1",
                uri = "library://album/al1",
                mediaType = MediaType.ALBUM,
                image = MediaImage(proxyId = "proxy-al1"),
            ),
            viewModel.header.value,
        )

        runCurrent()
        assertEquals("Card al1", viewModel.header.value.name)
        assertEquals(Loadable.Ready(sampleAlbumTracks), viewModel.tracks.value)

        advanceUntilIdle()
        assertEquals(mediaItem(MediaType.ALBUM, "al1", "Full al1"), viewModel.header.value)
    }

    @Test
    fun aPodcastShowsHowFarItsEpisodesArePlayedEachTimeItIsShown() = runTest(dispatcher) {
        val viewModel = viewModel(destinationOf(MediaType.PODCAST, "p1"))
        viewModel.shown()
        runCurrent()
        assertEquals(listOf("item PODCAST p1 library", "podcastEpisodes p1 library"), library.calls)
        library.episodes = library.episodes.map { it.copy(fullyPlayed = true) }
        viewModel.shown()
        assertEquals(false, viewModel.tracks.value == Loadable.Loading)
        runCurrent()
        assertEquals(Loadable.Ready(library.episodes), viewModel.tracks.value)
    }

    @Test
    fun aBookShowsWhereItWasLeftEachTimeItIsShown() = runTest(dispatcher) {
        val viewModel = viewModel(destinationOf(MediaType.AUDIOBOOK, "b1"))
        viewModel.shown()
        library.itemReply = { type, id -> mediaItem(type, id).copy(resumePositionMs = 60_000) }
        viewModel.shown()
        runCurrent()
        assertEquals(60_000, viewModel.header.value.resumePositionMs)
        assertEquals(Loadable.Ready(emptyList()), viewModel.tracks.value)
    }

    @Test
    fun whereAnEpisodeWasLeftIsReadOnceTheServerHasSavedIt() = runTest(dispatcher) {
        val viewModel = viewModel(destinationOf(MediaType.PODCAST, "p1"))
        viewModel.playingChanged(playing(library.episodes.first()))
        advanceTimeBy(5_000)
        assertEquals(1, library.calls.count { it.startsWith("podcastEpisodes") })
        viewModel.playingChanged(playing(library.episodes.first()).copy(isPlaying = false))
        advanceTimeBy(1_000)
        assertEquals(1, library.calls.count { it.startsWith("podcastEpisodes") })
        advanceTimeBy(2_000)
        assertEquals(2, library.calls.count { it.startsWith("podcastEpisodes") })
        viewModel.playingChanged(playing(mediaItem(MediaType.PODCAST_EPISODE, "other")))
        viewModel.playingChanged(null)
        advanceTimeBy(5_000)
        assertEquals(2, library.calls.count { it.startsWith("podcastEpisodes") })
    }

    @Test
    fun anAlbumIsReadOnceHoweverOftenItIsShown() = runTest(dispatcher) {
        val viewModel = viewModel(destinationOf(MediaType.ALBUM, "al1"))
        val calls = library.calls.toList()
        repeat(2) { viewModel.shown() }
        runCurrent()
        assertEquals(calls, library.calls.toList())
    }

    @Test
    fun albumLoadsItsTracks() = runTest(dispatcher) {
        val viewModel = viewModel(destinationOf(MediaType.ALBUM, "al1"))

        assertEquals(Loadable.Ready(sampleAlbumTracks), viewModel.tracks.value)
        assertEquals(listOf("item ALBUM al1 library", "albumTracks al1 library", "albumRows al1 library true"), library.calls)
        assertEquals(AlbumRows(moreFromArtist = sampleArtistAlbums), viewModel.albumRows.value)
    }

    @Test
    fun anAlbumsRowsWaitForItsTracksAndUseTheLibrarysAlbum() = runTest(dispatcher) {
        library.itemReply = { type, _ -> mediaItem(type, "lib1") }
        library.albumTracksReply = {
            delay(1_000)
            sampleAlbumTracks
        }
        viewModel(destinationOf(MediaType.ALBUM, "sp1").copy(provider = "spotify--x"))
        advanceTimeBy(999)
        assertFalse(library.calls.any { it.startsWith("albumRows") })
        advanceUntilIdle()
        assertEquals("albumRows lib1 library true", library.calls.last())
    }

    @Test
    fun anAlbumsRowsAreAskedForAgainOnANewConnectionOnlyWhileThereAreNone() = runTest(dispatcher) {
        library.albumRowsReply = { AlbumRows() }
        val viewModel = viewModel(destinationOf(MediaType.ALBUM, "al1"))
        library.albumRowsReply = { AlbumRows(versions = sampleArtistAlbums) }
        session.value = ready(2)
        advanceUntilIdle()
        assertEquals(sampleArtistAlbums, viewModel.albumRows.value.versions)
        session.value = ready(3)
        advanceUntilIdle()
        assertEquals(2, library.calls.count { it.startsWith("albumRows") })
    }

    @Test
    fun aTrackLoadsItsRowsAfterItsHeader() = runTest(dispatcher) {
        library.itemReply = { type, _ -> mediaItem(type, "lib1") }
        val viewModel = viewModel(destinationOf(MediaType.TRACK, "sp1").copy(provider = "spotify--x"))
        advanceUntilIdle()
        assertEquals(listOf("item TRACK sp1 spotify--x", "trackRows lib1 library"), library.calls)
        assertEquals(TrackRows(similar = sampleAlbumTracks), viewModel.trackRows.value)
        assertEquals(Loadable.Ready(emptyList()), viewModel.tracks.value)
    }

    @Test
    fun aTracksRowsAreAskedForAgainOnANewConnectionOnlyWhileThereAreNone() = runTest(dispatcher) {
        library.trackRowsReply = { TrackRows() }
        val viewModel = viewModel(destinationOf(MediaType.TRACK, "t1"))
        library.trackRowsReply = { TrackRows(versions = sampleAlbumTracks) }
        session.value = ready(2)
        advanceUntilIdle()
        assertEquals(sampleAlbumTracks, viewModel.trackRows.value.versions)
        session.value = ready(3)
        advanceUntilIdle()
        assertEquals(2, library.calls.count { it.startsWith("trackRows") })
    }

    @Test
    fun artistLoadsTopTracksAndReleasesWithTheHeadersMappings() = runTest(dispatcher) {
        library.itemReply = { type, id -> mediaItem(type, id, "Full $id").copy(providerMappings = artistMappings) }
        val viewModel = viewModel(destinationOf(MediaType.ARTIST, "ar1"))
        advanceUntilIdle()

        assertEquals(setOf("a1", "a2", "e1"), (viewModel.releases.value as Loadable.Ready).value.flatMap { it.items }.map { it.itemId }.toSet())
        assertEquals(Loadable.Ready(sampleArtistTracks), viewModel.tracks.value)
        assertEquals(listOf(artistMappings), library.mappingsSeen)
        assertEquals(
            setOf(
                "item ARTIST ar1 library",
                "artistReleases ar1 library",
                "artistTopTracks ar1 library",
                "appearsOn ar1 library",
                "similarArtists ar1 library",
            ),
            library.calls.toSet(),
        )
    }

    @Test
    fun theShelvesAtTheEndWaitForThePageAndUseTheLibrarysArtist() = runTest(dispatcher) {
        library.itemReply = { type, _ -> mediaItem(type, "lib1") }
        library.releasesReply = {
            delay(1_000)
            sampleArtistAlbums
        }
        val viewModel = viewModel(destinationOf(MediaType.ARTIST, "sp1").copy(provider = "spotify--x"))
        advanceTimeBy(999)
        assertFalse(library.calls.any { it.startsWith("similar") || it.startsWith("appears") })

        advanceUntilIdle()
        assertEquals(listOf("appearsOn lib1 library", "similarArtists lib1 library"), library.calls.takeLast(2))
        assertEquals(listOf("guest"), viewModel.guestOn.value.map { it.itemId })
        assertEquals(listOf("ar2"), viewModel.similar.value.map { it.itemId })
    }

    @Test
    fun aGenreShowsWhatItHoldsAndCanBeRetried() = runTest(dispatcher) {
        library.genreReply = { throw MaException(999, "busy") }
        val viewModel = viewModel(destinationOf(MediaType.GENRE, "g1"))
        advanceUntilIdle()
        assertEquals(Loadable.Failed, viewModel.genre.value)
        library.genreReply = { listOf(GenreShelf(MediaType.ALBUM, sampleArtistAlbums)) }
        viewModel.retry()
        advanceUntilIdle()
        assertEquals(Loadable.Ready(listOf(GenreShelf(MediaType.ALBUM, sampleArtistAlbums))), viewModel.genre.value)
        assertFalse(library.calls.any { "Tracks" in it || "artist" in it })
    }

    @Test
    fun aFailedShelfStaysAwayUntilANewConnection() = runTest(dispatcher) {
        library.similarReply = { throw MaException(999, "busy") }
        val viewModel = viewModel(destinationOf(MediaType.ARTIST, "ar1"))
        advanceUntilIdle()
        assertEquals(emptyList(), viewModel.similar.value)

        library.similarReply = { listOf(mediaItem(MediaType.ARTIST, "ar2")) }
        session.value = ready(2)
        advanceUntilIdle()
        assertEquals(listOf("ar2"), viewModel.similar.value.map { it.itemId })
        assertEquals(1, library.calls.count { it.startsWith("appearsOn") })
    }

    @Test
    fun anArtistWithoutTopTracksShowsItsOwnTracksNotAsPopular() = runTest(dispatcher) {
        library.topTracksReply = ArtistTracks(ArtistTracksKind.ARTIST, sampleArtistTracks)
        val viewModel = viewModel(destinationOf(MediaType.ARTIST, "ar1"))
        advanceUntilIdle()
        assertEquals(Loadable.Ready(sampleArtistTracks), viewModel.tracks.value)
        assertEquals(ArtistTracksKind.ARTIST, viewModel.tracksKind.value)
    }

    @Test
    fun anArtistsTracksHaveNoKindUntilTheyLoadAndNoneWhenTheyFail() = runTest(dispatcher) {
        val failing = CompletableDeferred<Unit>()
        library.topTracksAnswer = {
            failing.await()
            throw MaException(1, "boom")
        }
        val viewModel = viewModel(destinationOf(MediaType.ARTIST, "ar1"))
        assertEquals(null, viewModel.tracksKind.value)
        failing.complete(Unit)
        advanceUntilIdle()
        assertEquals(Loadable.Failed, viewModel.tracks.value)
        assertEquals(null, viewModel.tracksKind.value)

        library.topTracksAnswer = { ArtistTracks(ArtistTracksKind.POPULAR, sampleArtistTracks) }
        viewModel.retry()
        advanceUntilIdle()
        assertEquals(ArtistTracksKind.POPULAR, viewModel.tracksKind.value)
    }

    @Test
    fun aHeaderThatLoadsOnRetryBringsTheProviderAlbums() = runTest(dispatcher) {
        library.itemReply = { _, _ -> throw NotConnectedException() }
        val viewModel = viewModel(destinationOf(MediaType.ARTIST, "ar1"))
        advanceUntilIdle()
        assertEquals(listOf(emptyList<ProviderMapping>()), library.mappingsSeen)

        library.itemReply = { type, id -> mediaItem(type, id, "Full $id").copy(providerMappings = artistMappings) }
        viewModel.retry()
        advanceUntilIdle()
        assertEquals(listOf(emptyList(), artistMappings), library.mappingsSeen)
        assertEquals(listOf(true, true), library.listsSeen)
        assertEquals(2, library.calls.count { it.startsWith("artistReleases") })
    }

    @Test
    fun releasesAreGroupedAndFollowTheSortWithoutAskingAgain() = runTest(dispatcher) {
        val viewModel = viewModel(destinationOf(MediaType.ARTIST, "ar1"))
        advanceUntilIdle()
        fun shown() = (viewModel.releases.value as Loadable.Ready).value.map { section -> section.kind to section.items.map { it.itemId } }

        assertEquals(listOf(ReleaseKind.ALBUM to listOf("a2", "a1"), ReleaseKind.EP to listOf("e1")), shown())
        viewModel.sort(SortSection.ARTIST_ALBUMS, SortOrder.OLDEST_FIRST)
        advanceUntilIdle()
        assertEquals(listOf(SortOrder.OLDEST_FIRST, SortOrder.NEWEST_FIRST), (viewModel.releases.value as Loadable.Ready).value.map { it.sort.order })
        assertEquals(listOf(ReleaseKind.ALBUM to listOf("a1", "a2"), ReleaseKind.EP to listOf("e1")), shown())
        assertEquals(1, library.calls.count { it.startsWith("artistReleases") })
    }

    @Test
    fun popularTracksHaveNoSortAndStayAsTheServerRanksThem() = runTest(dispatcher) {
        val old = mediaItem(MediaType.TRACK, "old", "Beta").copy(album = sampleArtistAlbums[0])
        val new = mediaItem(MediaType.TRACK, "new", "Alpha").copy(album = sampleArtistAlbums[2])
        library.topTracksReply = ArtistTracks(ArtistTracksKind.POPULAR, listOf(old, new))
        val viewModel = viewModel(destinationOf(MediaType.ARTIST, "ar1"))
        advanceUntilIdle()
        assertEquals(Loadable.Ready(listOf(old, new)), viewModel.tracks.value)
        assertEquals(null, viewModel.tracksSort.value)
    }

    @Test
    fun anArtistsOwnTracksFollowTheirSort() = runTest(dispatcher) {
        library.topTracksReply = ArtistTracks(ArtistTracksKind.ARTIST, listOf(mediaItem(MediaType.TRACK, "b", "Beta"), mediaItem(MediaType.TRACK, "a", "Alpha")))
        val viewModel = viewModel(destinationOf(MediaType.ARTIST, "ar1"))
        advanceUntilIdle()
        viewModel.sort(SortSection.ARTIST_TRACKS, SortOrder.NAME_A_TO_Z)
        advanceUntilIdle()
        assertEquals(listOf("a", "b"), (viewModel.tracks.value as Loadable.Ready).value.map { it.itemId })
    }

    @Test
    fun releasesFollowThePopularityTheServerSendsWithoutTheTopTracks() = runTest(dispatcher) {
        library.releasesReply = { emptyList() }
        library.providerReleases = mapOf(
            "spotify--x" to sampleArtistAlbums.mapIndexed { i, album -> album.copy(metadata = Metadata(popularity = 90 - i)) },
        )
        library.topTracksAnswer = { throw MaException(1, "boom") }
        choices.value = choices.value.withSort(SortSection.ARTIST_ALBUMS, SortOrder.MOST_POPULAR)
        val viewModel = viewModel(destinationOf(MediaType.ARTIST, "ar1"))
        advanceUntilIdle()
        val albums = (viewModel.releases.value as Loadable.Ready).value.first()
        assertEquals(SortOrder.MOST_POPULAR, albums.sort.order)
        assertEquals(sampleArtistAlbums.filter { it.albumType != "ep" }.map { it.itemId }, albums.items.map { it.itemId })
    }

    @Test
    fun oneSourceNarrowsEverySectionWithoutAskingAgain() = runTest(dispatcher) {
        library.providerReleases = mapOf("spotify--x" to listOf(mediaItem(MediaType.ALBUM, "sp1").copy(year = 1999, albumType = "single")))
        val viewModel = viewModel(destinationOf(MediaType.ARTIST, "ar1"))
        advanceUntilIdle()
        fun shown() = (viewModel.releases.value as Loadable.Ready).value.flatMap { it.items }.map { it.itemId }
        assertEquals(listOf("a2", "a1", "e1", "sp1"), shown())
        assertEquals(listOf("library", "spotify"), viewModel.source.value.options.map { it.key })

        viewModel.showSource("spotify")
        runCurrent()
        assertEquals(listOf("sp1"), shown())
        viewModel.showSource("library")
        runCurrent()
        assertEquals(listOf("a2", "a1", "e1"), shown())
        assertEquals(1, library.calls.count { it.startsWith("artistReleases") })
    }

    @Test
    fun aStoredSourceTheArtistIsNotOnShowsAllAndStaysStored() = runTest(dispatcher) {
        choices.value = AccountChoices(artistSource = "tidal")
        library.providerReleases = mapOf("spotify--x" to listOf(mediaItem(MediaType.ALBUM, "sp1").copy(year = 1999, albumType = "single")))
        val viewModel = viewModel(destinationOf(MediaType.ARTIST, "ar1"))
        advanceUntilIdle()
        assertEquals(null, viewModel.source.value.current)
        assertEquals(4, (viewModel.releases.value as Loadable.Ready).value.sumOf { it.items.size })
        viewModel.showSource(null)
        assertEquals("tidal", choices.value.artistSource)
    }

    @Test
    fun failedReleasesLeavePopularShownAndRetryOnlyThem() = runTest(dispatcher) {
        library.releasesReply = { throw MaException(1, "boom") }
        val viewModel = viewModel(destinationOf(MediaType.ARTIST, "ar1"))
        advanceUntilIdle()
        assertEquals(Loadable.Failed, viewModel.releases.value)
        assertEquals(Loadable.Ready(sampleArtistTracks), viewModel.tracks.value)

        library.releasesReply = { sampleArtistAlbums }
        viewModel.retry()
        advanceUntilIdle()
        assertEquals(3, (viewModel.releases.value as Loadable.Ready).value.sumOf { it.items.size })
        assertEquals(1, library.calls.count { it.startsWith("artistTopTracks") })
    }

    @Test
    fun playlistLoadsItsTracks() = runTest(dispatcher) {
        val viewModel = viewModel(destinationOf(MediaType.PLAYLIST, "p1"))

        assertEquals(Loadable.Ready(samplePlaylistTracks), viewModel.tracks.value)
        assertEquals(listOf("item PLAYLIST p1 library", "playlistTracks p1 library"), library.calls)
    }

    @Test
    fun failedChildrenShowFailedAndRetryLoadsAgain() = runTest(dispatcher) {
        library.albumTracksReply = { throw NotConnectedException() }
        val viewModel = viewModel(destinationOf(MediaType.ALBUM, "al1"))
        assertEquals(Loadable.Failed, viewModel.tracks.value)

        library.albumTracksReply = {
            delay(1_000)
            sampleAlbumTracks
        }
        viewModel.retry()
        runCurrent()
        assertEquals(Loadable.Loading, viewModel.tracks.value)

        advanceUntilIdle()
        assertEquals(Loadable.Ready(sampleAlbumTracks), viewModel.tracks.value)
        assertEquals(2, library.calls.count { it.startsWith("albumTracks") })
        assertEquals(1, library.calls.count { it.startsWith("item") })
    }

    @Test
    fun aFailedHeaderFetchKeepsTheCardsData() = runTest(dispatcher) {
        library.itemReply = { _, _ -> throw MaException(2, "not found") }
        val viewModel = viewModel(destinationOf(MediaType.ALBUM, "al1"))

        assertEquals("Card al1", viewModel.header.value.name)
        assertEquals(MediaImage(proxyId = "proxy-al1"), viewModel.header.value.image)
        assertEquals(Loadable.Ready(sampleAlbumTracks), viewModel.tracks.value)
    }

    @Test
    fun aFailedLoadRetriesAfterAReconnect() = runTest(dispatcher) {
        library.albumTracksReply = { throw NotConnectedException() }
        library.itemReply = { _, _ -> throw NotConnectedException() }
        val viewModel = viewModel(destinationOf(MediaType.ALBUM, "al1"))
        assertEquals(Loadable.Failed, viewModel.tracks.value)

        library.albumTracksReply = { sampleAlbumTracks }
        library.itemReply = { type, id -> mediaItem(type, id, "Full $id") }
        session.value = ready(2)
        advanceUntilIdle()
        assertEquals(Loadable.Ready(sampleAlbumTracks), viewModel.tracks.value)
        assertEquals("Full al1", viewModel.header.value.name)

        library.albumTracksReply = { throw NotConnectedException() }
        session.value = ready(3)
        advanceUntilIdle()
        assertEquals(Loadable.Ready(sampleAlbumTracks), viewModel.tracks.value, "what shows stays")
    }

    @Test fun anOpenPageFollowsTheLibrary() = runTest(dispatcher) {
        val viewModel = viewModel(destinationOf(MediaType.ARTIST, "ar1"))
        advanceUntilIdle()
        fun albums() = (viewModel.releases.value as Loadable.Ready).value.flatMap { it.items }.map { it.itemId }.toSet()
        val gone = sampleArtistAlbums.first().copy(artists = listOf(mediaItem(MediaType.ARTIST, "ar1")))
        library.releasesReply = { sampleArtistAlbums.drop(1) + mediaItem(MediaType.ALBUM, "new") }
        changes.emit(LibraryChange.Removed(gone))
        runCurrent()
        assertEquals(setOf("a2", "e1"), albums())
        advanceUntilIdle()
        assertEquals(setOf("a2", "e1", "new"), albums())
        changes.emit(LibraryChange.Updated(mediaItem(MediaType.ARTIST, "ar1", "Renamed")))
        runCurrent()
        assertEquals("Renamed", viewModel.header.value.name)
        assertFalse(viewModel.gone.value)
    }

    @Test fun aPlaylistThatIsEditedElsewhereShowsItsNewTracks() = runTest(dispatcher) {
        val viewModel = viewModel(destinationOf(MediaType.PLAYLIST, "p1"))
        advanceUntilIdle()
        val asked = library.calls.size
        changes.emit(LibraryChange.Updated(mediaItem(MediaType.PLAYLIST, "p2")))
        advanceUntilIdle()
        assertEquals(asked, library.calls.size)
        changes.emit(LibraryChange.Updated(mediaItem(MediaType.PLAYLIST, "p1")))
        advanceUntilIdle()
        assertTrue(library.calls.drop(asked).any { it.startsWith("playlistTracks") })
        assertEquals(Loadable.Ready(samplePlaylistTracks), viewModel.tracks.value)
    }

    @Test fun thePageOfWhatIsRemovedIsGoneAlsoWhenThatWasMissed() = runTest(dispatcher) {
        val told = viewModel(destinationOf(MediaType.PODCAST, "7"))
        val missed = viewModel(destinationOf(MediaType.PODCAST, "8"))
        advanceUntilIdle()
        changes.emit(LibraryChange.Removed(mediaItem(MediaType.PODCAST, "7")))
        runCurrent()
        assertEquals(true to false, told.gone.value to missed.gone.value)
        library.itemReply = { _, _ -> throw NotConnectedException() }
        session.value = ready(2)
        advanceUntilIdle()
        assertFalse(missed.gone.value, "no answer is not a removal")
        library.itemReply = { _, _ -> throw MaException(2, "not found") }
        session.value = ready(3)
        advanceUntilIdle()
        assertTrue(missed.gone.value)
    }

    @Test fun onlyTheLibrarysOwnPageEndsWhenItsItemLeaves() {
        val gone = LibraryChange.Removed(MediaItem("7", "library", mediaType = MediaType.ALBUM))
        fun page(provider: String, id: String = "7", type: MediaType = MediaType.ALBUM) = Destination.Item(type, id, provider, "Seven", "$provider://album/$id", artProxyId = null)
        assertTrue(gone.endsPageOf(page("library")))
        assertFalse(LibraryChange.Added(gone.item).endsPageOf(page("library")))
        listOf(page("spotify--x"), page("library", id = "8"), page("library", type = MediaType.TRACK)).forEach { assertFalse(gone.endsPageOf(it)) }
    }

    @Test
    fun anArtistsPageOpensWithThePicturesThatAreKnown() = runTest(dispatcher) {
        library.itemReply = { type, id ->
            delay(1_000)
            mediaItem(type, id, "Full $id")
        }
        val wide = MediaImage(type = "fanart", proxyId = "wide")
        known = mapOf("ar1" to listOf(wide))
        assertEquals(wide, viewModel(destinationOf(MediaType.ARTIST, "ar1")).header.value.heroArt(aspect = 2f))
        assertEquals("proxy-ar2", viewModel(destinationOf(MediaType.ARTIST, "ar2")).header.value.heroArt(aspect = 2f)?.proxyId)
    }
}
