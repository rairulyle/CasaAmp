package com.skullpluggery.casaamp.ui.common

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.skullpluggery.casaamp.core.api.MaException
import com.skullpluggery.casaamp.core.api.NotConnectedException
import com.skullpluggery.casaamp.core.library.LibraryRepository
import com.skullpluggery.casaamp.core.library.SearchResults
import com.skullpluggery.casaamp.core.prefs.AccountPreferences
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
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private const val TYPING_PAUSE_MILLIS = 400L
private const val MIN_QUERY_LENGTH = 2

data class SearchAnswer(val query: String, val results: SearchResults)

// `attempt` makes a retry of the same text a new value.
private data class Wanted(val text: String, val attempt: Int, val typing: Boolean)

class SearchViewModel(
    private val search: suspend (String) -> SearchResults,
    recentSearches: Flow<List<String>>,
    private val remember: (String) -> Unit,
    private val forgetAll: () -> Unit,
    sessionState: StateFlow<SessionState>,
) : ViewModel() {
    constructor(library: LibraryRepository, preferences: AccountPreferences, session: MaSession, accountId: String = session.accountId) : this(
        search = { library.search(it) },
        recentSearches = preferences.choices(accountId).map { it.recentSearches },
        remember = { query -> preferences.update(accountId) { it.withSearch(query) } },
        forgetAll = { preferences.update(accountId) { it.copy(recentSearches = emptyList()) } },
        sessionState = session.state,
    )

    val recent: StateFlow<List<String>> = recentSearches.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val query = TextFieldState()

    private val _results = MutableStateFlow<Loadable<SearchAnswer>?>(null)
    val results: StateFlow<Loadable<SearchAnswer>?> = _results.asStateFlow()

    /* The last answer, kept on screen (dimmed) while the next search loads or after it fails. */
    private val _shown = MutableStateFlow<SearchAnswer?>(null)
    val shown: StateFlow<SearchAnswer?> = _shown.asStateFlow()

    private val wanted = MutableStateFlow<Wanted?>(null)
    private var attempts = 0

    init {
        viewModelScope.launch {
            snapshotFlow { typed() }.collect { text -> if (wanted.value?.text != text) want(text, typing = true) }
        }
        viewModelScope.launch {
            wanted.collectLatest { wanted ->
                if (wanted == null) {
                    _results.value = null
                    _shown.value = null
                    return@collectLatest
                }
                val known = _shown.value?.takeIf { wanted.typing && it.query == wanted.text }
                if (known != null) {
                    _results.value = Loadable.Ready(known)
                    return@collectLatest
                }
                /* What is shown stops being current at the first changed letter; the search itself waits for a pause. */
                if (_results.value != null) _results.value = Loadable.Loading
                if (wanted.typing) delay(TYPING_PAUSE_MILLIS)
                _results.value = Loadable.Loading
                val answer = attempt { search(wanted.text) }?.let { SearchAnswer(wanted.text, it) }
                answer?.let { _shown.value = it }
                if (answer != null && !wanted.typing && !answer.results.isEmpty) remember(answer.query)
                _results.value = answer?.let { Loadable.Ready(it) } ?: Loadable.Failed
            }
        }
        viewModelScope.launch {
            sessionState.newConnections().collect { if (_results.value == Loadable.Failed) wanted.update { it?.copy(attempt = ++attempts) } }
        }
    }

    fun searchNow() = want(typed(), typing = false)

    fun retry() = searchNow()

    fun searchFor(recent: String) {
        query.setTextAndPlaceCursorAtEnd(recent)
        searchNow()
    }

    /* Results come while typing, and most of the texts on the way were never meant: a search is remembered once it is
       asked for with the search key or one of its results is opened. */
    fun resultOpened() {
        _shown.value?.let { remember(it.query) }
    }

    fun clearRecent() = forgetAll()

    private fun want(text: String, typing: Boolean) {
        wanted.value = if (text.length < MIN_QUERY_LENGTH) null else Wanted(text, ++attempts, typing)
    }

    private fun typed() = query.text.toString().trim()

    private suspend fun <T> attempt(block: suspend () -> T): T? = try {
        block()
    } catch (_: MaException) {
        null
    } catch (_: NotConnectedException) {
        null
    }
}
