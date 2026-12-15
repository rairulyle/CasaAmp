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
        pageOf((offset until minOf(offset + limit, total)).toList())
    }

    private fun pageOf(items: List<Int>, rawSize: Int = items.size) = Page(items, rawSize)

    @Test fun loadsPagesInOrder() = runTest {
        val paged = pagedOf(total = 10)
        paged.loadMore()
        assertEquals(listOf(0, 1, 2), paged.state.value.items)
        paged.loadMore()
        assertEquals(PagedList.State((0..5).toList(), offset = 6), paged.state.value)
        assertEquals(listOf(0 to 3, 3 to 3), requests)
    }

    @Test fun shortPageEndsTheList() = runTest {
        val paged = pagedOf(total = 5)
        paged.loadMore()
        paged.loadMore()
        assertEquals(PagedList.State((0..4).toList(), endReached = true, offset = 5), paged.state.value)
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
            pageOf(listOf(1, 2, 3))
        }
        repeat(3) { launch { paged.loadMore() } }
        runCurrent()
        assertTrue(paged.state.value.loading)
        gate.complete(Unit)
        runCurrent()
        assertEquals(listOf(0 to 3), requests)
        assertEquals(PagedList.State(listOf(1, 2, 3), offset = 3), paged.state.value)
    }

    @Test fun cancelledLoadLeavesTheListUsable() = runTest {
        val gate = CompletableDeferred<Unit>()
        val paged = PagedList(3) { offset, limit ->
            requests += offset to limit
            gate.await()
            pageOf((offset until offset + limit).toList())
        }
        val job = launch { paged.loadMore() }
        runCurrent()
        assertTrue(paged.state.value.loading)
        job.cancel()
        runCurrent()
        assertFalse(paged.state.value.loading)
        gate.complete(Unit)
        paged.loadMore()
        assertEquals(PagedList.State(listOf(0, 1, 2), offset = 3), paged.state.value)
        assertEquals(listOf(0 to 3, 0 to 3), requests)
    }

    @Test fun failureIsRetriedOnTheSamePage() = runTest {
        var failing = false
        val paged = PagedList(3) { offset, limit ->
            requests += offset to limit
            if (failing) throw MaException(999, "busy")
            pageOf((offset until offset + limit).toList())
        }
        paged.loadMore()
        failing = true
        paged.loadMore()
        assertEquals(PagedList.State(listOf(0, 1, 2), failed = true, offset = 3), paged.state.value)
        failing = false
        paged.loadMore()
        assertEquals(PagedList.State((0..5).toList(), offset = 6), paged.state.value)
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

    @Test fun aSkippedItemDoesNotEndTheList() = runTest {
        val paged = PagedList(3) { offset, limit ->
            requests += offset to limit
            if (offset == 0) pageOf(listOf(0, 2), rawSize = 3) else pageOf(listOf(3))
        }
        paged.loadMore()
        assertEquals(PagedList.State(listOf(0, 2), offset = 3), paged.state.value)
        paged.loadMore()
        assertEquals(PagedList.State(listOf(0, 2, 3), endReached = true, offset = 4), paged.state.value)
    }

    @Test fun offsetsFollowTheRawReplySize() = runTest {
        val paged = PagedList(3) { offset, limit ->
            requests += offset to limit
            val raw = (offset until minOf(offset + limit, 8)).toList()
            pageOf(raw.filter { it % 2 == 0 }, rawSize = raw.size)
        }
        repeat(3) { paged.loadMore() }
        assertEquals(listOf(0 to 3, 3 to 3, 6 to 3), requests)
        assertEquals(PagedList.State(listOf(0, 2, 4, 6), endReached = true, offset = 8), paged.state.value)
    }

    @Test fun aPageThatAddsNothingNewStillChangesTheState() = runTest {
        val paged = PagedList(3, keyOf = { it }) { offset, _ ->
            requests += offset to 3
            if (offset == 3) pageOf(listOf(0, 1, 2)) else pageOf((offset until offset + 3).toList())
        }
        paged.loadMore()
        val before = paged.state.value
        paged.loadMore()
        assertEquals(before.items, paged.state.value.items)
        assertFalse(paged.state.value.endReached)
        assertEquals(6, paged.state.value.offset)
        assertTrue(before != paged.state.value)
        paged.loadMore()
        assertEquals(listOf(0 to 3, 3 to 3, 6 to 3), requests)
    }

    @Test fun anItemRepeatedOnALaterPageIsKeptOnce() = runTest {
        val paged = PagedList(3, keyOf = { it }) { offset, _ ->
            if (offset == 0) pageOf(listOf(0, 1, 2)) else pageOf(listOf(2, 3))
        }
        paged.loadMore()
        paged.loadMore()
        assertEquals(PagedList.State(listOf(0, 1, 2, 3), endReached = true, offset = 5), paged.state.value)
    }
}
