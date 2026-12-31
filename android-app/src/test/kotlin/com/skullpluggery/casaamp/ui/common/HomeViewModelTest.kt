package com.skullpluggery.casaamp.ui.common

import com.skullpluggery.casaamp.core.api.MaException
import com.skullpluggery.casaamp.core.api.NotConnectedException
import com.skullpluggery.casaamp.core.api.ServerInfo
import com.skullpluggery.casaamp.core.library.HomeRow
import com.skullpluggery.casaamp.core.library.LibraryChange
import com.skullpluggery.casaamp.core.library.RowItems
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType
import com.skullpluggery.casaamp.core.playback.HeroShelf
import com.skullpluggery.casaamp.core.session.SessionState
import kotlin.test.assertNull
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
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

private val SERVER = ServerInfo("srv", "2.10.16", 65, "Home")
private const val BASE_URL = "https://music.example.com"

private fun ready(seq: Int) = SessionState.Ready(SERVER, "demo", seq, BASE_URL)

private fun row(id: String) = HomeRow(itemId = id, provider = "recommendations", name = id, subtitle = null)

private fun album(id: String) = MediaItem(itemId = id, provider = "library", name = id, mediaType = MediaType.ALBUM)

private val artist = MediaItem(itemId = "5", provider = "library", name = "The Example Band", mediaType = MediaType.ARTIST)
private val played = row("recently_played")
private val added = row("recently_added")

private class FakeLibrary {
    var rows: suspend () -> List<HomeRow> = { listOf(played, added) }
    val items = mutableMapOf<HomeRow, suspend () -> List<MediaItem>>(
        played to { listOf(album("a1")) },
        added to { listOf(album("b1")) },
    )
    var rowsCalls = 0

    suspend fun homeRows(): List<HomeRow> {
        rowsCalls++
        return rows()
    }

    var cut: HomeRow? = null
    var topArtists: suspend () -> List<MediaItem> = { emptyList() }

    suspend fun rowItems(row: HomeRow) = RowItems(items.getValue(row)(), hasMore = row == cut)
}

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val library = FakeLibrary()
    private val session = MutableStateFlow<SessionState>(ready(1))

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private val layoutChanges = MutableSharedFlow<Unit>()
    private val changes = MutableSharedFlow<LibraryChange>()
    private val edited = MutableSharedFlow<List<HomeRow>>()

    private fun TestScope.viewModel() =
        HomeViewModel(library::homeRows, library::rowItems, { library.topArtists() }, session, layoutChanges, changes, edited).also { runCurrent() }

    private fun inLibrary(id: String) = album(id).copy(uri = "library://album/$id")

    private fun shown(viewModel: HomeViewModel) =
        (viewModel.rows.value as Loadable.Ready).value.associate { shelf -> shelf.row to (shelf.items as Loadable.Ready).value.map { it.itemId } }

    /* As on a device, where what the model starts runs before its constructor is done. */
    @Test
    fun aHomeThatOpensWhileConnectedLoadsAtOnce() = runTest(dispatcher) {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        assertEquals(mapOf(played to listOf("a1"), added to listOf("b1")), shown(viewModel()))
    }

    @Test
    fun whatLeavesTheLibraryLeavesTheShelvesAtOnceAndTheyFillUpAgain() = runTest(dispatcher) {
        library.items[played] = { listOf(inLibrary("a1"), inLibrary("a2")) }
        library.topArtists = { listOf(artist.copy(uri = "library://artist/5")) }
        val viewModel = viewModel()
        library.items[played] = { listOf(inLibrary("a2"), inLibrary("a3")) }
        changes.emit(LibraryChange.Removed(inLibrary("a1")))
        runCurrent()
        assertEquals(listOf("a2"), shown(viewModel)[played])
        advanceUntilIdle()
        assertEquals(listOf("a2", "a3"), shown(viewModel)[played])
        changes.emit(LibraryChange.Removed(artist.copy(uri = "library://artist/5")))
        runCurrent()
        assertEquals(emptyList(), viewModel.topArtists.value)
    }

    @Test
    fun whatIsPlayedMovesTheShelvesThatFollowItAndTheTopArtists() = runTest(dispatcher) {
        val random = row("random_artists")
        library.rows = { listOf(played, random) }
        library.items[random] = { listOf(album("r1")) }
        val viewModel = viewModel()
        library.items[played] = { listOf(album("a2"), album("a1")) }
        library.items[random] = { listOf(album("r2")) }
        library.topArtists = { listOf(artist) }
        changes.emit(LibraryChange.Played(inLibrary("a2")))
        advanceUntilIdle()
        assertEquals(mapOf(played to listOf("a2", "a1"), random to listOf("r1")), shown(viewModel))
        assertEquals(listOf(artist), viewModel.topArtists.value)
    }

    @Test
    fun whatNoShelfShowsIsNoReasonToReadThemAgain() = runTest(dispatcher) {
        viewModel()
        changes.emit(LibraryChange.Removed(inLibrary("elsewhere")))
        changes.emit(LibraryChange.Updated(inLibrary("elsewhere")))
        advanceUntilIdle()
        assertEquals(1, library.rowsCalls)
    }

    @Test
    fun randomPicksStayWhenSomethingIsAddedAndAreReadAfterWhatWasNotHeard() = runTest(dispatcher) {
        val random = row("random_artists")
        library.rows = { listOf(random, added) }
        library.items[random] = { listOf(album("r1")) }
        val viewModel = viewModel()
        library.items[random] = { listOf(album("r2")) }
        library.items[added] = { listOf(album("new"), album("b1")) }
        changes.emit(LibraryChange.Added(inLibrary("new")))
        advanceUntilIdle()
        assertEquals(mapOf(random to listOf("r1"), added to listOf("new", "b1")), shown(viewModel))
        changes.emit(LibraryChange.Unheard)
        advanceUntilIdle()
        assertEquals(listOf("r2"), shown(viewModel)[random])
    }

    @Test
    fun aChangeMadeHereShowsWithoutAskingForTheRowsAndLoadsOnlyWhatIsNew() = runTest(dispatcher) {
        val viewModel = viewModel()
        val more = row("forgotten")
        library.items[more] = { listOf(album("f1")) }
        library.items[played] = { error("read again") }
        library.items[added] = { error("read again") }
        val renamed = played.copy(name = "Lately")
        edited.emit(listOf(more, added, renamed))
        runCurrent()
        assertEquals(mapOf(more to listOf("f1"), added to listOf("b1"), renamed to listOf("a1")), shown(viewModel))
        assertEquals(1, library.rowsCalls)
    }

    @Test
    fun changesInARowDoNotLoadRandomPicksAnew() = runTest(dispatcher) {
        val random = row("random_artists")
        val slow = row("slow")
        library.rows = { listOf(random) }
        library.items[random] = { listOf(album("r1")) }
        library.items[slow] = {
            delay(1_000)
            listOf(album("s1"))
        }
        val viewModel = viewModel()
        library.items[random] = { listOf(album("r2")) }
        edited.emit(listOf(random, slow))
        runCurrent()
        edited.emit(listOf(slow, random))
        advanceUntilIdle()
        assertEquals(mapOf(slow to listOf("s1"), random to listOf("r1")), shown(viewModel))
    }

    @Test
    fun aLayoutChangeDuringAReloadStillReloadsEveryRow() = runTest(dispatcher) {
        val viewModel = viewModel()
        library.items[played] = {
            delay(1_000)
            listOf(album("a2"))
        }
        session.value = ready(2)
        runCurrent()
        layoutChanges.emit(Unit)
        advanceUntilIdle()

        val shelves = (viewModel.rows.value as Loadable.Ready).value
        assertEquals(Loadable.Ready(listOf(album("a2"))), shelves.first { it.row == played }.items)
    }

    @Test
    fun aChangedLayoutLoadsOnlyTheRowsThatWereNotThere() = runTest(dispatcher) {
        library.rows = { listOf(played) }
        val viewModel = viewModel()
        library.rows = { listOf(added, played) }
        library.items[played] = { listOf(album("other")) }
        layoutChanges.emit(Unit)
        runCurrent()

        assertEquals(
            Loadable.Ready(listOf(HomeShelf(added, Loadable.Ready(listOf(album("b1")))), HomeShelf(played, Loadable.Ready(listOf(album("a1")))))),
            viewModel.rows.value,
        )
    }

    @Test
    fun rowsLoadIndependently() = runTest(dispatcher) {
        library.items[played] = {
            delay(5_000)
            listOf(album("a1"))
        }
        val viewModel = viewModel()

        assertEquals(
            Loadable.Ready(listOf(HomeShelf(played, Loadable.Loading), HomeShelf(added, Loadable.Ready(listOf(album("b1")))))),
            viewModel.rows.value,
        )

        advanceTimeBy(5_001)
        assertEquals(
            Loadable.Ready(
                listOf(
                    HomeShelf(played, Loadable.Ready(listOf(album("a1")))),
                    HomeShelf(added, Loadable.Ready(listOf(album("b1")))),
                ),
            ),
            viewModel.rows.value,
        )
    }

    @Test
    fun aRowTheServerCutSaysSo() = runTest(dispatcher) {
        library.cut = added
        val shelves = (viewModel().rows.value as Loadable.Ready).value

        assertEquals(listOf(played to false, added to true), shelves.map { it.row to it.hasMore })
    }

    @Test
    fun theTopArtistsLoadAfterEveryRow() = runTest(dispatcher) {
        library.items[played] = {
            delay(5_000)
            listOf(album("a1"))
        }
        var asked = false
        library.topArtists = {
            asked = true
            listOf(artist)
        }
        val viewModel = viewModel()
        assertEquals(false, asked)

        advanceUntilIdle()
        assertEquals(listOf(artist), viewModel.topArtists.value)
    }

    @Test
    fun topArtistsThatFailLeaveHomeAsItIsAndLoadAfterAReconnect() = runTest(dispatcher) {
        library.topArtists = { throw MaException(12, "Invalid command") }
        val viewModel = viewModel()
        assertEquals(emptyList(), viewModel.topArtists.value)
        assertEquals(2, (viewModel.rows.value as Loadable.Ready).value.size)

        library.topArtists = { listOf(artist) }
        session.value = ready(2)
        runCurrent()
        library.topArtists = { throw NotConnectedException() }
        session.value = ready(3)
        runCurrent()
        assertEquals(listOf(artist), viewModel.topArtists.value)
    }

    @Test
    fun aFailedRowIsLeftOut() = runTest(dispatcher) {
        library.items[played] = { throw MaException(1, "Provider recommendations is not available") }
        val viewModel = viewModel()

        assertEquals(Loadable.Ready(listOf(HomeShelf(added, Loadable.Ready(listOf(album("b1")))))), viewModel.rows.value)
    }

    @Test
    fun anEmptyRowIsLeftOut() = runTest(dispatcher) {
        library.items[added] = { emptyList() }
        val viewModel = viewModel()

        assertEquals(Loadable.Ready(listOf(HomeShelf(played, Loadable.Ready(listOf(album("a1")))))), viewModel.rows.value)
    }

    @Test
    fun noRowsAtAllIsReadyAndEmpty() = runTest(dispatcher) {
        library.rows = { emptyList() }
        val viewModel = viewModel()

        assertEquals(Loadable.Ready(emptyList()), viewModel.rows.value)
    }

    @Test
    fun everyRowFailingShowsFailed() = runTest(dispatcher) {
        library.items[played] = { throw MaException(1, null) }
        library.items[added] = { throw NotConnectedException() }
        val viewModel = viewModel()

        assertEquals(Loadable.Failed, viewModel.rows.value)
    }

    @Test
    fun failedRowsCallShowsFailedAndRetryLoadsAgain() = runTest(dispatcher) {
        library.rows = { throw NotConnectedException() }
        val viewModel = viewModel()
        assertEquals(Loadable.Failed, viewModel.rows.value)

        library.rows = {
            delay(1_000)
            listOf(added)
        }
        viewModel.retry()
        runCurrent()
        assertEquals(Loadable.Loading, viewModel.rows.value)

        advanceUntilIdle()
        assertEquals(Loadable.Ready(listOf(HomeShelf(added, Loadable.Ready(listOf(album("b1")))))), viewModel.rows.value)
        assertEquals(2, library.rowsCalls)
    }

    @Test
    fun reloadsAfterAReconnect() = runTest(dispatcher) {
        val viewModel = viewModel()
        library.items[added] = { listOf(album("b2")) }

        session.value = SessionState.Connecting(BASE_URL, "demo", SERVER)
        runCurrent()
        assertEquals(1, library.rowsCalls)

        session.value = ready(2)
        runCurrent()
        assertEquals(2, library.rowsCalls)
        assertEquals(
            Loadable.Ready(
                listOf(
                    HomeShelf(played, Loadable.Ready(listOf(album("a1")))),
                    HomeShelf(added, Loadable.Ready(listOf(album("b2")))),
                ),
            ),
            viewModel.rows.value,
        )
    }

    @Test
    fun aReloadKeepsWhatIsShownUntilItsRowsArrive() = runTest(dispatcher) {
        val viewModel = viewModel()
        val shown = viewModel.rows.value
        library.rows = {
            delay(1_000)
            listOf(played, added)
        }

        session.value = ready(2)
        runCurrent()
        assertEquals(shown, viewModel.rows.value)
    }

    @Test
    fun failedReloadKeepsShownRows() = runTest(dispatcher) {
        val viewModel = viewModel()
        val shown = viewModel.rows.value
        library.rows = { throw NotConnectedException() }

        session.value = ready(2)
        runCurrent()
        assertEquals(shown, viewModel.rows.value)
    }

    @Test
    fun aShelfThatFailsToReloadKeepsItsItems() = runTest(dispatcher) {
        library.cut = played
        val viewModel = viewModel()
        library.items[played] = { throw NotConnectedException() }
        library.items[added] = { listOf(album("b2")) }

        session.value = ready(2)
        runCurrent()
        assertEquals(
            Loadable.Ready(
                listOf(
                    HomeShelf(played, Loadable.Ready(listOf(album("a1"))), hasMore = true),
                    HomeShelf(added, Loadable.Ready(listOf(album("b2")))),
                ),
            ),
            viewModel.rows.value,
        )
    }

    @Test
    fun aShelfThatFailsOnRetryIsLeftOut() = runTest(dispatcher) {
        val viewModel = viewModel()
        library.items[played] = { throw NotConnectedException() }

        viewModel.retry()
        runCurrent()
        assertEquals(Loadable.Ready(listOf(HomeShelf(added, Loadable.Ready(listOf(album("b1")))))), viewModel.rows.value)
    }

    @Test
    fun reconnectCancelsTheLoadInFlight() = runTest(dispatcher) {
        library.items[played] = {
            delay(5_000)
            listOf(album("stale"))
        }
        val viewModel = viewModel()
        library.items[played] = { listOf(album("a2")) }

        session.value = ready(2)
        runCurrent()
        advanceUntilIdle()
        assertEquals(
            Loadable.Ready(
                listOf(
                    HomeShelf(played, Loadable.Ready(listOf(album("a2")))),
                    HomeShelf(added, Loadable.Ready(listOf(album("b1")))),
                ),
            ),
            viewModel.rows.value,
        )
    }

    @Test
    fun aFailedLoadRetriesAfterAReconnect() = runTest(dispatcher) {
        library.rows = { throw NotConnectedException() }
        val viewModel = viewModel()
        assertEquals(Loadable.Failed, viewModel.rows.value)

        library.rows = { listOf(played) }
        session.value = ready(2)
        runCurrent()
        assertEquals(Loadable.Ready(listOf(HomeShelf(played, Loadable.Ready(listOf(album("a1")))))), viewModel.rows.value)
    }

    @Test fun theHeroSeesWhichShelvesAreStillLoading() {
        assertNull(heroShelves(Loadable.Loading))
        assertEquals(emptyList(), heroShelves(Loadable.Failed))
        assertEquals(
            listOf(HeroShelf(played.name, null), HeroShelf(added.name, listOf(album("b1")))),
            heroShelves(Loadable.Ready(listOf(HomeShelf(played, Loadable.Loading), HomeShelf(added, Loadable.Ready(listOf(album("b1"))))))),
        )
    }
}
