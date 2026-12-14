package com.skullpluggery.casaamp.core.library

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex

class PagedList<T>(private val pageSize: Int, private val fetch: suspend (offset: Int, limit: Int) -> List<T>) {
    data class State<T>(
        val items: List<T> = emptyList(),
        val loading: Boolean = false,
        val endReached: Boolean = false,
        val failed: Boolean = false,
    )

    private val _state = MutableStateFlow(State<T>())
    val state: StateFlow<State<T>> = _state.asStateFlow()
    private val loading = Mutex()

    suspend fun loadMore() {
        if (!loading.tryLock()) return
        try {
            val current = _state.value
            if (current.endReached) return
            _state.value = current.copy(loading = true, failed = false)
            val page = try {
                fetch(current.items.size, pageSize)
            } catch (e: CancellationException) {
                _state.value = current
                throw e
            } catch (_: Exception) {
                _state.value = current.copy(failed = true)
                return
            }
            _state.value = State(current.items + page, endReached = page.size < pageSize)
        } finally {
            loading.unlock()
        }
    }
}
