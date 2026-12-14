package com.skullpluggery.casaamp.core.library

import com.skullpluggery.casaamp.core.api.MaException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class PagedListTest {
    private val requests = mutableListOf<Pair<Int, Int>>()

    private fun pagedOf(total: Int, pageSize: Int = 3) = PagedList(pageSize) { offset, limit ->
        requests += offset to limit
        (offset until minOf(offset + limit, total)).toList()
    }

    @Test fun loadsPagesInOrder() = runTest {
        val paged = pagedOf(total = 10)
        paged.loadMore()
        assertEquals(listOf(0, 1, 2), paged.state.value.items)
        paged.loadMore()
        assertEquals(PagedList.State((0..5).toList()), paged.state.value)
        assertEquals(listOf(0 to 3, 3 to 3), requests)
    }

    @Test fun shortPageEndsTheList() = runTest {
        val paged = pagedOf(total = 5)
        paged.loadMore()
        paged.loadMore()
        assertEquals(PagedList.State((0..4).toList(), endReached = true), paged.state.value)
    }

    @Test fun emptyFirstPageEndsWithNoItems() = runTest {
        val paged = pagedOf(total = 0)
        paged.loadMore()
        assertEquals(PagedList.State<Int>(endReached = true), paged.state.value)
    }

    @Test fun concurrentLoadMoreFetchesOnce() = runTest {
        val gate = CompletableDeferred<Unit>()
        val paged = PagedList(3) { offset, limit ->
            requests += offset to limit
            gate.await()
            listOf(1, 2, 3)
        }
        repeat(3) { launch { paged.loadMore() } }
        runCurrent()
        assertTrue(paged.state.value.loading)
        gate.complete(Unit)
        runCurrent()
        assertEquals(listOf(0 to 3), requests)
        assertEquals(PagedList.State(listOf(1, 2, 3)), paged.state.value)
    }

    @Test fun cancelledLoadLeavesTheListUsable() = runTest {
        val gate = CompletableDeferred<Unit>()
        val paged = PagedList(3) { offset, limit ->
            requests += offset to limit
            gate.await()
            (offset until offset + limit).toList()
        }
        val job = launch { paged.loadMore() }
        runCurrent()
        assertTrue(paged.state.value.loading)
        job.cancel()
        runCurrent()
        assertFalse(paged.state.value.loading)
        gate.complete(Unit)
        paged.loadMore()
        assertEquals(PagedList.State(listOf(0, 1, 2)), paged.state.value)
        assertEquals(listOf(0 to 3, 0 to 3), requests)
    }

    @Test fun failureIsRetriedOnTheSamePage() = runTest {
        var failing = false
        val paged = PagedList(3) { offset, limit ->
            requests += offset to limit
            if (failing) throw MaException(999, "busy")
            (offset until offset + limit).toList()
        }
        paged.loadMore()
        failing = true
        paged.loadMore()
        assertEquals(PagedList.State(listOf(0, 1, 2), failed = true), paged.state.value)
        failing = false
        paged.loadMore()
        assertEquals(PagedList.State((0..5).toList()), paged.state.value)
        assertEquals(listOf(0 to 3, 3 to 3, 3 to 3), requests)
    }

    @Test fun nothingIsFetchedAfterTheEnd() = runTest {
        val paged = pagedOf(total = 2)
        paged.loadMore()
        paged.loadMore()
        paged.loadMore()
        assertEquals(listOf(0 to 3), requests)
        assertFalse(paged.state.value.loading)
        assertTrue(paged.state.value.endReached)
    }
}
