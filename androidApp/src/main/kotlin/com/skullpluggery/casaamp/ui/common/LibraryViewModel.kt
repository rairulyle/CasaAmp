package com.skullpluggery.casaamp.ui.common

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.skullpluggery.casaamp.core.library.LibraryKind
import com.skullpluggery.casaamp.core.library.LibraryRepository
import com.skullpluggery.casaamp.core.library.Page
import com.skullpluggery.casaamp.core.library.PagedList
import com.skullpluggery.casaamp.core.model.MediaItem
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

/* A tab's items are deduplicated by uri because the screen keys its lazy items by uri, and a library that
   changes between two pages can send an item twice. */
private fun LibraryKind.tabOf(page: PagedList.State<MediaItem>) = LibraryTab(this, page.copy(items = page.items.distinctBy { it.uri }))

@OptIn(ExperimentalCoroutinesApi::class)
class LibraryViewModel(private val fetch: suspend (LibraryKind, Int, Int) -> Page<MediaItem>) : ViewModel() {
    constructor(library: LibraryRepository) : this(library::library)

    private val lists = mutableMapOf<LibraryKind, PagedList<MediaItem>>()
    private val _selectedKind = MutableStateFlow(LibraryKind.ARTISTS)
    val selectedKind: StateFlow<LibraryKind> = _selectedKind.asStateFlow()

    val tab: StateFlow<LibraryTab> = _selectedKind
        .flatMapLatest { kind -> pagesOf(kind).state.map(kind::tabOf) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, LibraryTab(LibraryKind.ARTISTS, PagedList.State()))

    init {
        select(LibraryKind.ARTISTS)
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

    private fun pagesOf(kind: LibraryKind) = lists.getOrPut(kind) { PagedList(PAGE_SIZE) { offset, limit -> fetch(kind, offset, limit) } }
}
