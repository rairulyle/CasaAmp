package com.skullpluggery.casaamp.ui.common

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.skullpluggery.casaamp.core.api.MaException
import com.skullpluggery.casaamp.core.api.NotConnectedException
import com.skullpluggery.casaamp.core.library.HomeRow
import com.skullpluggery.casaamp.core.library.LibraryRepository
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.session.MaSession
import com.skullpluggery.casaamp.core.session.SessionState
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class HomeShelf(val row: HomeRow, val items: Loadable<List<MediaItem>>)

private const val SIGNED_OUT = -1

private fun isShown(shelf: HomeShelf) = when (val items = shelf.items) {
    Loadable.Loading -> true
    Loadable.Failed -> false
    is Loadable.Ready -> items.value.isNotEmpty()
}

private fun visible(all: Loadable<List<HomeShelf>>): Loadable<List<HomeShelf>> {
    if (all !is Loadable.Ready) return all
    val shown = all.value.filter(::isShown)
    return if (shown.isEmpty() && all.value.any { it.items == Loadable.Failed }) Loadable.Failed else Loadable.Ready(shown)
}

class HomeViewModel(
    private val loadRows: suspend () -> List<HomeRow>,
    private val loadItems: suspend (HomeRow) -> List<MediaItem>,
    sessionState: StateFlow<SessionState>,
) : ViewModel() {
    constructor(library: LibraryRepository, session: MaSession) : this(library::homeRows, library::rowItems, session.state)

    private val shelves = MutableStateFlow<Loadable<List<HomeShelf>>>(Loadable.Loading)
    private val retries = MutableStateFlow(0)

    val rows: StateFlow<Loadable<List<HomeShelf>>> =
        shelves.map(::visible).stateIn(viewModelScope, SharingStarted.Eagerly, Loadable.Loading)

    val baseUrl: StateFlow<String> = sessionState.map {
        when (it) {
            is SessionState.Ready -> it.baseUrl
            is SessionState.Connecting -> it.baseUrl
            is SessionState.SignedOut -> ""
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, "")

    init {
        val loadKey = sessionState.mapNotNull {
            when (it) {
                is SessionState.Ready -> it.seq
                is SessionState.SignedOut -> SIGNED_OUT
                is SessionState.Connecting -> null
            }
        }.distinctUntilChanged()
        viewModelScope.launch {
            var lastRetry = retries.value
            combine(loadKey, retries, ::Pair).collectLatest { (key, retry) ->
                val retrying = retry != lastRetry
                lastRetry = retry
                if (key == SIGNED_OUT) shelves.value = Loadable.Loading else load(keepShown = !retrying)
            }
        }
    }

    fun retry() = retries.update { it + 1 }

    private suspend fun load(keepShown: Boolean) = coroutineScope {
        if (!keepShown) shelves.value = Loadable.Loading
        val rows = attempt { loadRows() }
        if (rows == null) {
            if (!keepShown || !hasShownRows()) shelves.value = Loadable.Failed
            return@coroutineScope
        }
        val shown = (shelves.value as? Loadable.Ready)?.value.orEmpty().associate { it.row to it.items }
        shelves.value = Loadable.Ready(rows.map { HomeShelf(it, shown[it] ?: Loadable.Loading) })
        rows.forEach { row ->
            launch {
                val items = attempt { loadItems(row).distinctBy(MediaItem::uri) }
                val result = items?.let { Loadable.Ready(it) } ?: Loadable.Failed
                shelves.update { current ->
                    if (current !is Loadable.Ready) return@update current
                    Loadable.Ready(current.value.map { if (it.row == row) it.copy(items = result) else it })
                }
            }
        }
    }

    private fun hasShownRows() = (visible(shelves.value) as? Loadable.Ready)?.value?.isNotEmpty() == true

    private suspend fun <T> attempt(block: suspend () -> T): T? = try {
        block()
    } catch (_: MaException) {
        null
    } catch (_: NotConnectedException) {
        null
    }
}
