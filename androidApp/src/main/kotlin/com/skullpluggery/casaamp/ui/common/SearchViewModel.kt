package com.skullpluggery.casaamp.ui.common

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.skullpluggery.casaamp.core.api.MaException
import com.skullpluggery.casaamp.core.api.NotConnectedException
import com.skullpluggery.casaamp.core.library.LibraryRepository
import com.skullpluggery.casaamp.core.library.SearchResults
import com.skullpluggery.casaamp.core.session.MaSession
import com.skullpluggery.casaamp.core.session.SessionState
import com.skullpluggery.casaamp.core.session.newConnections
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

private const val TYPING_PAUSE_MILLIS = 400L
private const val MIN_QUERY_LENGTH = 2

data class SearchAnswer(val query: String, val results: SearchResults)

// `attempt` makes a retry of the same text a new value.
private data class Wanted(val text: String, val attempt: Int)

class SearchViewModel(private val search: suspend (String) -> SearchResults, sessionState: StateFlow<SessionState>) : ViewModel() {
    constructor(library: LibraryRepository, session: MaSession) : this({ library.search(it) }, session.state)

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
            snapshotFlow { typed() }.distinctUntilChanged().collectLatest { text ->
                if (text.length < MIN_QUERY_LENGTH) {
                    wanted.value = null
                    return@collectLatest
                }
                delay(TYPING_PAUSE_MILLIS)
                if (wanted.value?.text != text) wanted.value = Wanted(text, ++attempts)
            }
        }
        viewModelScope.launch {
            wanted.collectLatest { wanted ->
                if (wanted == null) {
                    _results.value = null
                    _shown.value = null
                    return@collectLatest
                }
                _results.value = Loadable.Loading
                val answer = attempt { search(wanted.text) }?.let { SearchAnswer(wanted.text, it) }
                answer?.let { _shown.value = it }
                _results.value = answer?.let { Loadable.Ready(it) } ?: Loadable.Failed
            }
        }
        viewModelScope.launch {
            sessionState.newConnections().collect { if (_results.value == Loadable.Failed) retry() }
        }
    }

    fun searchNow() {
        val text = typed()
        wanted.value = if (text.length < MIN_QUERY_LENGTH) null else Wanted(text, ++attempts)
    }

    fun retry() = searchNow()

    private fun typed() = query.text.toString().trim()

    private suspend fun <T> attempt(block: suspend () -> T): T? = try {
        block()
    } catch (_: MaException) {
        null
    } catch (_: NotConnectedException) {
        null
    }
}
