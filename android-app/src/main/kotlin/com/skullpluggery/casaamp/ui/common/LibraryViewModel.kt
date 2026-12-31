package com.skullpluggery.casaamp.ui.common

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.skullpluggery.casaamp.core.api.ServerInfo
import com.skullpluggery.casaamp.core.api.attempt
import com.skullpluggery.casaamp.core.library.LetterIndex
import com.skullpluggery.casaamp.core.library.LetterStart
import com.skullpluggery.casaamp.core.library.LibraryChange
import com.skullpluggery.casaamp.core.library.LibraryKind
import com.skullpluggery.casaamp.core.library.LibraryRepository
import com.skullpluggery.casaamp.core.library.Outdated
import com.skullpluggery.casaamp.core.library.Page
import com.skullpluggery.casaamp.core.library.PagedList
import com.skullpluggery.casaamp.core.library.SortOrder
import com.skullpluggery.casaamp.core.library.SourceChoice
import com.skullpluggery.casaamp.core.library.SourceOption
import com.skullpluggery.casaamp.core.library.after
import com.skullpluggery.casaamp.core.library.followLibrary
import com.skullpluggery.casaamp.core.library.hasLetterIndex
import com.skullpluggery.casaamp.core.library.isReadAnewOnReturn
import com.skullpluggery.casaamp.core.library.loadedAt
import com.skullpluggery.casaamp.core.library.newSeed
import com.skullpluggery.casaamp.core.library.outdates
import com.skullpluggery.casaamp.core.library.sourceChoiceOf
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.prefs.AccountPreferences
import com.skullpluggery.casaamp.core.providers.ProviderNames
import com.skullpluggery.casaamp.core.providers.ProvidersRepository
import com.skullpluggery.casaamp.core.session.MaSession
import com.skullpluggery.casaamp.core.session.SessionState
import com.skullpluggery.casaamp.core.session.newConnections
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

const val LIBRARY_COLUMNS = 6

internal const val LIBRARY_PAGE_SIZE = 16 * LIBRARY_COLUMNS
private const val TAB_REST_MILLIS = 250L

/* A finger on its way along the letters passes through many, and each that is not loaded is a request. */
private const val LETTER_REST_MILLIS = 80L

/* What stands under a letter's first item, so that it can be the first one shown. */
private const val LETTER_AHEAD = LIBRARY_PAGE_SIZE / 2

/* What a list opened at a letter has before it: more than a row in the widest window, so that the letter's own row is whole. */
private const val LETTER_BEHIND = LIBRARY_PAGE_SIZE / 4

/* `load` counts the lists a tab has started: a new one is shown from its top. While `reloading`, `page` still holds
   the items of the order before. `from` is the item a list opens at, by its place in the whole list; `letters` are where
   each letter begins there, empty when it cannot be gone to. `indexed` lists have letters or are about to. */
data class LibraryTab(
    val kind: LibraryKind,
    val page: PagedList.State<MediaItem>,
    val order: SortOrder = kind.sorts.default,
    val load: Int = 0,
    val reloading: Boolean = false,
    val from: Int = 0,
    val letters: LetterIndex = LetterIndex(),
    val indexed: Boolean = !letters.isEmpty,
    val likedOnly: Boolean = false,
    val source: SourceChoice = SourceChoice(),
    val orders: List<SortOrder> = kind.sorts.options,
    val kinds: List<LibraryKind> = LibraryKind.entries,
)

/* A list that is all on one page needs no letters. */
private val PagedList.State<MediaItem>.isLong: Boolean get() = items.isNotEmpty() && !(endReached && offset <= LIBRARY_PAGE_SIZE)

private class SortedList(
    val order: SortOrder,
    val load: Int,
    val before: PagedList.State<MediaItem>,
    val from: Int,
    letters: LetterIndex,
    val likedOnly: Boolean,
    val sourceKey: String?,
    val pages: PagedList<MediaItem>,
) {
    val letters = MutableStateFlow(letters)

    fun tab(kind: LibraryKind, page: PagedList.State<MediaItem>, letters: LetterIndex, sources: List<SourceOption>, server: ServerInfo?, kinds: List<LibraryKind>): LibraryTab {
        val source = sourceChoiceOf(sources, sourceKey)
        val orders = kind.sorts.optionsOn(server)
        val indexed = !letters.isEmpty || (page.isLong && hasLetterIndex(kind, order, server))
        val waits = page.items.isEmpty() && !page.failed && !page.endReached && before.items.isNotEmpty()
        return if (waits) {
            LibraryTab(kind, PagedList.State(before.items, endReached = true, offset = before.offset, start = before.start), order, load - 1, reloading = true, letters = letters, indexed = indexed, likedOnly = likedOnly, source = source, orders = orders, kinds = kinds)
        } else {
            LibraryTab(kind, page, order, load, from = from, letters = letters, indexed = indexed, likedOnly = likedOnly, source = source, orders = orders, kinds = kinds)
        }
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class LibraryViewModel(
    private val fetch: suspend (LibraryKind, Int, Int, SortOrder, likedOnly: Boolean, SourceOption?, seed: Int?) -> Page<MediaItem>,
    private val letterIndex: suspend (LibraryKind, SortOrder, likedOnly: Boolean, SourceOption?) -> List<LetterStart>,
    private val findKinds: suspend () -> List<LibraryKind>,
    private val findSources: suspend (LibraryKind) -> List<SourceOption>,
    private val storedOrder: (LibraryKind) -> SortOrder,
    private val storeOrder: (LibraryKind, SortOrder) -> Unit,
    storedSource: String?,
    private val storeSource: (String?) -> Unit,
    storedKind: LibraryKind,
    private val storeKind: (LibraryKind) -> Unit,
    sessionState: StateFlow<SessionState>,
    changes: Flow<LibraryChange> = emptyFlow(),
    userChanges: Flow<Unit> = emptyFlow(),
) : ViewModel() {
    constructor(
        library: LibraryRepository,
        providers: ProvidersRepository,
        preferences: AccountPreferences,
        session: MaSession,
        changes: Flow<LibraryChange>,
        accountId: String = session.accountId,
    ) : this(
        fetch = library::library,
        letterIndex = library::letterIndex,
        findKinds = library::offeredKinds,
        findSources = { kind -> library.librarySources(kind, providers.names.first { it != ProviderNames.NONE }) },
        storedOrder = { preferences.of(accountId).sort(it.sorts) },
        storeOrder = { kind, order -> preferences.update(accountId) { it.withSort(kind.sorts, order) } },
        storedSource = preferences.of(accountId).librarySource,
        storeSource = { source -> preferences.update(accountId) { it.copy(librarySource = source) } },
        storedKind = preferences.of(accountId).libraryKind,
        storeKind = { kind -> preferences.update(accountId) { it.withLibraryKind(kind) } },
        sessionState = session.state,
        changes = changes,
        userChanges = library.userChanges,
    )

    private var sourceKey = storedSource
    private val finding = mutableMapOf<LibraryKind, Deferred<List<SourceOption>>>()
    private val sources = MutableStateFlow(emptyMap<LibraryKind, List<SourceOption>>())
    private val lists = MutableStateFlow(LibraryKind.entries.associateWith { newList(it, storedOrder(it)) })
    private val selectedKind = MutableStateFlow(storedKind)

    private val kinds = MutableStateFlow<List<LibraryKind>>(LibraryKind.entries)
    private var pendingLoad: Job? = null

    /* Of which the list that is loaded is no longer the server's. */
    private val outdated = mutableSetOf<LibraryKind>()
    private val server = sessionState.map { (it as? SessionState.Ready)?.server }.distinctUntilChanged()

    val tab: StateFlow<LibraryTab> = combine(selectedKind, lists) { kind, lists -> kind to lists.getValue(kind) }
        .distinctUntilChanged()
        .flatMapLatest { (kind, list) ->
            combine(list.pages.state, list.letters, sources, server, kinds) { page, letters, sources, server, kinds ->
                list.tab(kind, page, letters, sources[kind].orEmpty(), server, kinds)
            }
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, selected().tab(selectedKind.value, PagedList.State(), LetterIndex(), emptyList(), null, kinds.value))

    init {
        loadFirstPage()
        viewModelScope.launch { readKinds() }
        viewModelScope.launch { merge(sessionState.newConnections(), userChanges).collectLatest { readKinds() } }
        viewModelScope.launch { followLibrary(changes, sessionState.newConnections(), ::follow, ::readAgain) }
        viewModelScope.launch {
            sessionState.newConnections().collect {
                finding.clear()
                sourcesOf(selectedKind.value)
                lists.value.forEach { (kind, list) ->
                    if (list.pages.state.value.failed) launch { load(kind, list) }
                    if (list.pages.state.value.failedBefore) launch { list.pages.loadBefore() }
                }
            }
        }
    }

    private fun follow(change: LibraryChange): Outdated {
        val byKind = lists.value.mapValues { (kind, list) -> change.outdates(kind, list.pages.state.value.items, list.order, list.likedOnly) }
        outdated += byKind.filterValues { it != Outdated.NO }.keys
        lists.value.values.forEach { list -> list.pages.change { it.after(change) } }
        return byKind.values.max()
    }

    private suspend fun readAgain() = readIfOutdated(selectedKind.value)

    /* In its place, so that nobody who looks at it is taken elsewhere. The lists of the other tabs wait until they are opened. */
    private suspend fun readIfOutdated(kind: LibraryKind) {
        val list = lists.value.getValue(kind)
        if (!outdated.remove(kind) || list.pages.state.value.run { items.isEmpty() && !endReached }) return
        if (!list.pages.refresh()) outdated += kind
        else if (!list.letters.value.isEmpty) lettersOf(kind, list)?.let { list.letters.value = it }
    }

    private suspend fun readKinds() {
        kinds.value = attempt { findKinds() } ?: return
        if (selectedKind.value !in kinds.value) open(kinds.value.first())
    }

    /* Moving across the tabs passes through some on the way to another: a tab's first page is asked
       for, and it is remembered, only once focus has rested on it. */
    fun select(kind: LibraryKind) {
        val list = lists.value.getValue(kind)
        if (kind != selectedKind.value && list.order.isReadAnewOnReturn && list.pages.state.value.items.isNotEmpty()) startAgain(kind, list.order)
        selectedKind.value = kind
        pendingLoad?.cancel()
        pendingLoad = viewModelScope.launch {
            delay(TAB_REST_MILLIS)
            storeKind(kind)
            loadFirstPage()
        }
    }

    fun open(kind: LibraryKind) {
        selectedKind.value = kind
        pendingLoad?.cancel()
        storeKind(kind)
        loadFirstPage()
    }

    /* For the tab beside these: one that focus only passed through on the way there is not the last one. */
    fun leave() {
        pendingLoad?.cancel()
    }

    /* A new list, so a page still on its way for the order before never lands in it. */
    fun sort(order: SortOrder) {
        val kind = selectedKind.value
        if (order == selected().order && order != SortOrder.RANDOM) return
        storeOrder(kind, order)
        startAgain(kind, order)
        open(kind)
    }

    /* Which loaded item to go to; null where the letter is not loaded, and the list opens there. The index is then asked for
       again, as the library may have changed since the list was loaded. */
    fun jumpTo(start: LetterStart): MediaItem? {
        val kind = selectedKind.value
        val list = selected()
        pendingLoad?.cancel()
        list.pages.state.value.loadedAt(start.offset, LETTER_AHEAD, LETTER_BEHIND)?.let { return it }
        pendingLoad = viewModelScope.launch {
            delay(LETTER_REST_MILLIS)
            val letters = lettersOf(kind, list)?.takeIf { it.offers(start.letter) } ?: list.letters.value
            startAgain(kind, list.order, from = letters.startOf(start.letter)?.offset ?: start.offset, letters)
            loadFirstPage()
        }
        return null
    }

    private suspend fun lettersOf(kind: LibraryKind, list: SortedList): LetterIndex? =
        attempt { letterIndex(kind, list.order, list.likedOnly, sourceOf(kind, list.sourceKey)) }?.let(::LetterIndex)

    fun toTop() {
        val list = selected()
        startAgain(selectedKind.value, list.order, letters = list.letters.value)
        open(selectedKind.value)
    }

    fun showLikedOnly(likedOnly: Boolean) {
        startAgain(selectedKind.value, selected().order, likedOnly = likedOnly)
        open(selectedKind.value)
    }

    /* The other tabs' lists load again when they are next opened. */
    fun showSource(key: String?) {
        if (key == tab.value.source.current?.key) return
        sourceKey = key
        storeSource(key)
        lists.value.forEach { (kind, list) -> startAgain(kind, list.order) }
        open(selectedKind.value)
    }

    private fun sourcesOf(kind: LibraryKind): Deferred<List<SourceOption>> = finding.getOrPut(kind) {
        viewModelScope.async { findSources(kind).also { found -> sources.update { it + (kind to found) } } }
    }

    private suspend fun sourceOf(kind: LibraryKind, key: String?): SourceOption? =
        key?.let { sourceChoiceOf(sourcesOf(kind).await(), it).current }

    private fun startAgain(
        kind: LibraryKind,
        order: SortOrder,
        from: Int = 0,
        letters: LetterIndex = LetterIndex(),
        likedOnly: Boolean = lists.value.getValue(kind).likedOnly,
    ) = lists.update {
        val current = it.getValue(kind)
        val shown = current.pages.state.value.takeIf { page -> page.items.isNotEmpty() } ?: current.before
        it + (kind to newList(kind, order, current.load + 1, shown, from, letters, likedOnly))
    }

    private fun loadFirstPage() {
        sourcesOf(selectedKind.value)
        val page = selected().pages.state.value
        if (page.items.isEmpty() && !page.loading && !page.failed && !page.endReached) loadMore()
        if (selectedKind.value in outdated) viewModelScope.launch { readIfOutdated(selectedKind.value) }
    }

    fun loadMore() {
        val kind = selectedKind.value
        val list = selected()
        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) { load(kind, list) }
    }

    fun loadBefore() {
        if (tab.value.reloading) return
        val pages = selected().pages
        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) { pages.loadBefore() }
    }

    private suspend fun load(kind: LibraryKind, list: SortedList) {
        list.pages.loadMore()
        if (!list.pages.state.value.isLong || !list.letters.value.isEmpty) return
        lettersOf(kind, list)?.takeIf { it.leadsSomewhere }?.let { list.letters.value = it }
    }

    private fun selected() = lists.value.getValue(selectedKind.value)

    private fun newList(
        kind: LibraryKind,
        order: SortOrder,
        load: Int = 0,
        before: PagedList.State<MediaItem> = PagedList.State(),
        from: Int = 0,
        letters: LetterIndex = LetterIndex(),
        likedOnly: Boolean = false,
        source: String? = sourceKey,
        seed: Int? = order.newSeed(),
    ) = SortedList(
        order,
        load,
        before,
        from,
        letters,
        likedOnly,
        source,
        PagedList(LIBRARY_PAGE_SIZE, MediaItem::uri, start = (from - LETTER_BEHIND).coerceAtLeast(0)) { offset, limit -> fetch(kind, offset, limit, order, likedOnly, sourceOf(kind, source), seed) },
    )
}
