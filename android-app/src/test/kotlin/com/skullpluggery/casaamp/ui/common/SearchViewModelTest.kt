package com.skullpluggery.casaamp.ui.common

import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.snapshots.Snapshot
import androidx.lifecycle.SavedStateHandle
import com.skullpluggery.casaamp.core.api.MaException
import com.skullpluggery.casaamp.core.api.NotConnectedException
import com.skullpluggery.casaamp.core.api.ServerInfo
import com.skullpluggery.casaamp.core.library.LibraryChange
import com.skullpluggery.casaamp.core.library.SearchResults
import com.skullpluggery.casaamp.core.library.SourceOption
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType
import com.skullpluggery.casaamp.core.providers.ProviderSource
import com.skullpluggery.casaamp.core.session.SessionState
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
import kotlin.test.assertNull

private val SERVER = ServerInfo("srv", "2.10.16", 65, "Home")

private fun ready(seq: Int) = SessionState.Ready(SERVER, "demo", seq, "https://music.example.com")

private fun resultsFor(query: String) = SearchResults(
    artists = listOf(MediaItem(itemId = query, provider = "library", name = query, mediaType = MediaType.ARTIST)),
    albums = emptyList(),
    tracks = emptyList(),
    playlists = emptyList(),
    radio = emptyList(),
)

private fun answered(query: String) = Loadable.Ready(SearchAnswer(query, resultsFor(query)))

@OptIn(ExperimentalCoroutinesApi::class)
class SearchViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val calls = mutableListOf<String>()
    private var answer: suspend (String) -> SearchResults = { resultsFor(it) }
    private val session = MutableStateFlow<SessionState>(ready(1))
    private val changes = MutableSharedFlow<LibraryChange>()
    private val recent = MutableStateFlow(emptyList<String>())
    private val options = listOf(SourceOption("library", null), SourceOption("spotify", ProviderSource("Spotify", null), listOf("spotify--1")))
    private val offered = MutableSharedFlow<List<SourceOption>>(replay = 1)
    private val sources = mutableListOf<String?>()
    private var storedSource: String? = null
    private var saved = SavedStateHandle()

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.viewModel() = SearchViewModel(
        search = { query, source ->
            calls += query
            sources += source?.key
            answer(query)
        },
        sources = offered,
        storedSource = storedSource,
        storeSource = { storedSource = it },
        recentSearches = recent,
        remember = { recent.value = listOf(it) + recent.value },
        forgetAll = { recent.value = emptyList() },
        sessionState = session,
        saved = saved,
        changes = changes,
    ).also { runCurrent() }

    // No recomposer runs in a unit test, so the edit is announced to snapshot observers by hand.
    private fun TestScope.type(viewModel: SearchViewModel, text: String) {
        viewModel.query.setTextAndPlaceCursorAtEnd(text)
        Snapshot.sendApplyNotifications()
        runCurrent()
    }

    @Test
    fun searchesAfterTypingPauses() = runTest(dispatcher) {
        val viewModel = viewModel()

        type(viewModel, "la")
        advanceTimeBy(300)
        type(viewModel, "lan")
        advanceTimeBy(399)
        assertEquals(emptyList(), calls)
        assertNull(viewModel.results.value)

        advanceTimeBy(2)
        assertEquals(listOf("lan"), calls)
        assertEquals(answered("lan"), viewModel.results.value)
    }

    @Test
    fun resultsFollowTheLibrary() = runTest(dispatcher) {
        fun found(provider: String, name: String = "lan") = resultsFor("lan").copy(
            artists = listOf(MediaItem(itemId = "1", provider = provider, name = name, uri = "$provider://artist/1", mediaType = MediaType.ARTIST)),
        )
        answer = { found("library") }
        val viewModel = viewModel()
        type(viewModel, "lan")
        advanceUntilIdle()
        changes.emit(LibraryChange.Updated(found("library", "Renamed").artists.single()))
        runCurrent()
        assertEquals(Loadable.Ready(SearchAnswer("lan", found("library", "Renamed"))), viewModel.results.value)

        answer = { found("spotify--1") }
        changes.emit(LibraryChange.Removed(found("library").artists.single()))
        runCurrent()
        assertEquals(emptyList(), viewModel.shown.value?.results?.artists)
        advanceUntilIdle()
        assertEquals(Loadable.Ready(SearchAnswer("lan", found("spotify--1"))), viewModel.results.value, "the service still has it")
        assertEquals(2, calls.size)
        assertEquals(emptyList(), recent.value)
    }

    @Test
    fun theTypedTextOutlivesTheProcessAndIsSearchedAgain() = runTest(dispatcher) {
        type(viewModel(), "lan")
        advanceUntilIdle()

        saved = SavedStateHandle(saved.keys().associateWith { saved.get<Any?>(it) })
        val restored = viewModel()
        assertEquals("lan", restored.query.text.toString())
        advanceUntilIdle()
        assertEquals(answered("lan"), restored.results.value)
        assertEquals(listOf("lan", "lan"), calls)
        assertEquals(emptyList(), recent.value)
    }

    @Test
    fun clearedTextStaysClearedInANewProcess() = runTest(dispatcher) {
        val viewModel = viewModel()
        type(viewModel, "lan")
        type(viewModel, "")

        saved = SavedStateHandle(saved.keys().associateWith { saved.get<Any?>(it) })
        assertEquals("", viewModel().query.text.toString())
    }

    @Test
    fun searchKeySearchesAtOnce() = runTest(dispatcher) {
        val viewModel = viewModel()

        viewModel.query.setTextAndPlaceCursorAtEnd("lan")
        viewModel.searchNow()
        runCurrent()
        assertEquals(listOf("lan"), calls)
        assertEquals(answered("lan"), viewModel.results.value)

        Snapshot.sendApplyNotifications()
        advanceUntilIdle()
        assertEquals(listOf("lan"), calls)
        assertEquals(answered("lan"), viewModel.results.value)
    }

    @Test
    fun shortQueryDoesNotSearch() = runTest(dispatcher) {
        val viewModel = viewModel()

        type(viewModel, "l")
        advanceTimeBy(1_000)
        type(viewModel, "  l ")
        advanceUntilIdle()

        assertEquals(emptyList(), calls)
        assertNull(viewModel.results.value)
    }

    @Test
    fun clearingTextClearsResults() = runTest(dispatcher) {
        val viewModel = viewModel()
        type(viewModel, "lan")
        advanceUntilIdle()
        assertEquals(answered("lan"), viewModel.results.value)

        type(viewModel, "")
        assertNull(viewModel.results.value)
        advanceUntilIdle()
        assertEquals(listOf("lan"), calls)
    }

    @Test
    fun clearingDuringASearchCancelsIt() = runTest(dispatcher) {
        answer = { query ->
            delay(2_000)
            resultsFor(query)
        }
        val viewModel = viewModel()
        type(viewModel, "lan")
        advanceTimeBy(500)
        assertEquals(Loadable.Loading, viewModel.results.value)

        type(viewModel, "")
        assertNull(viewModel.results.value)
        advanceUntilIdle()
        assertNull(viewModel.results.value)
        assertEquals(listOf("lan"), calls)
    }

    @Test
    fun slowEarlierReplyNeverReplacesLaterOne() = runTest(dispatcher) {
        answer = { query ->
            delay(if (query == "lan") 2_000 else 100)
            resultsFor(query)
        }
        val viewModel = viewModel()

        type(viewModel, "lan")
        advanceTimeBy(401)
        assertEquals(Loadable.Loading, viewModel.results.value)

        type(viewModel, "lant")
        advanceTimeBy(501)
        assertEquals(answered("lant"), viewModel.results.value)

        advanceUntilIdle()
        assertEquals(answered("lant"), viewModel.results.value)
        assertEquals(listOf("lan", "lant"), calls)
    }

    @Test
    fun anAnswerForTextThatHasChangedIsNeverShownAsCurrent() = runTest(dispatcher) {
        answer = { query ->
            delay(100)
            resultsFor(query)
        }
        val viewModel = viewModel()
        type(viewModel, "que")
        advanceTimeBy(450)
        type(viewModel, "quee")
        advanceTimeBy(399)
        assertEquals(Loadable.Loading, viewModel.results.value)
        assertNull(viewModel.shown.value)
        advanceUntilIdle()
        assertEquals(answered("quee"), viewModel.results.value)
        type(viewModel, "queen")
        assertEquals(Loadable.Loading, viewModel.results.value)
    }

    @Test
    fun typingAwayFromAndBackToAFailedQueryTriesAgainButToAnAnsweredOneDoesNot() = runTest(dispatcher) {
        answer = { throw MaException(1, null) }
        val viewModel = viewModel()
        type(viewModel, "lan")
        advanceUntilIdle()
        answer = { resultsFor(it) }
        repeat(2) {
            type(viewModel, "lant")
            advanceTimeBy(100)
            type(viewModel, "lan")
            advanceUntilIdle()
            assertEquals(answered("lan"), viewModel.results.value)
        }
        assertEquals(listOf("lan", "lan"), calls)
    }

    @Test
    fun failureShowsFailedAndRetrySearchesAgain() = runTest(dispatcher) {
        answer = { throw MaException(1, null) }
        val viewModel = viewModel()
        type(viewModel, "lan")
        advanceUntilIdle()
        assertEquals(Loadable.Failed, viewModel.results.value)

        answer = { throw NotConnectedException() }
        viewModel.retry()
        advanceUntilIdle()
        assertEquals(Loadable.Failed, viewModel.results.value)

        answer = { query ->
            delay(100)
            resultsFor(query)
        }
        viewModel.retry()
        runCurrent()
        assertEquals(Loadable.Loading, viewModel.results.value)

        advanceUntilIdle()
        assertEquals(answered("lan"), viewModel.results.value)
        assertEquals(listOf("lan", "lan", "lan"), calls)
    }

    @Test
    fun aFailedLoadRetriesAfterAReconnect() = runTest(dispatcher) {
        answer = { throw NotConnectedException() }
        val viewModel = viewModel()
        type(viewModel, "lan")
        advanceUntilIdle()
        assertEquals(Loadable.Failed, viewModel.results.value)

        answer = { resultsFor(it) }
        session.value = SessionState.Connecting("https://music.example.com", "demo", SERVER)
        runCurrent()
        assertEquals(listOf("lan"), calls)

        session.value = ready(2)
        advanceUntilIdle()
        assertEquals(answered("lan"), viewModel.results.value)

        assertEquals(listOf("lan", "lan"), calls)

        answer = { throw NotConnectedException() }
        session.value = ready(3)
        advanceUntilIdle()
        assertEquals(answered("lan"), viewModel.results.value, "what shows stays when it cannot be read again")
        assertEquals(emptyList(), viewModel.recent.value)
    }

    @Test
    fun theShownAnswerStaysWhileTheNextSearchLoadsOrFails() = runTest(dispatcher) {
        val viewModel = viewModel()
        type(viewModel, "lan")
        advanceUntilIdle()
        assertEquals(SearchAnswer("lan", resultsFor("lan")), viewModel.shown.value)

        answer = { query ->
            delay(100)
            throw MaException(1, query)
        }
        type(viewModel, "lant")
        advanceTimeBy(450)
        assertEquals(Loadable.Loading, viewModel.results.value)
        assertEquals(SearchAnswer("lan", resultsFor("lan")), viewModel.shown.value)
        advanceUntilIdle()
        assertEquals(Loadable.Failed, viewModel.results.value)
        assertEquals(SearchAnswer("lan", resultsFor("lan")), viewModel.shown.value)

        type(viewModel, "l")
        advanceUntilIdle()
        assertNull(viewModel.shown.value)
    }

    @Test
    fun onlyASearchThatWasMeantIsRemembered() = runTest(dispatcher) {
        val viewModel = viewModel()
        type(viewModel, "lan")
        advanceUntilIdle()
        assertEquals(emptyList(), viewModel.recent.value)

        viewModel.resultOpened()
        runCurrent()
        assertEquals(listOf("lan"), viewModel.recent.value)

        type(viewModel, "lantern")
        viewModel.searchNow()
        advanceUntilIdle()
        assertEquals(listOf("lantern", "lan"), viewModel.recent.value)

        answer = { SearchResults(emptyList(), emptyList(), emptyList(), emptyList(), emptyList()) }
        type(viewModel, "zzyzx")
        viewModel.searchNow()
        advanceUntilIdle()
        assertEquals(listOf("lantern", "lan"), viewModel.recent.value)

        viewModel.clearRecent()
        runCurrent()
        assertEquals(emptyList(), viewModel.recent.value)
    }

    @Test
    fun choosingASourceSearchesItAtOnce() = runTest(dispatcher) {
        offered.emit(options)
        val viewModel = viewModel()
        type(viewModel, "lan")
        advanceUntilIdle()

        viewModel.showSource("spotify")
        runCurrent()
        assertEquals("spotify", storedSource)
        assertEquals(options.last(), viewModel.source.value.current)
        assertEquals(Loadable.Ready(SearchAnswer("lan", resultsFor("lan"), "spotify")), viewModel.results.value)
        viewModel.showSource("spotify")
        viewModel.showSource(null)
        advanceUntilIdle()
        assertEquals(listOf(null, "spotify", null), sources)
        assertEquals(emptyList(), recent.value)
    }

    @Test
    fun choosingASourceWithoutASearchOnlyStoresIt() = runTest(dispatcher) {
        offered.emit(options)
        val viewModel = viewModel()
        viewModel.showSource("library")
        advanceUntilIdle()
        assertEquals("library", storedSource)
        assertEquals(emptyList(), calls)
        assertNull(viewModel.results.value)
    }

    @Test
    fun aStoredSourceWaitsForTheSourcesAndMeansAllOnceItIsGone() = runTest(dispatcher) {
        storedSource = "spotify"
        val viewModel = viewModel()
        type(viewModel, "lan")
        advanceUntilIdle()
        assertEquals(Loadable.Loading, viewModel.results.value)
        assertEquals(emptyList(), calls)
        offered.emit(options)
        advanceUntilIdle()
        assertEquals(listOf<String?>("spotify"), sources)

        offered.emit(options.take(1))
        viewModel.searchNow()
        advanceUntilIdle()
        assertEquals(listOf("spotify", null), sources)
        assertEquals("spotify", storedSource)
    }

    @Test
    fun aSpokenSearchReplacesTheTextAndIsRememberedLikeASubmittedOne() = runTest(dispatcher) {
        val viewModel = viewModel()
        type(viewModel, "lan")
        advanceUntilIdle()
        viewModel.searchFor("quiet lantern")
        Snapshot.sendApplyNotifications()
        advanceUntilIdle()
        assertEquals("quiet lantern", viewModel.query.text.toString())
        assertEquals(answered("quiet lantern"), viewModel.results.value)
        assertEquals(listOf("lan", "quiet lantern"), calls)
        assertEquals(listOf("quiet lantern"), viewModel.recent.value)
    }

    @Test
    fun aRecentSearchRunsAtOnceAndOnlyOnce() = runTest(dispatcher) {
        recent.value = listOf("lan")
        val viewModel = viewModel()
        viewModel.searchFor("lan")
        runCurrent()
        assertEquals(answered("lan"), viewModel.results.value)
        assertEquals("lan", viewModel.query.text.toString())
        Snapshot.sendApplyNotifications()
        advanceUntilIdle()
        assertEquals(listOf("lan"), calls)
    }
}
