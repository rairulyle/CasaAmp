package com.skullpluggery.casaamp.ui.common

import kotlin.test.Test
import kotlin.test.assertEquals

private const val ROOM = 10f
private const val CONTAINER = 500f

private fun distance(offset: Float, extent: Float, vararg items: Pair<Float, Float>) =
    alignedScrollDistance(offset, extent, CONTAINER, ROOM, Spans().apply { items.forEach { (start, size) -> add(start, size) } })

class AlignedScrollTest {
    private val headerAndRows = arrayOf(10f to 400f, 420f to 64f, 492f to 64f)

    @Test
    fun aWholeRowWithAWholeHeaderAboveStaysPut() {
        assertEquals(0f, distance(offset = 420f, extent = 64f, *headerAndRows))
    }

    @Test
    fun aRowBelowTheEdgeScrollsTheHeaderFullyOut() {
        assertEquals(410f, distance(offset = 492f, extent = 64f, *headerAndRows))
    }

    @Test
    fun focusBackInTheHeaderBringsItWholeToTheTop() {
        assertEquals(-410f, distance(offset = -100f, extent = 60f, -400f to 400f, 10f to 64f, 82f to 64f))
    }

    @Test
    fun aCardBringsItsWholeRowLabelIncludedIntoView() {
        val rows = arrayOf(10f to 200f, 220f to 200f, 430f to 200f)
        assertEquals(210f, distance(offset = 430f, extent = 60f, *rows))
    }

    @Test
    fun theNearestStartIsKeptAtEveryFrameOfTheScroll() {
        val rows = listOf(10f, 210f, 410f)
        assertEquals(200f, distance(offset = 410f, extent = 190f, *rows.map { it to 190f }.toTypedArray()))
        assertEquals(80f, distance(offset = 290f, extent = 190f, *rows.map { it - 120f to 190f }.toTypedArray()))
    }

    @Test
    fun anItemTallerThanTheViewFallsBackToTheSmallestMove() {
        assertEquals(160f, distance(offset = 50f, extent = 600f, 50f to 600f))
    }

    private fun pinned(offset: Float, extent: Float, vararg items: Pair<Float, Float>) =
        pinnedScrollDistance(offset, extent, ROOM, Spans().apply { items.forEach { (start, size) -> add(start, size) } })

    @Test
    fun aPinnedRowGoesToTheTopEvenWhenItAlreadyShows() {
        assertEquals(0f, pinned(offset = 10f, extent = 64f, 10f to 64f, 82f to 64f))
        assertEquals(72f, pinned(offset = 82f, extent = 64f, 10f to 64f, 82f to 64f))
    }

    /* The rect is a card's artwork, below its shelf's title and above its label. */
    @Test
    fun aPinnedCardBringsItsWholeRowToTheTopFromEitherSide() {
        assertEquals(260f, pinned(offset = 310f, extent = 160f, 10f to 250f, 270f to 250f))
        assertEquals(-260f, pinned(offset = -210f, extent = 160f, -250f to 250f, 10f to 250f))
    }

    @Test
    fun aRowTallerThanTheViewIsPinnedByItsStartToo() {
        assertEquals(20f, pinned(offset = 100f, extent = 60f, 30f to CONTAINER + 100f))
    }

    @Test
    fun theTopItemFadesAsFarAsItHasGoneAndNotOverTheNextOne() {
        assertEquals(0f, topFade(gone = 0f, end = 210f, edge = 0f, longest = 32f))
        assertEquals(12f, topFade(gone = 12f, end = 198f, edge = 0f, longest = 32f))
        assertEquals(32f, topFade(gone = 100f, end = 110f, edge = 0f, longest = 32f))
        assertEquals(8f, topFade(gone = 198f, end = 12f, edge = 4f, longest = 32f))
        assertEquals(0f, topFade(gone = 210f, end = 2f, edge = 4f, longest = 32f))
    }
}
