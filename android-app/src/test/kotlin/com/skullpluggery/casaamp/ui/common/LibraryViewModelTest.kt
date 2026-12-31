package com.skullpluggery.casaamp.ui.common

import com.skullpluggery.casaamp.core.api.MaException
import com.skullpluggery.casaamp.core.api.ServerInfo
import com.skullpluggery.casaamp.core.library.LetterStart
import com.skullpluggery.casaamp.core.library.LibraryChange
import com.skullpluggery.casaamp.core.library.LibraryKind
import com.skullpluggery.casaamp.core.library.Page
import com.skullpluggery.casaamp.core.library.SortOrder
import com.skullpluggery.casaamp.core.library.SourceChoice
import com.skullpluggery.casaamp.core.library.SourceOption
import com.skullpluggery.casaamp.core.library.inWholeRows
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType
import com.skullpluggery.casaamp.core.model.ProviderMapping
import com.skullpluggery.casaamp.core.providers.ProviderSource
import com.skullpluggery.casaamp.core.session.SessionState
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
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
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val PAGE = 96
private const val TAB_REST = 251L
private const val LETTER_REST = 81L
private const val CHANGES_REST = 1_001L
private val R = LetterStart("R", 200)

private val SERVER = ServerInfo("srv", "2.10.16", 65, "Home")

private fun ready(seq: Int) = SessionState.Ready(SERVER, "demo", seq, "https://music.example.com")

private fun itemsOf(kind: LibraryKind, offset: Int, count: Int) = (offset until offset + count).map {
    MediaItem(itemId = "$it", provider = "library", name = "${kind.path} $it", uri = "library://${kind.path}/$it", mediaType = MediaType.ALBUM)
}

private fun track(place: Int) = itemsOf(LibraryKind.TRACKS, place, 1).single()

private class FakeLibraryPages {
    val sizes = mutableMapOf(LibraryKind.ARTISTS to 24, LibraryKind.ALBUMS to 60, LibraryKind.TRACKS to 250)
    val calls = mutableListOf<Triple<LibraryKind, Int, Int>>()
    val orders = mutableListOf<SortOrder>()
    var letters = emptyList<LetterStart>()
    var letterCalls = 0
    val gone = mutableSetOf<String>()
    var failNext = false

    suspend fun letterIndex(kind: LibraryKind, order: SortOrder, liked: Boolean, source: SourceOption?): List<LetterStart> {
        letterCalls++
        return letters.takeIf { kind == LibraryKind.TRACKS && order == SortOrder.NAME_A_TO_Z }.orEmpty()
    }

    var hold: CompletableDeferred<Unit>? = null

    val likedOnly = mutableListOf<Boolean>()
    val sources = mutableListOf<String?>()
    val seeds = mutableListOf<Int?>()

    suspend fun library(kind: LibraryKind, offset: Int, limit: Int, order: SortOrder, liked: Boolean, source: SourceOption?, seed: Int?): Page<MediaItem> {
        seeds += seed
        sources += source?.key
        calls += Triple(kind, offset, limit)
        orders += order
        likedOnly += liked
        hold?.await()
        if (failNext) {
            failNext = false
            throw MaException(1, null)
        }
        val size = sizes[kind] ?: 0
        val items = itemsOf(kind, 0, size).filter { it.uri !in gone }.drop(offset).take(limit)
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
    private val offered = mutableMapOf<LibraryKind, List<SourceOption>>()
    private var storedSource: String? = null
    private val changes = MutableSharedFlow<LibraryChange>()
    private val userChanges = MutableSharedFlow<Unit>()
    private var findKinds: () -> List<LibraryKind> = { LibraryKind.entries }

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.viewModel() = LibraryViewModel(
        fetch = library::library,
        letterIndex = library::letterIndex,
        findKinds = { findKinds() },
        findSources = { kind -> offered[kind].orEmpty() },
        storedSource = storedSource,
        storeSource = { storedSource = it },
        storedOrder = { stored[it] ?: it.sorts.default },
        storeOrder = { kind, order -> stored[kind] = order },
        storedKind = lastTab,
        storeKind = { lastTab = it },
        sessionState = session,
        changes = changes,
        userChanges = userChanges,
    ).also { runCurrent() }

    @Test
    fun podcastsAreATabWithNoneInTheLibrary() = runTest(dispatcher) {
        library.sizes[LibraryKind.PODCASTS] = 0
        val viewModel = viewModel()
        assertEquals(LibraryKind.entries, viewModel.tab.value.kinds)
        viewModel.open(LibraryKind.PODCASTS)
        runCurrent()
        assertEquals(LibraryKind.PODCASTS, viewModel.tab.value.kind)
        assertTrue(viewModel.tab.value.page.endReached)
    }

    @Test
    fun whatLeavesTheLibraryLeavesItsListAndNothingElseMoves() = runTest(dispatcher) {
        lastTab = LibraryKind.ALBUMS
        library.sizes[LibraryKind.ALBUMS] = 10
        val viewModel = viewModel()
        runCurrent()
        val before = viewModel.tab.value
        val asked = library.calls.size
        changes.emit(LibraryChange.Removed(before.page.items[3]))
        runCurrent()
        assertEquals(before.page.items - before.page.items[3], viewModel.tab.value.page.items)
        assertEquals(before.load, viewModel.tab.value.load)
        assertEquals(asked, library.calls.size)
        library.gone += before.page.items[3].uri
        advanceTimeBy(CHANGES_REST)
        assertEquals(before.page.items - before.page.items[3], viewModel.tab.value.page.items)
        assertEquals(before.load, viewModel.tab.value.load)
    }

    @Test
    fun whatIsAddedShowsInTheListThatIsOpen() = runTest(dispatcher) {
        lastTab = LibraryKind.ALBUMS
        library.sizes[LibraryKind.ALBUMS] = 10
        val viewModel = viewModel()
        runCurrent()
        library.sizes[LibraryKind.ALBUMS] = 11
        val load = viewModel.tab.value.load
        changes.emit(LibraryChange.Added(viewModel.tab.value.page.items.first().copy(itemId = "new")))
        advanceTimeBy(CHANGES_REST)
        assertEquals(11, viewModel.tab.value.page.items.size)
        assertEquals(load, viewModel.tab.value.load, "the list stays where it was scrolled to")
    }

    @Test
    fun aTabThatIsNotOpenIsReadAgainWhenItIsOpenedNext() = runTest(dispatcher) {
        val viewModel = viewModel()
        viewModel.open(LibraryKind.ALBUMS)
        runCurrent()
        viewModel.open(LibraryKind.ARTISTS)
        advanceUntilIdle()
        library.sizes[LibraryKind.ALBUMS] = 61
        library.calls.clear()
        changes.emit(LibraryChange.Unheard)
        advanceTimeBy(CHANGES_REST)
        assertEquals(setOf(LibraryKind.ARTISTS), library.calls.map { it.first }.toSet())
        val gate = CompletableDeferred<Unit>().also { library.hold = it }
        viewModel.open(LibraryKind.ALBUMS)
        runCurrent()
        assertEquals(60, viewModel.tab.value.page.items.size, "what is known shows at once")
        gate.complete(Unit)
        runCurrent()
        assertEquals(61, viewModel.tab.value.page.items.size)
    }

    @Test
    fun whatIsPutBackInTheLibraryShowsThoughTheServerOnlyCallsItUpdated() = runTest(dispatcher) {
        lastTab = LibraryKind.ALBUMS
        library.sizes[LibraryKind.ALBUMS] = 10
        val viewModel = viewModel()
        library.sizes[LibraryKind.ALBUMS] = 11
        val back = itemsOf(LibraryKind.ALBUMS, 10, 1).single().copy(providerMappings = listOf(ProviderMapping("a", providerInstance = "spotify--x", inLibrary = true)))
        changes.emit(LibraryChange.Updated(back))
        advanceTimeBy(CHANGES_REST)
        assertEquals(11, viewModel.tab.value.page.items.size)
        val asked = library.calls.size
        changes.emit(LibraryChange.Updated(back.copy(year = 1999)))
        advanceTimeBy(CHANGES_REST)
        assertEquals(1999, viewModel.tab.value.page.items.last().year)
        assertEquals(asked, library.calls.size)
    }

    @Test
    fun theLikedOnesLoseWhatIsNoLongerLikedAndTakeInWhatIs() = runTest(dispatcher) {
        lastTab = LibraryKind.ALBUMS
        library.sizes[LibraryKind.ALBUMS] = 10
        val viewModel = viewModel()
        viewModel.showLikedOnly(true)
        runCurrent()
        val load = viewModel.tab.value.load
        val unliked = viewModel.tab.value.page.items[3]
        library.gone += unliked.uri
        changes.emit(LibraryChange.Liked(unliked.copy(favorite = null)))
        advanceTimeBy(CHANGES_REST)
        assertEquals(9, viewModel.tab.value.page.items.size)
        library.gone.clear()
        changes.emit(LibraryChange.Liked(unliked.copy(favorite = true)))
        advanceTimeBy(CHANGES_REST)
        assertEquals(10 to load, viewModel.tab.value.page.items.size to viewModel.tab.value.load)
    }

    @Test
    fun aNewConnectionReadsTheOpenListAgain() = runTest(dispatcher) {
        val viewModel = viewModel()
        library.sizes[LibraryKind.ARTISTS] = 23
        session.value = ready(2)
        advanceTimeBy(CHANGES_REST)
        assertEquals(23, viewModel.tab.value.page.items.size)
    }

    @Test
    fun aTabThatIsHiddenOnTheServerGivesWayToTheFirst() = runTest(dispatcher) {
        lastTab = LibraryKind.PODCASTS
        findKinds = { LibraryKind.entries - LibraryKind.PODCASTS }
        assertEquals(LibraryKind.ARTISTS, viewModel().tab.value.kind)
        assertEquals(LibraryKind.ARTISTS, lastTab)
    }

    @Test
    fun theTabsFollowWhatTheUserHidesOnTheServer() = runTest(dispatcher) {
        lastTab = LibraryKind.PODCASTS
        val viewModel = viewModel()
        findKinds = { LibraryKind.entries - LibraryKind.PODCASTS }
        userChanges.emit(Unit)
        runCurrent()
        assertEquals(LibraryKind.entries - LibraryKind.PODCASTS, viewModel.tab.value.kinds)
        assertEquals(LibraryKind.ARTISTS, viewModel.tab.value.kind)
        findKinds = { LibraryKind.entries }
        userChanges.emit(Unit)
        runCurrent()
        assertEquals(LibraryKind.entries, viewModel.tab.value.kinds)
    }

    @Test
    fun aTabStaysWhenTheLastItemOfItsKindLeavesTheLibrary() = runTest(dispatcher) {
        lastTab = LibraryKind.PODCASTS
        library.sizes[LibraryKind.PODCASTS] = 1
        val viewModel = viewModel()
        val last = viewModel.tab.value.page.items.single()
        library.gone += last.uri
        changes.emit(LibraryChange.Removed(last.copy(mediaType = MediaType.PODCAST)))
        advanceTimeBy(CHANGES_REST)
        assertEquals(emptyList(), viewModel.tab.value.page.items)
        assertEquals(LibraryKind.PODCASTS to LibraryKind.entries, viewModel.tab.value.run { kind to kinds })
    }

    @Test
    fun everyTabStaysWhileTheServerDoesNotSayAndIsAskedAboutOnTheNextConnection() = runTest(dispatcher) {
        lastTab = LibraryKind.PODCASTS
        findKinds = { throw MaException(1, null) }
        val viewModel = viewModel()
        assertEquals(LibraryKind.PODCASTS, viewModel.tab.value.kind)
        assertEquals(LibraryKind.entries, viewModel.tab.value.kinds)
        findKinds = { LibraryKind.entries - LibraryKind.AUDIOBOOKS }
        session.value = ready(2)
        runCurrent()
        assertEquals(LibraryKind.entries - LibraryKind.AUDIOBOOKS, viewModel.tab.value.kinds)
    }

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
        assertTab(LibraryKind.TRACKS, itemsOf(LibraryKind.TRACKS, 0, 2 * PAGE), viewModel.tab.value)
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
            listOf(0, PAGE, 2 * PAGE).map { Triple(LibraryKind.ARTISTS, it, PAGE) },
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
    fun onlyATabThatWasGoneToIsRemembered() = runTest(dispatcher) {
        val kept = mutableListOf<LibraryKind>()
        val viewModel = LibraryViewModel(
            library::library, library::letterIndex, { LibraryKind.entries }, { emptyList() }, { it.sorts.default }, { _, _ -> }, null, {}, LibraryKind.ARTISTS, kept::add, session,
        )
        runCurrent()
        viewModel.select(LibraryKind.TRACKS)
        advanceTimeBy(100)
        viewModel.leave()
        advanceTimeBy(TAB_REST)
        assertEquals(emptyList(), kept)
        assertEquals(1, library.calls.size)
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
        assertTab(LibraryKind.ARTISTS, itemsOf(LibraryKind.ARTISTS, 0, PAGE), viewModel.tab.value)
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

    private fun TestScope.tracksWithLetters(): LibraryViewModel {
        library.letters = listOf(LetterStart("A", 0), LetterStart("R", 200))
        return viewModel().also {
            it.open(LibraryKind.TRACKS)
            runCurrent()
        }
    }

    @Test
    fun aLetterOpensTheListThereAndItGrowsBothWays() = runTest(dispatcher) {
        val viewModel = tracksWithLetters()
        assertEquals(listOf("A", "R"), listOf("A", "R").filter(viewModel.tab.value.letters::offers))

        assertNull(viewModel.jumpTo(R))
        advanceTimeBy(LETTER_REST)
        val tab = viewModel.tab.value
        assertEquals(Triple(1, 200, 176), Triple(tab.load, tab.from, tab.page.start))
        assertTab(LibraryKind.TRACKS, itemsOf(LibraryKind.TRACKS, 176, 74), tab)

        viewModel.loadBefore()
        runCurrent()
        assertTab(LibraryKind.TRACKS, itemsOf(LibraryKind.TRACKS, 80, 170), viewModel.tab.value)

        viewModel.toTop()
        runCurrent()
        assertTab(LibraryKind.TRACKS, itemsOf(LibraryKind.TRACKS, 0, PAGE), viewModel.tab.value)
        assertEquals(0, viewModel.tab.value.from)
        assertTrue(viewModel.tab.value.letters.offers("R"))
    }

    @Test
    fun aLoadedLetterIsShownInTheListThatIsThere() = runTest(dispatcher) {
        val viewModel = tracksWithLetters()
        val calls = library.calls.size
        assertEquals(track(0), viewModel.jumpTo(LetterStart("A", 0)))
        assertEquals(track(40), viewModel.jumpTo(LetterStart("D", 40)))
        advanceTimeBy(LETTER_REST)
        assertEquals(calls to 0, library.calls.size to viewModel.tab.value.load)
    }

    @Test
    fun lettersPassedOnTheWayAreNotLoaded() = runTest(dispatcher) {
        val viewModel = tracksWithLetters()
        val calls = library.calls.size
        assertNull(viewModel.jumpTo(LetterStart("Q", 150)))
        assertNull(viewModel.jumpTo(R))
        advanceTimeBy(LETTER_REST)
        assertEquals(calls + 1 to 200, library.calls.size to viewModel.tab.value.from)

        assertNull(viewModel.jumpTo(LetterStart("A", 0)))
        assertEquals(track(200), viewModel.jumpTo(R))
        advanceTimeBy(LETTER_REST)
        assertEquals(200, viewModel.tab.value.from)
    }

    @Test
    fun aListOpenedAtALetterHasNoGapsInAnyWindow() = runTest(dispatcher) {
        (2..12).forEach { columns ->
            val viewModel = tracksWithLetters()
            fun shown() = viewModel.tab.value.page.inWholeRows(columns)
            assertNull(viewModel.jumpTo(R))
            advanceTimeBy(LETTER_REST)
            assertTrue(shown().start <= 200 - 200 % columns, "the letter's row is whole in $columns columns")
            repeat(3) {
                viewModel.loadBefore()
                runCurrent()
            }
            assertEquals(itemsOf(LibraryKind.TRACKS, 0, 250), shown().items)
        }
    }

    @Test
    fun aPickedLetterStaysOnItsItemWhenMoreIsLoadedInFront() = runTest(dispatcher) {
        val viewModel = tracksWithLetters()
        viewModel.jumpTo(R)
        advanceTimeBy(LETTER_REST)
        val picked = viewModel.jumpTo(R)
        viewModel.loadBefore()
        runCurrent()
        assertEquals(track(200), picked)
        assertEquals(120, viewModel.tab.value.page.items.indexOf(picked), "96 came in front of it")
    }

    @Test
    fun aListThatGivesWayToALetterKeepsItsPlaceMeanwhile() = runTest(dispatcher) {
        val viewModel = tracksWithLetters()
        viewModel.jumpTo(R)
        advanceTimeBy(LETTER_REST)
        library.hold = CompletableDeferred()
        viewModel.jumpTo(LetterStart("A", 0))
        advanceTimeBy(LETTER_REST)
        val calls = library.calls.size
        val tab = viewModel.tab.value
        assertEquals(true to 176, tab.reloading to tab.page.start)
        viewModel.loadBefore()
        runCurrent()
        assertEquals(calls, library.calls.size)
    }

    @Test
    fun aRandomListKeepsItsSeedUntilItIsChosenOrOpenedAgain() = runTest(dispatcher) {
        library.sizes[LibraryKind.ARTISTS] = 250
        val viewModel = viewModel()
        viewModel.sort(SortOrder.RANDOM)
        runCurrent()
        viewModel.loadMore()
        runCurrent()
        viewModel.sort(SortOrder.RANDOM)
        runCurrent()
        viewModel.select(LibraryKind.ALBUMS)
        advanceTimeBy(TAB_REST)
        viewModel.select(LibraryKind.ARTISTS)
        advanceTimeBy(TAB_REST)

        val seeds = library.seeds.filterNotNull()
        assertEquals(4, seeds.size)
        assertEquals(seeds[0], seeds[1])
        assertEquals(3, seeds.distinct().size)
        assertTrue(viewModel.tab.value.letters.isEmpty)
    }

    @Test
    fun randomIsOfferedFrom211() = runTest(dispatcher) {
        val viewModel = viewModel()
        assertFalse(SortOrder.RANDOM in viewModel.tab.value.orders)
        session.value = SessionState.Ready(SERVER.copy(serverVersion = "2.11.0"), "demo", 2, "https://music.example.com")
        runCurrent()
        assertTrue(SortOrder.RANDOM in viewModel.tab.value.orders)
    }

    @Test
    fun aJumpUsesTheIndexOfNow() = runTest(dispatcher) {
        val viewModel = tracksWithLetters()
        library.letters = listOf(LetterStart("A", 0), LetterStart("R", 216))
        assertNull(viewModel.jumpTo(R))
        advanceTimeBy(LETTER_REST)
        assertEquals(216, viewModel.tab.value.from)
    }

    @Test
    fun anotherOrderAfterAJumpStartsAtTheTopWithoutLetters() = runTest(dispatcher) {
        val viewModel = tracksWithLetters()
        assertNull(viewModel.jumpTo(R))
        advanceTimeBy(LETTER_REST)
        viewModel.sort(SortOrder.ARTIST)
        runCurrent()
        assertTab(LibraryKind.TRACKS, itemsOf(LibraryKind.TRACKS, 0, PAGE), viewModel.tab.value)
        assertTrue(viewModel.tab.value.letters.isEmpty)
    }

    @Test
    fun theLikedOnesOfATabStayChosenInAnotherOrder() = runTest(dispatcher) {
        val viewModel = viewModel()
        viewModel.showLikedOnly(true)
        runCurrent()
        assertTrue(viewModel.tab.value.likedOnly)
        viewModel.sort(SortOrder.RECENTLY_ADDED)
        runCurrent()
        viewModel.open(LibraryKind.ALBUMS)
        runCurrent()
        assertFalse(viewModel.tab.value.likedOnly)
        assertEquals(listOf(false, true, true, false), library.likedOnly)
    }

    @Test
    fun aSourceNarrowsTheTabsThatHaveIt() = runTest(dispatcher) {
        val options = listOf("filesystem--x", "spotify").map { SourceOption(it, ProviderSource(it, null), listOf(it)) }
        offered[LibraryKind.ARTISTS] = options
        offered[LibraryKind.ALBUMS] = options
        val viewModel = viewModel()
        assertEquals(options, viewModel.tab.value.source.options)

        viewModel.showSource("spotify")
        runCurrent()
        assertEquals("spotify", storedSource)
        assertEquals(options.last(), viewModel.tab.value.source.current)
        viewModel.open(LibraryKind.ALBUMS)
        runCurrent()
        viewModel.open(LibraryKind.PLAYLISTS)
        runCurrent()
        assertEquals(listOf(null, "spotify", "spotify", null), library.sources)
        assertEquals(SourceChoice(), viewModel.tab.value.source)
        assertEquals("spotify", storedSource)
    }

    @Test
    fun aStoredSourceNarrowsTheFirstPage() = runTest(dispatcher) {
        storedSource = "spotify"
        offered[LibraryKind.ARTISTS] = listOf("filesystem--x", "spotify").map { SourceOption(it, ProviderSource(it, null), listOf(it)) }
        viewModel()
        assertEquals(listOf<String?>("spotify"), library.sources)
    }

    @Test
    fun aListOnOnePageIsNotAskedForLetters() = runTest(dispatcher) {
        viewModel()
        assertEquals(0, library.letterCalls)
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
