package com.skullpluggery.casaamp.ui.common

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.skullpluggery.casaamp.core.library.LibraryKind
import com.skullpluggery.casaamp.core.library.LibraryRepository
import com.skullpluggery.casaamp.core.library.Page
import com.skullpluggery.casaamp.core.library.PagedList
import com.skullpluggery.casaamp.core.library.SortOrder
import com.skullpluggery.casaamp.core.library.changesWithPlayback
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.prefs.AccountPreferences
import com.skullpluggery.casaamp.core.session.MaSession
import com.skullpluggery.casaamp.core.session.SessionState
import com.skullpluggery.casaamp.core.session.newConnections
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private const val PAGE_SIZE = 100
private const val TAB_REST_MILLIS = 250L

/* `load` counts the lists a tab has started: a new one is shown from its top. While `reloading`, `page` still holds
   the items of the order before. */
data class LibraryTab(
    val kind: LibraryKind,
    val page: PagedList.State<MediaItem>,
    val order: SortOrder = kind.sorts.default,
    val load: Int = 0,
    val reloading: Boolean = false,
)

private class SortedList(val order: SortOrder, val load: Int, val before: List<MediaItem>, val pages: PagedList<MediaItem>) {
    fun tab(kind: LibraryKind, page: PagedList.State<MediaItem>): LibraryTab {
        val waits = page.items.isEmpty() && !page.failed && !page.endReached && before.isNotEmpty()
        return if (waits) {
            LibraryTab(kind, PagedList.State(before, endReached = true), order, load - 1, reloading = true)
        } else {
            LibraryTab(kind, page, order, load)
        }
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class LibraryViewModel(
    private val fetch: suspend (LibraryKind, Int, Int, SortOrder) -> Page<MediaItem>,
    private val storedOrder: (LibraryKind) -> SortOrder,
    private val storeOrder: (LibraryKind, SortOrder) -> Unit,
    storedKind: LibraryKind,
    private val storeKind: (LibraryKind) -> Unit,
    sessionState: StateFlow<SessionState>,
) : ViewModel() {
    constructor(library: LibraryRepository, preferences: AccountPreferences, session: MaSession, accountId: String = session.accountId) : this(
        fetch = library::library,
        storedOrder = { preferences.of(accountId).sort(it.sorts) },
        storeOrder = { kind, order -> preferences.update(accountId) { it.withSort(kind.sorts, order) } },
        storedKind = preferences.of(accountId).libraryKind,
        storeKind = { kind -> preferences.update(accountId) { it.withLibraryKind(kind) } },
        sessionState = session.state,
    )

    private val lists = MutableStateFlow(LibraryKind.entries.associateWith { newList(it, storedOrder(it)) })
    private val selectedKind = MutableStateFlow(storedKind)
    private var pendingLoad: Job? = null

    val tab: StateFlow<LibraryTab> = combine(selectedKind, lists) { kind, lists -> kind to lists.getValue(kind) }
        .distinctUntilChanged()
        .flatMapLatest { (kind, list) -> list.pages.state.map { list.tab(kind, it) } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, selected().tab(selectedKind.value, PagedList.State()))

    init {
        open(selectedKind.value)
        viewModelScope.launch {
            sessionState.newConnections().collect {
                lists.value.values.filter { it.pages.state.value.failed }.forEach { list -> launch { list.pages.loadMore() } }
            }
        }
    }

    /* Moving across the tabs passes through some on the way to another: a tab's first page is asked
       for, and it is remembered, only once focus has rested on it. */
    fun select(kind: LibraryKind) {
        val list = lists.value.getValue(kind)
        if (kind != selectedKind.value && list.order.changesWithPlayback && list.pages.state.value.items.isNotEmpty()) startAgain(kind, list.order)
        selectedKind.value = kind
        pendingLoad?.cancel()
        pendingLoad = viewModelScope.launch {
            delay(TAB_REST_MILLIS)
            loadFirstPage()
        }
    }

    fun open(kind: LibraryKind) {
        selectedKind.value = kind
        pendingLoad?.cancel()
        loadFirstPage()
    }

    /* A new list, so a page still on its way for the order before never lands in it. */
    fun sort(order: SortOrder) {
        val kind = selectedKind.value
        if (order == selected().order) return
        storeOrder(kind, order)
        startAgain(kind, order)
        open(kind)
    }

    private fun startAgain(kind: LibraryKind, order: SortOrder) = lists.update {
        val current = it.getValue(kind)
        val shown = current.pages.state.value.items.ifEmpty { current.before }
        it + (kind to newList(kind, order, current.load + 1, shown))
    }

    private fun loadFirstPage() {
        storeKind(selectedKind.value)
        val page = selected().pages.state.value
        if (page.items.isEmpty() && !page.loading && !page.failed && !page.endReached) loadMore()
    }

    fun loadMore() {
        val list = selected().pages
        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) { list.loadMore() }
    }

    private fun selected() = lists.value.getValue(selectedKind.value)

    private fun newList(kind: LibraryKind, order: SortOrder, load: Int = 0, before: List<MediaItem> = emptyList()) = SortedList(
        order,
        load,
        before,
        PagedList(PAGE_SIZE, MediaItem::uri) { offset, limit -> fetch(kind, offset, limit, order) },
    )
}
