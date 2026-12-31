package com.skullpluggery.casaamp.core.library

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.flow.transformWhile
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

    /* What `by` leaves out is no longer in the server's list either. */
    fun change(by: (List<T>) -> List<T>) = _state.update { state ->
        val items = by(state.items)
        state.copy(items = items, offset = state.offset - (state.items.size - items.size))
    }

    /** Reads what is loaded again and puts it in place of what shows; false when that failed, and all stays as it is. */
    suspend fun refresh(): Boolean {
        while (true) {
            val before = state.first { !it.loading }
            val read = try {
                readAgain(before.start, before.offset)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                return false
            }
            val now = _state.value
            val sameRange = !now.loading && now.start == before.start && now.offset == before.offset
            if (sameRange && _state.compareAndSet(now, read)) return true
        }
    }

    /* A list that no longer reaches as far as `start` is read from its beginning. */
    private tailrec suspend fun readAgain(start: Int, end: Int): State<T> {
        val pages = generateSequence(start) { it + pageSize }.takeWhile { it == start || it < end }
            .asFlow().map { fetch(it, pageSize) }
            .transformWhile { page ->
                emit(page)
                page.rawSize == pageSize
            }.toList()
        val size = pages.sumOf { it.rawSize }
        if (size == 0 && start > 0) return readAgain(0, end - start)
        return State(
            items = pages.flatMap { it.items }.distinctBy(keyOf),
            endReached = pages.last().rawSize < pageSize,
            offset = start + size,
            start = start,
        )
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
