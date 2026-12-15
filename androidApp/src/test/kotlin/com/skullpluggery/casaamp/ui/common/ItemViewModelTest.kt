package com.skullpluggery.casaamp.ui.common

import com.skullpluggery.casaamp.core.api.MaException
import com.skullpluggery.casaamp.core.api.NotConnectedException
import com.skullpluggery.casaamp.core.api.ServerInfo
import com.skullpluggery.casaamp.core.model.MediaImage
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType
import com.skullpluggery.casaamp.core.session.SessionState
import com.skullpluggery.casaamp.ui.tv.nav.Destination
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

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
private val sampleArtistAlbums = listOf(mediaItem(MediaType.ALBUM, "a1"), mediaItem(MediaType.ALBUM, "a2"))
private val sampleArtistTracks = listOf(mediaItem(MediaType.TRACK, "t3"))
private val samplePlaylistTracks = listOf(mediaItem(MediaType.TRACK, "t4"), mediaItem(MediaType.TRACK, "t4"), mediaItem(MediaType.TRACK, "t5"))

private class FakeItemLibrary {
    val calls = mutableListOf<String>()
    var itemReply: suspend (MediaType, String) -> MediaItem = { type, id -> mediaItem(type, id, "Full $id").copy(year = 1983) }
    var albumTracksReply: suspend () -> List<MediaItem> = { sampleAlbumTracks }

    suspend fun item(type: MediaType, id: String, provider: String): MediaItem {
        calls += "item $type $id $provider"
        return itemReply(type, id)
    }

    suspend fun albumTracks(id: String, provider: String): List<MediaItem> {
        calls += "albumTracks $id $provider"
        return albumTracksReply()
    }

    suspend fun artistAlbums(id: String, provider: String): List<MediaItem> {
        calls += "artistAlbums $id $provider"
        return sampleArtistAlbums
    }

    suspend fun artistTracks(id: String, provider: String): List<MediaItem> {
        calls += "artistTracks $id $provider"
        return sampleArtistTracks
    }

    suspend fun playlistTracks(id: String, provider: String): List<MediaItem> {
        calls += "playlistTracks $id $provider"
        return samplePlaylistTracks
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class ItemViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val library = FakeItemLibrary()
    private val session = MutableStateFlow<SessionState>(ready(1))

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.viewModel(destination: Destination.Item) = ItemViewModel(
        destination = destination,
        loadItem = library::item,
        albumTracks = library::albumTracks,
        artistAlbums = library::artistAlbums,
        artistTracks = library::artistTracks,
        playlistTracks = library::playlistTracks,
        sessionState = session,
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
    fun albumLoadsItsTracks() = runTest(dispatcher) {
        val viewModel = viewModel(destinationOf(MediaType.ALBUM, "al1"))

        assertEquals(Loadable.Ready(sampleAlbumTracks), viewModel.tracks.value)
        assertEquals(listOf("item ALBUM al1 library", "albumTracks al1 library"), library.calls)
    }

    @Test
    fun artistLoadsAlbumsAndTracks() = runTest(dispatcher) {
        val viewModel = viewModel(destinationOf(MediaType.ARTIST, "ar1"))

        assertEquals(Loadable.Ready(sampleArtistAlbums), viewModel.albums.value)
        assertEquals(Loadable.Ready(sampleArtistTracks), viewModel.tracks.value)
        assertEquals(
            setOf("item ARTIST ar1 library", "artistAlbums ar1 library", "artistTracks ar1 library"),
            library.calls.toSet(),
        )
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

        session.value = ready(3)
        advanceUntilIdle()
        assertEquals(2, library.calls.count { it.startsWith("albumTracks") })
        assertEquals(2, library.calls.count { it.startsWith("item") })
    }
}
