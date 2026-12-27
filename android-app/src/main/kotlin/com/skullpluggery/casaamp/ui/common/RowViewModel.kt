package com.skullpluggery.casaamp.ui.common

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.skullpluggery.casaamp.core.library.HomeRow
import com.skullpluggery.casaamp.core.library.LibraryRepository
import com.skullpluggery.casaamp.core.library.Page
import com.skullpluggery.casaamp.core.library.PagedList
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.session.MaSession
import com.skullpluggery.casaamp.core.session.SessionState
import com.skullpluggery.casaamp.core.session.newConnections
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/* The full list behind a shelf of Home. */
class RowViewModel(fetch: suspend (offset: Int, limit: Int) -> Page<MediaItem>, sessionState: StateFlow<SessionState>) : ViewModel() {
    constructor(row: HomeRow, library: LibraryRepository, session: MaSession) :
        this({ offset, limit -> library.fullRow(row, offset, limit) }, session.state)

    private val pages = PagedList(LIBRARY_PAGE_SIZE, MediaItem::uri, fetch = fetch)
    val page: StateFlow<PagedList.State<MediaItem>> = pages.state

    init {
        loadMore()
        viewModelScope.launch { sessionState.newConnections().collect { if (page.value.failed) loadMore() } }
    }

    fun loadMore() {
        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) { pages.loadMore() }
    }
}
