package com.skullpluggery.casaamp.ui.common

import com.skullpluggery.casaamp.core.api.MaException
import com.skullpluggery.casaamp.core.api.ServerInfo
import com.skullpluggery.casaamp.core.library.LibraryKind
import com.skullpluggery.casaamp.core.library.Page
import com.skullpluggery.casaamp.core.library.SortOrder
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType
import com.skullpluggery.casaamp.core.session.SessionState
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private const val PAGE = 100
private const val TAB_REST = 251L

private val SERVER = ServerInfo("srv", "2.10.16", 65, "Home")

private fun ready(seq: Int) = SessionState.Ready(SERVER, "demo", seq, "https://music.example.com")

private fun itemsOf(kind: LibraryKind, offset: Int, count: Int) = (offset until offset + count).map {
    MediaItem(itemId = "$it", provider = "library", name = "${kind.path} $it", uri = "library://${kind.path}/$it", mediaType = MediaType.ALBUM)
}

private class FakeLibraryPages {
    val sizes = mutableMapOf(LibraryKind.ARTISTS to 24, LibraryKind.ALBUMS to 60, LibraryKind.TRACKS to 250)
    val calls = mutableListOf<Triple<LibraryKind, Int, Int>>()
    val orders = mutableListOf<SortOrder>()
    var failNext = false
    var hold: CompletableDeferred<Unit>? = null

    suspend fun library(kind: LibraryKind, offset: Int, limit: Int, order: SortOrder): Page<MediaItem> {
        calls += Triple(kind, offset, limit)
        orders += order
        hold?.await()
        if (failNext) {
            failNext = false
            throw MaException(1, null)
        }
        val size = sizes[kind] ?: 0
        val items = itemsOf(kind, offset, (size - offset).coerceIn(0, limit))
        return Page(items, items.size)
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class LibraryViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val library = FakeLibraryPages()
    private val session = MutableStateFlow<SessionState>(ready(1))
    private val stored = mutableMapOf<LibraryKind, SortOrder>()
    private var lastTab = LibraryKind.ARTISTS

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.viewModel() = LibraryViewModel(
        fetch = library::library,
        storedOrder = { stored[it] ?: it.sorts.default },
        storeOrder = { kind, order -> stored[kind] = order },
        storedKind = lastTab,
        storeKind = { lastTab = it },
        sessionState = session,
    ).also { runCurrent() }

    @Test
    fun eachKindHasItsOwnList() = runTest(dispatcher) {
        val viewModel = viewModel()
        assertTab(LibraryKind.ARTISTS, itemsOf(LibraryKind.ARTISTS, 0, 24), viewModel.tab.value)

        viewModel.select(LibraryKind.ALBUMS)
        advanceTimeBy(TAB_REST)
        assertTab(LibraryKind.ALBUMS, itemsOf(LibraryKind.ALBUMS, 0, 60), viewModel.tab.value)
        assertEquals(listOf(Triple(LibraryKind.ARTISTS, 0, PAGE), Triple(LibraryKind.ALBUMS, 0, PAGE)), library.calls)
    }

    @Test
    fun switchingKindsKeepsEachListsItems() = runTest(dispatcher) {
        val viewModel = viewModel()
        viewModel.select(LibraryKind.TRACKS)
        advanceTimeBy(TAB_REST)
        viewModel.loadMore()
        runCurrent()

        viewModel.select(LibraryKind.ARTISTS)
        advanceTimeBy(TAB_REST)
        assertTab(LibraryKind.ARTISTS, itemsOf(LibraryKind.ARTISTS, 0, 24), viewModel.tab.value)

        viewModel.select(LibraryKind.TRACKS)
        advanceTimeBy(TAB_REST)
        assertTab(LibraryKind.TRACKS, itemsOf(LibraryKind.TRACKS, 0, 200), viewModel.tab.value)
        assertEquals(3, library.calls.size)
    }

    @Test
    fun loadMoreGoesThroughThePagedList() = runTest(dispatcher) {
        library.sizes[LibraryKind.ARTISTS] = 250
        val viewModel = viewModel()

        viewModel.loadMore()
        runCurrent()
        viewModel.loadMore()
        runCurrent()
        viewModel.loadMore()
        runCurrent()

        assertEquals(
            listOf(0, 100, 200).map { Triple(LibraryKind.ARTISTS, it, PAGE) },
            library.calls,
        )
        val page = viewModel.tab.value.page
        assertEquals(itemsOf(LibraryKind.ARTISTS, 0, 250), page.items)
        assertTrue(page.endReached)
    }

    @Test
    fun failedFirstPageCanBeRetried() = runTest(dispatcher) {
        library.failNext = true
        val viewModel = viewModel()
        assertTrue(viewModel.tab.value.page.failed)
        assertEquals(emptyList(), viewModel.tab.value.page.items)

        viewModel.loadMore()
        runCurrent()
        assertTab(LibraryKind.ARTISTS, itemsOf(LibraryKind.ARTISTS, 0, 24), viewModel.tab.value)
        assertEquals(false, viewModel.tab.value.page.failed)
    }

    @Test
    fun aFailedLoadRetriesAfterAReconnect() = runTest(dispatcher) {
        library.failNext = true
        val viewModel = viewModel()
        assertTrue(viewModel.tab.value.page.failed)

        session.value = SessionState.Connecting("https://music.example.com", "demo", SERVER)
        runCurrent()
        assertEquals(1, library.calls.size)

        session.value = ready(2)
        runCurrent()
        assertTab(LibraryKind.ARTISTS, itemsOf(LibraryKind.ARTISTS, 0, 24), viewModel.tab.value)
        assertEquals(2, library.calls.size)

        session.value = ready(3)
        runCurrent()
        assertEquals(2, library.calls.size)
    }

    @Test
    fun aTabLoadsOnlyOnceFocusRestsOnIt() = runTest(dispatcher) {
        val viewModel = viewModel()
        viewModel.select(LibraryKind.ALBUMS)
        advanceTimeBy(249)
        assertEquals(LibraryKind.ALBUMS, viewModel.tab.value.kind)
        assertEquals(listOf(Triple(LibraryKind.ARTISTS, 0, PAGE)), library.calls)

        advanceTimeBy(2)
        assertEquals(listOf(Triple(LibraryKind.ARTISTS, 0, PAGE), Triple(LibraryKind.ALBUMS, 0, PAGE)), library.calls)
    }

    @Test
    fun crossingTabsQuicklyLoadsOnlyWhereFocusRests() = runTest(dispatcher) {
        val viewModel = viewModel()
        listOf(LibraryKind.ALBUMS, LibraryKind.PLAYLISTS, LibraryKind.TRACKS).forEach {
            viewModel.select(it)
            advanceTimeBy(100)
        }
        advanceTimeBy(TAB_REST)
        assertEquals(listOf(LibraryKind.ARTISTS, LibraryKind.TRACKS), library.calls.map { it.first })
    }

    @Test
    fun theTabFocusRestedOnIsOpenedNextTime() = runTest(dispatcher) {
        val viewModel = viewModel()
        viewModel.select(LibraryKind.ALBUMS)
        advanceTimeBy(100)
        assertEquals(LibraryKind.ARTISTS, lastTab)
        viewModel.select(LibraryKind.TRACKS)
        advanceTimeBy(TAB_REST)
        assertEquals(LibraryKind.TRACKS, lastTab)
        assertEquals(LibraryKind.TRACKS, viewModel().tab.value.kind)
    }

    @Test
    fun openingATabLoadsAtOnce() = runTest(dispatcher) {
        val viewModel = viewModel()
        viewModel.select(LibraryKind.ALBUMS)
        viewModel.open(LibraryKind.ALBUMS)
        runCurrent()
        assertTab(LibraryKind.ALBUMS, itemsOf(LibraryKind.ALBUMS, 0, 60), viewModel.tab.value)
        advanceTimeBy(TAB_REST)
        assertEquals(2, library.calls.size)
    }

    @Test
    fun aNewOrderKeepsTheOldItemsUntilItsOwnArrive() = runTest(dispatcher) {
        val viewModel = viewModel()
        val hold = CompletableDeferred<Unit>()
        library.hold = hold
        viewModel.sort(SortOrder.MOST_PLAYED)
        runCurrent()
        assertTab(LibraryKind.ARTISTS, itemsOf(LibraryKind.ARTISTS, 0, 24), viewModel.tab.value)
        assertTrue(viewModel.tab.value.reloading)
        assertTrue(viewModel.tab.value.page.endReached)
        assertEquals(SortOrder.MOST_PLAYED, viewModel.tab.value.order)
        assertEquals(0, viewModel.tab.value.load)

        hold.complete(Unit)
        runCurrent()
        assertFalse(viewModel.tab.value.reloading)
        assertEquals(1, viewModel.tab.value.load)
        assertEquals(listOf(SortOrder.NAME_A_TO_Z, SortOrder.MOST_PLAYED), library.orders)
        assertEquals(mapOf(LibraryKind.ARTISTS to SortOrder.MOST_PLAYED), stored)
    }

    @Test
    fun aPageOfTheOrderBeforeNeverLandsInTheNewList() = runTest(dispatcher) {
        library.sizes[LibraryKind.ARTISTS] = 250
        val viewModel = viewModel()
        val hold = CompletableDeferred<Unit>()
        library.hold = hold
        viewModel.loadMore()
        library.hold = null
        viewModel.sort(SortOrder.RECENTLY_ADDED)
        runCurrent()
        hold.complete(Unit)
        runCurrent()
        assertTab(LibraryKind.ARTISTS, itemsOf(LibraryKind.ARTISTS, 0, 100), viewModel.tab.value)
    }

    @Test
    fun eachTabKeepsItsOwnOrder() = runTest(dispatcher) {
        stored[LibraryKind.ALBUMS] = SortOrder.NEWEST_FIRST
        val viewModel = viewModel()
        viewModel.open(LibraryKind.ALBUMS)
        runCurrent()
        assertEquals(SortOrder.NEWEST_FIRST, viewModel.tab.value.order)
        assertEquals(listOf(SortOrder.NAME_A_TO_Z, SortOrder.NEWEST_FIRST), library.orders)
        viewModel.sort(SortOrder.NEWEST_FIRST)
        runCurrent()
        assertEquals(2, library.calls.size)
    }

    @Test
    fun aTabInAnOrderThatPlaybackChangesIsReadAgainWhenComeBackTo() = runTest(dispatcher) {
        stored[LibraryKind.ALBUMS] = SortOrder.RECENTLY_PLAYED
        val viewModel = viewModel()
        fun rest(kind: LibraryKind) {
            viewModel.select(kind)
            advanceTimeBy(TAB_REST)
        }
        rest(LibraryKind.ALBUMS)
        rest(LibraryKind.ALBUMS)
        assertEquals(2, library.calls.size)
        rest(LibraryKind.ARTISTS)
        viewModel.select(LibraryKind.ALBUMS)
        runCurrent()
        assertTrue(viewModel.tab.value.reloading)
        advanceTimeBy(TAB_REST)
        assertFalse(viewModel.tab.value.reloading)
        assertTab(LibraryKind.ALBUMS, itemsOf(LibraryKind.ALBUMS, 0, 60), viewModel.tab.value)
        assertEquals(listOf(LibraryKind.ARTISTS, LibraryKind.ALBUMS, LibraryKind.ALBUMS), library.calls.map { it.first })
    }

    @Test
    fun aNewOrderThatFailsSaysSo() = runTest(dispatcher) {
        val viewModel = viewModel()
        library.failNext = true
        viewModel.sort(SortOrder.MOST_PLAYED)
        runCurrent()
        assertTrue(viewModel.tab.value.page.failed)
        assertEquals(emptyList(), viewModel.tab.value.page.items)
    }
}

private fun assertTab(kind: LibraryKind, items: List<MediaItem>, tab: LibraryTab) {
    assertEquals(kind, tab.kind)
    assertEquals(items, tab.page.items)
}
