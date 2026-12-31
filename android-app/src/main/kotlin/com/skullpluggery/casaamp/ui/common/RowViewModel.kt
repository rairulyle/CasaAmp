package com.skullpluggery.casaamp.ui.common

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.skullpluggery.casaamp.core.library.LibraryChange
import com.skullpluggery.casaamp.core.library.HomeRow
import com.skullpluggery.casaamp.core.library.Outdated
import com.skullpluggery.casaamp.core.library.Page
import com.skullpluggery.casaamp.core.library.PagedList
import com.skullpluggery.casaamp.core.library.after
import com.skullpluggery.casaamp.core.library.followLibrary
import com.skullpluggery.casaamp.core.library.outdates
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.session.SessionState
import com.skullpluggery.casaamp.core.session.newConnections
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/* The full list behind a shelf of Home, `row`, or a folder that stands in one. */
class RowViewModel(private val row: HomeRow?, fetch: suspend (offset: Int, limit: Int) -> Page<MediaItem>, sessionState: StateFlow<SessionState>, changes: Flow<LibraryChange>) : ViewModel() {
    private val pages = PagedList(LIBRARY_PAGE_SIZE, MediaItem::uri, fetch = fetch)
    val page: StateFlow<PagedList.State<MediaItem>> = pages.state

    init {
        loadMore()
        viewModelScope.launch { sessionState.newConnections().collect { if (page.value.failed) loadMore() } }
        viewModelScope.launch { followLibrary(changes, sessionState.newConnections(), ::follow) { pages.refresh() } }
    }

    private fun follow(change: LibraryChange): Outdated {
        val outdated = row?.let { change.outdates(it, page.value.items) } ?: Outdated.NO
        pages.change { row?.after(change, it) ?: it.after(change) }
        return outdated
    }

    fun loadMore() {
        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) { pages.loadMore() }
    }
}
