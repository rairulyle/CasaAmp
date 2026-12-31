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

    private fun startingAt(start: Int, total: Int) = PagedList(3, start = start) { offset, limit ->
        requests += offset to limit
        pageOf((offset until minOf(offset + limit, total)).toList())
    }

    @Test fun aListThatStartsFurtherOnGrowsBothWaysWithoutGapsOrRepeats() = runTest {
        val paged = startingAt(start = 5, total = 10)
        assertEquals(PagedList.State(offset = 5, start = 5), paged.state.value)
        paged.loadMore()
        assertEquals(PagedList.State(listOf(5, 6, 7), offset = 8, start = 5), paged.state.value)
        paged.loadBefore()
        assertEquals((2..7).toList(), paged.state.value.items)
        paged.loadMore()
        paged.loadBefore()
        assertEquals(PagedList.State((0..9).toList(), endReached = true, offset = 10, start = 0), paged.state.value)
        paged.loadBefore()
        assertEquals(listOf(5 to 3, 2 to 3, 8 to 3, 0 to 2), requests)
    }

    @Test fun bothSidesCanLoadAtOnce() = runTest {
        val gate = CompletableDeferred<Unit>()
        val paged = PagedList(3, start = 6) { offset, limit ->
            requests += offset to limit
            if (requests.size > 1) gate.await()
            pageOf((offset until offset + limit).toList())
        }
        paged.loadMore()
        repeat(2) {
            launch { paged.loadMore() }
            launch { paged.loadBefore() }
        }
        runCurrent()
        assertEquals(listOf(6 to 3, 9 to 3, 3 to 3), requests)
        gate.complete(Unit)
        runCurrent()
        assertEquals(PagedList.State((3..11).toList(), offset = 12, start = 3), paged.state.value)
    }

    @Test fun anItemPickedByItsPlaceIsStillTheSameOnceMoreIsLoadedInFront() = runTest {
        val paged = startingAt(start = 5, total = 10)
        paged.loadMore()
        val picked = paged.state.value.loadedAt(6)
        paged.loadBefore()
        assertEquals(listOf<Int?>(6, 6), listOf(picked, paged.state.value.loadedAt(6)))
    }

    @Test fun aFailureBeforeTheStartIsRetriedAndLeavesTheRest() = runTest {
        var failing = true
        val paged = PagedList(3, start = 4) { offset, limit ->
            if (failing && offset < 4) throw MaException(999, "busy")
            pageOf((offset until offset + limit).toList())
        }
        paged.loadMore()
        paged.loadBefore()
        assertEquals(PagedList.State(listOf(4, 5, 6), offset = 7, start = 4, failedBefore = true), paged.state.value)
        failing = false
        paged.loadBefore()
        assertEquals(PagedList.State((1..6).toList(), offset = 7, start = 1), paged.state.value)
    }

    @Test fun anItemThatMovedAcrossTheStartIsKeptOnce() = runTest {
        val paged = PagedList(3, start = 3) { offset, _ -> if (offset == 3) pageOf(listOf(2, 3, 4)) else pageOf(listOf(0, 1, 2)) }
        paged.loadMore()
        paged.loadBefore()
        assertEquals((0..4).toList(), paged.state.value.items)
    }

    @Test fun aGridShowsWholeRowsAndMovesNoItemToAnotherColumn() = runTest {
        (2..12).forEach { columns ->
            val paged = startingAt(start = 7, total = 20)
            repeat(5) { paged.loadMore() }
            while (true) {
                val shown = paged.state.value.inWholeRows(columns)
                shown.items.forEachIndexed { index, place -> assertEquals(place % columns, index % columns, "$place of $columns columns from ${shown.start}") }
                assertEquals(shown.start, shown.items.first())
                if (paged.state.value.start == 0) break
                paged.loadBefore()
            }
            assertEquals(paged.state.value, paged.state.value.inWholeRows(columns))
        }
    }

    @Test fun nothingIsMissingInFrontOnceTheStartIsLoaded() {
        val shorter = PagedList.State((0..<17).toList(), offset = 18, start = 0)
        assertEquals(shorter, shorter.inWholeRows(5), "an item that repeats was left out")
        assertEquals(PagedList.State<Int>(offset = 7, start = 7), PagedList.State<Int>(offset = 7, start = 7).inWholeRows(5))
        assertEquals(listOf(8), PagedList.State(listOf(7, 8), offset = 9, start = 7).inWholeRows(6).items, "never emptied")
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

    @Test fun theNextPageFollowsWhatIsLeftAfterAnItemWent() = runTest {
        val server = (1..6).toMutableList()
        val list = PagedList<Int>(2) { offset, limit -> server.drop(offset).take(limit).let { Page(it, it.size) } }
        list.loadMore()
        server -= 1
        list.change { it - 1 }
        list.loadMore()
        assertEquals(listOf(2, 3, 4), list.state.value.items)
    }

    @Test fun anItemRepeatedOnALaterPageIsKeptOnce() = runTest {
        val paged = PagedList(3, keyOf = { it }) { offset, _ ->
            if (offset == 0) pageOf(listOf(0, 1, 2)) else pageOf(listOf(2, 3))
        }
        paged.loadMore()
        paged.loadMore()
        assertEquals(PagedList.State(listOf(0, 1, 2, 3), endReached = true, offset = 5), paged.state.value)
    }

    private var server = (0..9).toMutableList()

    private fun ofServer(start: Int = 0) = PagedList(3, start = start) { offset, limit ->
        requests += offset to limit
        pageOf(server.drop(offset).take(limit))
    }

    @Test fun readingAgainFollowsTheServerAsFarAsItWasLoaded() = runTest {
        val list = ofServer()
        repeat(2) { list.loadMore() }
        server.remove(1)
        server.add(3, 77)
        requests.clear()
        assertTrue(list.refresh())
        assertEquals(PagedList.State(listOf(0, 2, 3, 77, 4, 5), offset = 6), list.state.value)
        assertEquals(listOf(0 to 3, 3 to 3), requests)
    }

    @Test fun aListThatIsAllThereTakesInWhatIsNew() = runTest {
        server = mutableListOf()
        val list = ofServer()
        list.loadMore()
        server += 1
        list.refresh()
        assertEquals(PagedList.State(listOf(1), endReached = true, offset = 1), list.state.value)
        server.clear()
        list.refresh()
        assertEquals(PagedList.State(endReached = true), list.state.value)
    }

    @Test fun aListFurtherOnThatNoLongerReachesItsStartIsReadFromTheBeginning() = runTest {
        val list = ofServer(start = 6)
        list.loadMore()
        server = mutableListOf(0, 1)
        list.refresh()
        assertEquals(PagedList.State(listOf(0, 1), endReached = true, offset = 2), list.state.value)
    }

    @Test fun aListThatCannotBeReadAgainStaysAsItIs() = runTest {
        var fails = false
        val list = PagedList(3) { offset, limit -> if (fails) throw MaException(1, null) else pageOf((offset until offset + limit).toList()) }
        list.loadMore()
        val before = list.state.value
        fails = true
        assertFalse(list.refresh())
        assertEquals(before, list.state.value)
    }

    @Test fun aPageThatComesWhileTheListIsReadAgainIsNotLost() = runTest {
        val gate = CompletableDeferred<Unit>()
        var held = false
        val list = PagedList(3) { offset, limit ->
            if (held && offset == 0) gate.await()
            pageOf(server.drop(offset).take(limit))
        }
        list.loadMore()
        held = true
        server.remove(0)
        backgroundScope.launch { list.refresh() }
        runCurrent()
        list.loadMore()
        gate.complete(Unit)
        runCurrent()
        assertEquals((1..6).toList(), list.state.value.items)
    }
}
