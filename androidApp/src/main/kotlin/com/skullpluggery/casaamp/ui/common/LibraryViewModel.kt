package com.skullpluggery.casaamp.ui.common

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.skullpluggery.casaamp.core.library.LibraryKind
import com.skullpluggery.casaamp.core.library.LibraryRepository
import com.skullpluggery.casaamp.core.library.Page
import com.skullpluggery.casaamp.core.library.PagedList
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.session.MaSession
import com.skullpluggery.casaamp.core.session.SessionState
import com.skullpluggery.casaamp.core.session.newConnections
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

private const val PAGE_SIZE = 100

data class LibraryTab(val kind: LibraryKind, val page: PagedList.State<MediaItem>)

@OptIn(ExperimentalCoroutinesApi::class)
class LibraryViewModel(
    private val fetch: suspend (LibraryKind, Int, Int) -> Page<MediaItem>,
    sessionState: StateFlow<SessionState>,
) : ViewModel() {
    constructor(library: LibraryRepository, session: MaSession) : this(library::library, session.state)

    private val lists = mutableMapOf<LibraryKind, PagedList<MediaItem>>()
    private val _selectedKind = MutableStateFlow(LibraryKind.ARTISTS)
    val selectedKind: StateFlow<LibraryKind> = _selectedKind.asStateFlow()

    val tab: StateFlow<LibraryTab> = _selectedKind
        .flatMapLatest { kind -> pagesOf(kind).state.map { LibraryTab(kind, it) } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, LibraryTab(LibraryKind.ARTISTS, PagedList.State()))

    init {
        select(LibraryKind.ARTISTS)
        viewModelScope.launch {
            sessionState.newConnections().collect {
                lists.values.filter { it.state.value.failed }.forEach { list -> launch { list.loadMore() } }
            }
        }
    }

    fun select(kind: LibraryKind) {
        _selectedKind.value = kind
        val page = pagesOf(kind).state.value
        if (page.items.isEmpty() && !page.loading && !page.failed && !page.endReached) loadMore()
    }

    fun loadMore() {
        val list = pagesOf(_selectedKind.value)
        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) { list.loadMore() }
    }

    private fun pagesOf(kind: LibraryKind) = lists.getOrPut(kind) { PagedList(PAGE_SIZE, MediaItem::uri) { offset, limit -> fetch(kind, offset, limit) } }
}
