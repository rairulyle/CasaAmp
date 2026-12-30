package com.skullpluggery.casaamp.core.library

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex

/* `rawSize` counts every item the server sent, including those that could not be decoded. */
data class Page<T>(val items: List<T>, val rawSize: Int)

/* A list that changes between two pages can send an item again; `keyOf` says when two items are the same. A list that
   starts further on, at `start`, also grows backwards from there. */
class PagedList<T>(
    private val pageSize: Int,
    private val keyOf: (T) -> Any? = { it },
    start: Int = 0,
    private val fetch: suspend (offset: Int, limit: Int) -> Page<T>,
) {
    /* `items` are the server's from `start` up to `offset`, which can be fewer than was asked for. */
    data class State<T>(
        val items: List<T> = emptyList(),
        val loading: Boolean = false,
        val endReached: Boolean = false,
        val failed: Boolean = false,
        val offset: Int = 0,
        val start: Int = 0,
        val failedBefore: Boolean = false,
    )

    private val _state = MutableStateFlow(State<T>(offset = start, start = start))
    val state: StateFlow<State<T>> = _state.asStateFlow()

    /* One each: the first page can have more to load on both sides at once. */
    private val loadingMore = Mutex()
    private val loadingBefore = Mutex()

    suspend fun loadMore() {
        if (!loadingMore.tryLock()) return
        try {
            val current = _state.value
            if (current.endReached) return
            _state.update { it.copy(loading = true, failed = false) }
            val page = try {
                fetch(current.offset, pageSize)
            } catch (e: CancellationException) {
                _state.update { it.copy(loading = false, failed = current.failed) }
                throw e
            } catch (_: Exception) {
                _state.update { it.copy(loading = false, failed = true) }
                return
            }
            _state.update {
                it.copy(
                    items = it.items + it.newOf(page),
                    loading = false,
                    endReached = page.rawSize < pageSize,
                    offset = it.offset + page.rawSize,
                )
            }
        } finally {
            loadingMore.unlock()
        }
    }

    suspend fun loadBefore() {
        if (!loadingBefore.tryLock()) return
        try {
            val end = _state.value.start
            if (end == 0) return
            _state.update { it.copy(failedBefore = false) }
            val start = (end - pageSize).coerceAtLeast(0)
            val page = try {
                fetch(start, end - start)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _state.update { it.copy(failedBefore = true) }
                return
            }
            _state.update { it.copy(items = it.newOf(page) + it.items, start = start) }
        } finally {
            loadingBefore.unlock()
        }
    }

    /* Of an item that the server's list no longer has. */
    fun remove(gone: (T) -> Boolean) = _state.update { state ->
        val left = state.items.filterNot(gone)
        state.copy(items = left, offset = state.offset - (state.items.size - left.size))
    }

    private fun State<T>.newOf(page: Page<T>): List<T> {
        val seen = items.mapTo(mutableSetOf(), keyOf)
        return page.items.filter { seen.add(keyOf(it)) }
    }
}

/* For a grid of `columns`: without the items of a first row that is not loaded whole, until what comes before them is there.
   Each item then has the column of its place in the whole list, so none moves to another when more is loaded in front. */
fun <T> PagedList.State<T>.inWholeRows(columns: Int): PagedList.State<T> {
    val cut = ((columns - start % columns) % columns).coerceAtMost(items.lastIndex)
    return if (cut > 0) copy(items = items.drop(cut), start = start + cut) else this
}
