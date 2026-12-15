package com.skullpluggery.casaamp.ui.common

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.skullpluggery.casaamp.core.api.MaException
import com.skullpluggery.casaamp.core.api.NotConnectedException
import com.skullpluggery.casaamp.core.library.LibraryRepository
import com.skullpluggery.casaamp.core.library.SearchResults
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private const val TYPING_PAUSE_MILLIS = 400L
private const val MIN_QUERY_LENGTH = 2

data class SearchAnswer(val query: String, val results: SearchResults)

class SearchViewModel(private val search: suspend (String) -> SearchResults) : ViewModel() {
    constructor(library: LibraryRepository) : this({ library.search(it) })

    val query = TextFieldState()

    private val _results = MutableStateFlow<Loadable<SearchAnswer>?>(null)
    val results: StateFlow<Loadable<SearchAnswer>?> = _results.asStateFlow()

    private val retries = MutableStateFlow(0)

    init {
        viewModelScope.launch {
            val typed = snapshotFlow { query.text.toString().trim() }.distinctUntilChanged()
            var lastRetry = retries.value
            combine(typed, retries, ::Pair).collectLatest { (text, retry) ->
                val retrying = retry != lastRetry
                lastRetry = retry
                if (text.length < MIN_QUERY_LENGTH) {
                    _results.value = null
                    return@collectLatest
                }
                if (!retrying) delay(TYPING_PAUSE_MILLIS)
                _results.value = Loadable.Loading
                _results.value = attempt { search(text) }?.let { Loadable.Ready(SearchAnswer(text, it)) } ?: Loadable.Failed
            }
        }
    }

    fun retry() = retries.update { it + 1 }

    private suspend fun <T> attempt(block: suspend () -> T): T? = try {
        block()
    } catch (_: MaException) {
        null
    } catch (_: NotConnectedException) {
        null
    }
}
