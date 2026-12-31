package com.skullpluggery.casaamp.ui.common

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.skullpluggery.casaamp.core.api.MaException
import com.skullpluggery.casaamp.core.api.NotConnectedException
import com.skullpluggery.casaamp.core.api.attempt
import com.skullpluggery.casaamp.core.library.LibraryChange
import com.skullpluggery.casaamp.core.library.Outdated
import com.skullpluggery.casaamp.core.library.followLibrary
import com.skullpluggery.casaamp.core.prefs.Preferences
import com.skullpluggery.casaamp.core.session.MaSession
import com.skullpluggery.casaamp.core.session.SessionState
import com.skullpluggery.casaamp.core.session.newConnections
import com.skullpluggery.casaamp.core.statistics.LibraryTotals
import com.skullpluggery.casaamp.core.statistics.ListeningStats
import com.skullpluggery.casaamp.core.statistics.PlayedItem
import com.skullpluggery.casaamp.core.statistics.StatisticsRepository
import com.skullpluggery.casaamp.core.statistics.StatisticsUnsupportedException
import com.skullpluggery.casaamp.core.statistics.StatsPeriod
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface StatsContent {
    data object Loading : StatsContent
    data object Failed : StatsContent
    data object NeedsNewerServer : StatsContent
    data class Ready(val stats: ListeningStats) : StatsContent
}

/* `since` is the first day with a play, `library` the totals; each is null until it is read, and what could not be read is asked for again on the next connection. */
data class StatsUi(
    val period: StatsPeriod,
    val content: StatsContent = StatsContent.Loading,
    val since: String? = null,
    val library: LibraryTotals? = null,
)

class StatsViewModel(
    initialPeriod: StatsPeriod,
    private val savePeriod: (StatsPeriod) -> Unit,
    private val listening: suspend (StatsPeriod) -> ListeningStats,
    private val withArtists: suspend (List<PlayedItem>) -> List<PlayedItem>,
    private val firstDay: suspend () -> String?,
    private val libraryTotals: suspend () -> LibraryTotals,
    sessionState: StateFlow<SessionState>,
    changes: Flow<LibraryChange> = emptyFlow(),
) : ViewModel() {
    /* `of` is the connection, and how many plays were heard of since the page was opened. */
    private class Loaded(val of: Pair<Int, Int>, val stats: ListeningStats)

    private val period = MutableStateFlow(initialPeriod)
    private val retries = MutableStateFlow(0)
    private val plays = MutableStateFlow(0)
    private val loaded = mutableMapOf<StatsPeriod, Loaded>()
    private val _ui = MutableStateFlow(StatsUi(initialPeriod))
    val ui: StateFlow<StatsUi> = _ui.asStateFlow()

    init {
        val connections = sessionState.mapNotNull { (it as? SessionState.Ready)?.seq }.distinctUntilChanged()
        viewModelScope.launch {
            combine(connections, retries, period, plays) { connection, _, period, plays -> (connection to plays) to period }
                .collectLatest { (of, period) -> load(of, period) }
        }
        viewModelScope.launch {
            combine(connections, retries, ::Pair).collectLatest { loadOnce() }
        }
        viewModelScope.launch { followLibrary(changes, sessionState.newConnections(), ::follow, ::readAgain) }
    }

    private var played = false

    private fun follow(change: LibraryChange): Outdated {
        if (change is LibraryChange.Played) played = true
        return if (change is LibraryChange.Played || change.outdated.isNotEmpty()) Outdated.YES else Outdated.NO
    }

    private suspend fun readAgain() {
        if (played) plays.update { it + 1 }
        played = false
        loadTotals()
    }

    fun select(chosen: StatsPeriod) {
        if (chosen == period.value) return
        savePeriod(chosen)
        period.value = chosen
        _ui.update { it.copy(period = chosen, content = shownFor(chosen)) }
    }

    fun retry() = retries.update { it + 1 }

    /* A period counts as loaded once its tracks have their artists: one left before that is read again. */
    private suspend fun load(of: Pair<Int, Int>, period: StatsPeriod) {
        val known = loaded[period]
        show(shownFor(period))
        if (known?.of == of) return
        val stats = try {
            listening(period)
        } catch (_: StatisticsUnsupportedException) {
            return show(StatsContent.NeedsNewerServer)
        } catch (_: MaException) {
            null
        } catch (_: NotConnectedException) {
            null
        }
        if (stats == null) {
            if (known == null) show(StatsContent.Failed)
            return
        }
        if (known == null) show(StatsContent.Ready(stats))
        val named = stats.copy(topTracks = withArtists(stats.topTracks))
        loaded[period] = Loaded(of, named)
        show(StatsContent.Ready(named))
    }

    private fun shownFor(period: StatsPeriod): StatsContent = loaded[period]?.let { StatsContent.Ready(it.stats) } ?: StatsContent.Loading

    private fun show(content: StatsContent) = _ui.update { it.copy(content = content) }

    private suspend fun loadOnce() = coroutineScope {
        if (_ui.value.since == null) launch { attempt(firstDay)?.let { day -> _ui.update { it.copy(since = day) } } }
        if (_ui.value.library?.isComplete != true) launch {
            loadTotals()
        }
    }

    private suspend fun loadTotals() {
        val totals = libraryTotals()
        _ui.update { it.copy(library = totals.filledFrom(it.library)) }
    }

    companion object {
        fun of(statistics: StatisticsRepository, preferences: Preferences, session: MaSession, changes: Flow<LibraryChange>): StatsViewModel {
            val account = session.accountId
            return StatsViewModel(
                initialPeriod = preferences.statsPeriod(account),
                savePeriod = { preferences.setStatsPeriod(account, it) },
                listening = statistics::listening,
                withArtists = statistics::withArtists,
                firstDay = statistics::firstDay,
                libraryTotals = statistics::libraryTotals,
                sessionState = session.state,
                changes = changes,
            )
        }
    }
}
