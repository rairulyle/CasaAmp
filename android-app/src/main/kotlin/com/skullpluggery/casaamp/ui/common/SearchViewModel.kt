package com.skullpluggery.casaamp.ui.common

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.skullpluggery.casaamp.core.api.attempt
import com.skullpluggery.casaamp.core.library.LibraryChange
import com.skullpluggery.casaamp.core.library.LibraryRepository
import com.skullpluggery.casaamp.core.library.Outdated
import com.skullpluggery.casaamp.core.library.SearchResults
import com.skullpluggery.casaamp.core.library.SourceChoice
import com.skullpluggery.casaamp.core.library.SourceOption
import com.skullpluggery.casaamp.core.library.after
import com.skullpluggery.casaamp.core.library.followLibrary
import com.skullpluggery.casaamp.core.library.sourceChoiceOf
import com.skullpluggery.casaamp.core.prefs.AccountPreferences
import com.skullpluggery.casaamp.core.providers.ProviderNames
import com.skullpluggery.casaamp.core.providers.ProvidersRepository
import com.skullpluggery.casaamp.core.session.MaSession
import com.skullpluggery.casaamp.core.session.SessionState
import com.skullpluggery.casaamp.core.session.newConnections
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private const val TYPING_PAUSE_MILLIS = 400L
private const val MIN_QUERY_LENGTH = 2
private const val QUERY_KEY = "query"

data class SearchAnswer(val query: String, val results: SearchResults, val sourceKey: String? = null)

// `attempt` makes a retry of the same text a new value.
private data class Wanted(val text: String, val sourceKey: String?, val attempt: Int, val typing: Boolean)

class SearchViewModel(
    private val search: suspend (String, SourceOption?) -> SearchResults,
    private val sources: Flow<List<SourceOption>>,
    storedSource: String?,
    private val storeSource: (String?) -> Unit,
    recentSearches: Flow<List<String>>,
    private val remember: (String) -> Unit,
    private val forgetAll: () -> Unit,
    sessionState: StateFlow<SessionState>,
    private val saved: SavedStateHandle,
    changes: Flow<LibraryChange> = emptyFlow(),
) : ViewModel() {
    constructor(
        library: LibraryRepository,
        providers: ProvidersRepository,
        preferences: AccountPreferences,
        session: MaSession,
        saved: SavedStateHandle,
        changes: Flow<LibraryChange>,
        accountId: String = session.accountId,
    ) : this(
        search = { query, source -> library.search(query, source) },
        sources = providers.names.filter { it != ProviderNames.NONE }.map { it.searchSources() },
        storedSource = preferences.of(accountId).searchSource,
        storeSource = { source -> preferences.update(accountId) { it.copy(searchSource = source) } },
        recentSearches = preferences.choices(accountId).map { it.recentSearches },
        remember = { query -> preferences.update(accountId) { it.withSearch(query) } },
        forgetAll = { preferences.update(accountId) { it.copy(recentSearches = emptyList()) } },
        sessionState = session.state,
        saved = saved,
        changes = changes,
    )

    val recent: StateFlow<List<String>> = recentSearches.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val sourceKey = MutableStateFlow(storedSource)
    val source: StateFlow<SourceChoice> = combine(sources, sourceKey, ::sourceChoiceOf).stateIn(viewModelScope, SharingStarted.Eagerly, SourceChoice())

    val query = TextFieldState(saved.get<String>(QUERY_KEY).orEmpty())

    private val _results = MutableStateFlow<Loadable<SearchAnswer>?>(null)
    val results: StateFlow<Loadable<SearchAnswer>?> = _results.asStateFlow()

    /* The last answer, kept on screen (dimmed) while the next search loads or after it fails. */
    private val _shown = MutableStateFlow<SearchAnswer?>(null)
    val shown: StateFlow<SearchAnswer?> = _shown.asStateFlow()

    private val wanted = MutableStateFlow<Wanted?>(null)
    private var attempts = 0

    init {
        viewModelScope.launch {
            snapshotFlow { typed() }.collect { text ->
                saved[QUERY_KEY] = text
                if (wanted.value?.text != text) want(text, typing = true)
            }
        }
        viewModelScope.launch {
            wanted.collectLatest { wanted ->
                if (wanted == null) {
                    _results.value = null
                    _shown.value = null
                    return@collectLatest
                }
                val answered = _shown.value?.takeIf { it.query == wanted.text }
                val known = answered?.takeIf { wanted.typing && it.sourceKey == wanted.sourceKey }
                if (known != null) {
                    _results.value = Loadable.Ready(known)
                    return@collectLatest
                }
                /* What is shown stops being current at the first changed letter; the search itself waits for a pause. */
                if (_results.value != null) _results.value = Loadable.Loading
                if (wanted.typing && answered == null) delay(TYPING_PAUSE_MILLIS)
                _results.value = Loadable.Loading
                val answer = attempt { search(wanted.text, sourceOf(wanted.sourceKey)) }?.let { SearchAnswer(wanted.text, it, wanted.sourceKey) }
                answer?.let { _shown.value = it }
                if (answer != null && !wanted.typing && !answer.results.isEmpty) remember(answer.query)
                _results.value = answer?.let { Loadable.Ready(it) } ?: Loadable.Failed
            }
        }
        viewModelScope.launch {
            sessionState.newConnections().collect { if (_results.value == Loadable.Failed) wanted.update { it?.copy(attempt = ++attempts) } }
        }
        viewModelScope.launch { followLibrary(changes, sessionState.newConnections(), ::follow, ::readAgain) }
    }

    /* A service still has what left the library, so the search can find it there instead. */
    private fun follow(change: LibraryChange): Outdated {
        val before = _shown.value ?: return Outdated.NO
        val after = before.copy(results = before.results.after(change))
        show(before, after)
        return if (change == LibraryChange.Unheard || change is LibraryChange.Removed && after != before) Outdated.YES else Outdated.NO
    }

    private suspend fun readAgain() {
        val shown = _shown.value ?: return
        attempt { search(shown.query, sourceOf(shown.sourceKey)) }?.let { found -> _shown.value?.takeIf { it.isFor(shown) }?.let { show(it, it.copy(results = found)) } }
    }

    private fun show(before: SearchAnswer, after: SearchAnswer) {
        _shown.value = after
        _results.update { if (it == Loadable.Ready(before)) Loadable.Ready(after) else it }
    }

    private fun SearchAnswer.isFor(other: SearchAnswer) = query == other.query && sourceKey == other.sourceKey

    fun searchNow() = want(typed(), typing = false)

    fun retry() = searchNow()

    fun searchFor(text: String) {
        query.setTextAndPlaceCursorAtEnd(text)
        searchNow()
    }

    /* Results come while typing, and most of the texts on the way were never meant: a search is remembered once it is
       asked for with the search key or one of its results is opened. */
    fun resultOpened() {
        _shown.value?.let { remember(it.query) }
    }

    fun clearRecent() = forgetAll()

    fun showSource(key: String?) {
        if (key == source.value.current?.key) return
        sourceKey.value = key
        storeSource(key)
        wanted.update { it?.copy(sourceKey = key, attempt = ++attempts) }
    }

    private suspend fun sourceOf(key: String?): SourceOption? = key?.let { sourceChoiceOf(sources.first(), it).current }

    private fun want(text: String, typing: Boolean) {
        wanted.value = if (text.length < MIN_QUERY_LENGTH) null else Wanted(text, sourceKey.value, ++attempts, typing)
    }

    private fun typed() = query.text.toString().trim()
}
