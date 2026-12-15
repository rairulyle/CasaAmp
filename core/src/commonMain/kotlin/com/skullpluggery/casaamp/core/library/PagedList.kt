package com.skullpluggery.casaamp.core.library

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex

/* `rawSize` counts every item the server sent, including those that could not be decoded. */
data class Page<T>(val items: List<T>, val rawSize: Int)

/* A list that changes between two pages can send an item again; `keyOf` says when two items are the same. */
class PagedList<T>(
    private val pageSize: Int,
    private val keyOf: (T) -> Any? = { it },
    private val fetch: suspend (offset: Int, limit: Int) -> Page<T>,
) {
    data class State<T>(
        val items: List<T> = emptyList(),
        val loading: Boolean = false,
        val endReached: Boolean = false,
        val failed: Boolean = false,
        val offset: Int = 0,
    )

    private val _state = MutableStateFlow(State<T>())
    val state: StateFlow<State<T>> = _state.asStateFlow()
    private val loading = Mutex()
    private val seen = mutableSetOf<Any?>()

    suspend fun loadMore() {
        if (!loading.tryLock()) return
        try {
            val current = _state.value
            if (current.endReached) return
            _state.value = current.copy(loading = true, failed = false)
            val page = try {
                fetch(current.offset, pageSize)
            } catch (e: CancellationException) {
                _state.value = current
                throw e
            } catch (_: Exception) {
                _state.value = current.copy(failed = true)
                return
            }
            val fresh = page.items.filter { seen.add(keyOf(it)) }
            _state.value = State(current.items + fresh, endReached = page.rawSize < pageSize, offset = current.offset + page.rawSize)
        } finally {
            loading.unlock()
        }
    }
}
