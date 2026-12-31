package com.skullpluggery.casaamp.ui.common

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.skullpluggery.casaamp.core.api.attempt
import com.skullpluggery.casaamp.core.library.HomeRow
import com.skullpluggery.casaamp.core.library.HomeRows
import com.skullpluggery.casaamp.core.library.LibraryChange
import com.skullpluggery.casaamp.core.library.LibraryRepository
import com.skullpluggery.casaamp.core.library.Outdated
import com.skullpluggery.casaamp.core.library.RowItems
import com.skullpluggery.casaamp.core.library.after
import com.skullpluggery.casaamp.core.library.followLibrary
import com.skullpluggery.casaamp.core.library.outdates
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.playback.HeroShelf
import com.skullpluggery.casaamp.core.session.MaSession
import com.skullpluggery.casaamp.core.session.SessionState
import com.skullpluggery.casaamp.core.statistics.StatisticsRepository
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class HomeShelf(val row: HomeRow, val items: Loadable<List<MediaItem>>, val hasMore: Boolean = false)

/* Null while it is not known which shelves there are. */
fun heroShelves(rows: Loadable<List<HomeShelf>>): List<HeroShelf>? = when (rows) {
    Loadable.Loading -> null
    Loadable.Failed -> emptyList()
    is Loadable.Ready -> rows.value.map { HeroShelf(it.row.name, (it.items as? Loadable.Ready)?.value) }
}

private fun isShown(shelf: HomeShelf) = when (val items = shelf.items) {
    Loadable.Loading -> true
    Loadable.Failed -> false
    is Loadable.Ready -> items.value.isNotEmpty()
}

private fun isLoaded(rows: Loadable<List<HomeShelf>>) = rows is Loadable.Ready && rows.value.none { it.items == Loadable.Loading }

private fun visible(all: Loadable<List<HomeShelf>>): Loadable<List<HomeShelf>> {
    if (all !is Loadable.Ready) return all
    val shown = all.value.filter(::isShown)
    return if (shown.isEmpty() && all.value.any { it.items == Loadable.Failed }) Loadable.Failed else Loadable.Ready(shown)
}

/* A shelf that has its items keeps them when they cannot be read again. */
private fun HomeShelf.reloaded(loaded: RowItems?): HomeShelf = when {
    loaded != null -> HomeShelf(row, Loadable.Ready(loaded.items), loaded.hasMore)
    items is Loadable.Ready -> this
    else -> copy(items = Loadable.Failed)
}

private sealed interface Reload {
    data object Connected : Reload
    data object Retry : Reload
    data object Library : Reload
    data object Layout : Reload

    /* As a change made here leaves Home, before the server knows of it. */
    class Edited(val rows: List<HomeRow>) : Reload

    /* Any other loads only the shelves that were not there, and a change of the library also those it outdated. */
    val ofEveryRow get() = this == Connected || this == Retry
}

class HomeViewModel(
    private val loadRows: suspend () -> List<HomeRow>,
    private val loadItems: suspend (HomeRow) -> RowItems,
    private val loadTopArtists: suspend () -> List<MediaItem>,
    sessionState: StateFlow<SessionState>,
    layoutChanges: Flow<Unit> = emptyFlow(),
    changes: Flow<LibraryChange> = emptyFlow(),
    edited: Flow<List<HomeRow>> = emptyFlow(),
) : ViewModel() {
    constructor(homeRows: HomeRows, library: LibraryRepository, statistics: StatisticsRepository, session: MaSession, changes: Flow<LibraryChange>) :
        this(homeRows::read, library::rowItems, statistics::homeArtists, session.state, library.userChanges, changes, homeRows.edited)

    private val shelves = MutableStateFlow<Loadable<List<HomeShelf>>>(Loadable.Loading)
    private val retries = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    private val outdated = MutableSharedFlow<Reload>()

    val rows: StateFlow<Loadable<List<HomeShelf>>> =
        shelves.map(::visible).stateIn(viewModelScope, SharingStarted.Eagerly, Loadable.Loading)

    private val _topArtists = MutableStateFlow(emptyList<MediaItem>())
    val topArtists: StateFlow<List<MediaItem>> = _topArtists.asStateFlow()

    /* Whose items are no longer the server's. */
    private val outdatedRows = mutableSetOf<String>()
    private var listened = false

    /* What a load that another cut short has not come to: every row, before it knew which there are, and then those. */
    private var owesEveryRow = false
    private val unread = mutableSetOf<String>()

    init {
        val connections = sessionState.mapNotNull { (it as? SessionState.Ready)?.seq }.distinctUntilChanged()
        viewModelScope.launch {
            connections.collectLatest {
                rows.first(::isLoaded)
                attempt { loadTopArtists() }?.let { _topArtists.value = it }
            }
        }
        viewModelScope.launch {
            merge(connections.map { Reload.Connected }, retries.map { Reload.Retry }, layoutChanges.map { Reload.Layout }, edited.map { Reload.Edited(it) }, outdated).collectLatest(::load)
        }
        viewModelScope.launch { followLibrary(changes, connections = emptyFlow<Unit>(), ::follow, ::readAgain) }
    }

    fun retry() {
        retries.tryEmit(Unit)
    }

    private fun follow(change: LibraryChange): Outdated {
        val held = (shelves.value as? Loadable.Ready)?.value.orEmpty()
        val byRow = held.associate { shelf -> shelf.row.id to ((shelf.items as? Loadable.Ready)?.let { change.outdates(shelf.row, it.value) } ?: Outdated.PERHAPS) }
        outdatedRows += byRow.filterValues { it != Outdated.NO }.keys
        shelves.update { rows -> rows.map { shelves -> shelves.map { shelf -> shelf.copy(items = shelf.items.map { shelf.row.after(change, it) }) } } }
        _topArtists.update { it.after(change) }
        if (change is LibraryChange.Played || change == LibraryChange.Unheard) listened = true
        return byRow.values.maxOrNull() ?: Outdated.PERHAPS
    }

    private suspend fun readAgain() {
        outdated.emit(Reload.Library)
        if (listened) attempt { loadTopArtists() }?.let { _topArtists.value = it }
        listened = false
    }

    private suspend fun load(reload: Reload) = coroutineScope {
        val keepShown = reload != Reload.Retry
        if (!keepShown) shelves.value = Loadable.Loading
        owesEveryRow = owesEveryRow || reload.ofEveryRow
        if (reload.ofEveryRow || reload == Reload.Library) {
            unread += outdatedRows
            outdatedRows.clear()
        }
        val rows = if (reload is Reload.Edited) reload.rows else attempt { loadRows() }
        if (rows == null) {
            if (!keepShown || !hasShownRows()) shelves.value = Loadable.Failed
            return@coroutineScope
        }
        val shown = (shelves.value as? Loadable.Ready)?.value.orEmpty().associateBy { it.row.id }
        unread += rows.filter { row -> shown[row.id]?.items !is Loadable.Ready || owesEveryRow }.map { it.id }
        owesEveryRow = false
        shelves.value = Loadable.Ready(rows.map { shown[it.id]?.copy(row = it) ?: HomeShelf(it, Loadable.Loading) })
        rows.filter { it.id in unread }.forEach { row ->
            launch {
                val loaded = attempt { loadItems(row) }
                shelves.update { current ->
                    if (current !is Loadable.Ready) return@update current
                    Loadable.Ready(current.value.map { if (it.row.id == row.id) it.reloaded(loaded) else it })
                }
                unread -= row.id
            }
        }
    }

    private fun hasShownRows() = (visible(shelves.value) as? Loadable.Ready)?.value?.isNotEmpty() == true
}
