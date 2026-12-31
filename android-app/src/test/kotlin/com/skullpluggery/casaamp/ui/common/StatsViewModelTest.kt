package com.skullpluggery.casaamp.ui.common

import com.skullpluggery.casaamp.core.api.MaException
import com.skullpluggery.casaamp.core.api.NotConnectedException
import com.skullpluggery.casaamp.core.api.ServerInfo
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType
import com.skullpluggery.casaamp.core.session.SessionState
import com.skullpluggery.casaamp.core.library.LibraryChange
import com.skullpluggery.casaamp.core.statistics.LibraryTotals
import com.skullpluggery.casaamp.core.statistics.ListeningStats
import com.skullpluggery.casaamp.core.statistics.PlayBucket
import com.skullpluggery.casaamp.core.statistics.PlayedItem
import com.skullpluggery.casaamp.core.statistics.StatisticsUnsupportedException
import com.skullpluggery.casaamp.core.statistics.StatsPeriod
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

private fun ready(seq: Int) = SessionState.Ready(ServerInfo("srv", "2.11.1", 133, "Home"), "demo", seq, "https://music.example.com")

private val track = MediaItem(itemId = "31", provider = "library", name = "Slow Tide", uri = "library://track/31", mediaType = MediaType.TRACK)
private val named = track.copy(artists = listOf(MediaItem(itemId = "5", name = "The Example Band")))
private val totals = LibraryTotals(artists = 3, albums = 4, tracks = 50, playlists = 1)

private fun statsOf(period: StatsPeriod, plays: Int = 5) =
    ListeningStats(period, listOf(PlayBucket("2026-12-27", plays)), listOf(PlayedItem(track, plays)), emptyList(), emptyList())

private fun ListeningStats.named() = copy(topTracks = topTracks.map { it.copy(item = named) })

@OptIn(ExperimentalCoroutinesApi::class)
class StatsViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val session = MutableStateFlow<SessionState>(ready(1))
    private val asked = mutableListOf<StatsPeriod>()
    private val saved = mutableListOf<StatsPeriod>()
    private var listening: suspend (StatsPeriod) -> ListeningStats = { statsOf(it) }
    private var artistsAfter = 0L

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    private var totalsRead = 0
    private val changes = MutableSharedFlow<LibraryChange>()
    private var playlists: Int? = totals.playlists

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.viewModel() = StatsViewModel(
        initialPeriod = StatsPeriod.LAST_7_DAYS,
        savePeriod = saved::add,
        listening = {
            asked += it
            listening(it)
        },
        withArtists = { tracks ->
            delay(artistsAfter)
            tracks.map { it.copy(item = named) }
        },
        firstDay = { "2026-12-18" },
        libraryTotals = { totals.also { totalsRead++ }.copy(playlists = playlists) },
        sessionState = session,
        changes = changes,
    ).also { runCurrent() }

    @Test
    fun aPeriodShowsBeforeItsTracksHaveArtists() = runTest(dispatcher) {
        artistsAfter = 1_000
        val viewModel = viewModel()
        val stats = statsOf(StatsPeriod.LAST_7_DAYS)
        assertEquals(StatsUi(StatsPeriod.LAST_7_DAYS, StatsContent.Ready(stats), "2026-12-18", totals), viewModel.ui.value)

        advanceTimeBy(1_001)
        assertEquals(StatsContent.Ready(stats.named()), viewModel.ui.value.content)
    }

    @Test
    fun aChosenPeriodIsSavedAndReadOnce() = runTest(dispatcher) {
        val viewModel = viewModel()
        viewModel.select(StatsPeriod.ALL_TIME)
        assertEquals(StatsContent.Loading, viewModel.ui.value.content)
        runCurrent()
        assertEquals(StatsContent.Ready(statsOf(StatsPeriod.ALL_TIME).named()), viewModel.ui.value.content)

        viewModel.select(StatsPeriod.LAST_7_DAYS)
        assertEquals(StatsContent.Ready(statsOf(StatsPeriod.LAST_7_DAYS).named()), viewModel.ui.value.content)
        runCurrent()
        assertEquals(listOf(StatsPeriod.LAST_7_DAYS, StatsPeriod.ALL_TIME), asked.toList())
        assertEquals(listOf(StatsPeriod.ALL_TIME, StatsPeriod.LAST_7_DAYS), saved.toList())
    }

    @Test
    fun aPeriodLeftWhileLoadingNeverShowsUnderTheNext() = runTest(dispatcher) {
        listening = {
            if (it == StatsPeriod.LAST_7_DAYS) delay(5_000)
            statsOf(it)
        }
        val viewModel = viewModel()
        viewModel.select(StatsPeriod.LAST_30_DAYS)
        advanceUntilIdle()
        assertEquals(StatsPeriod.LAST_30_DAYS, viewModel.ui.value.period)
        assertEquals(StatsContent.Ready(statsOf(StatsPeriod.LAST_30_DAYS).named()), viewModel.ui.value.content)
    }

    @Test
    fun aFailureShowsFailedAndRetryReadsAgain() = runTest(dispatcher) {
        listening = { throw MaException(999, null) }
        val viewModel = viewModel()
        assertEquals(StatsContent.Failed, viewModel.ui.value.content)

        listening = { statsOf(it) }
        viewModel.retry()
        runCurrent()
        assertEquals(StatsContent.Ready(statsOf(StatsPeriod.LAST_7_DAYS).named()), viewModel.ui.value.content)
    }

    @Test
    fun aMissingTotalIsAskedForAgainOnTheNextConnectionAndThenNoMore() = runTest(dispatcher) {
        playlists = null
        val viewModel = viewModel()
        assertEquals(totals.copy(playlists = null), viewModel.ui.value.library)
        playlists = totals.playlists
        session.value = ready(2)
        runCurrent()
        assertEquals(totals, viewModel.ui.value.library)
        session.value = ready(3)
        runCurrent()
        assertEquals(2, totalsRead)
    }

    @Test
    fun anOldServerIsNamedAsSuch() = runTest(dispatcher) {
        listening = { throw StatisticsUnsupportedException() }
        assertEquals(StatsContent.NeedsNewerServer, viewModel().ui.value.content)
    }

    @Test
    fun aReconnectReadsAgainAndKeepsWhatIsShownIfThatFails() = runTest(dispatcher) {
        val viewModel = viewModel()
        listening = { statsOf(it, plays = 9) }
        session.value = ready(2)
        runCurrent()
        val shown = StatsContent.Ready(statsOf(StatsPeriod.LAST_7_DAYS, plays = 9).named())
        assertEquals(shown, viewModel.ui.value.content)

        listening = { throw NotConnectedException() }
        session.value = ready(3)
        runCurrent()
        assertEquals(shown, viewModel.ui.value.content)
    }

    @Test fun theTopListsFollowWhatIsPlayed() = runTest(dispatcher) {
        val viewModel = viewModel()
        advanceUntilIdle()
        changes.emit(LibraryChange.Added(track))
        advanceUntilIdle()
        assertEquals(1, asked.size)
        listening = { statsOf(it, plays = 6) }
        changes.emit(LibraryChange.Played(track))
        advanceUntilIdle()
        assertEquals(StatsContent.Ready(statsOf(StatsPeriod.LAST_7_DAYS, plays = 6).named()), viewModel.ui.value.content)
        assertEquals(2, asked.size)
    }

    @Test fun theTotalsFollowTheLibrary() = runTest(dispatcher) {
        val viewModel = viewModel()
        advanceUntilIdle()
        playlists = 0
        changes.emit(LibraryChange.Unheard)
        advanceUntilIdle()
        assertEquals(0, viewModel.ui.value.library?.playlists)
    }
}
