package com.skullpluggery.casaamp.ui.tv.panels

import kotlin.test.Test
import kotlin.test.assertEquals

class QueueMovesTest {
    @Test fun theNextItemCanOnlyMoveDown() =
        assertEquals(QueueMoves(playNext = false, up = false, down = true, toEnd = true), queueMovesOf(index = 3, current = 2, total = 6))

    @Test fun aLaterItemCanMoveBothWaysAndPlayNext() =
        assertEquals(QueueMoves(playNext = true, up = true, down = true, toEnd = false), queueMovesOf(index = 4, current = 2, total = 6))

    @Test fun theLastItemCannotMoveDown() =
        assertEquals(QueueMoves(playNext = true, up = true, down = false, toEnd = false), queueMovesOf(index = 5, current = 2, total = 6))

    @Test fun theLastLoadedItemOfALongerQueueCanMoveDown() =
        assertEquals(true, queueMovesOf(index = 499, current = 2, total = 1_200).down)

    @Test fun theEndIsBeforeWhatAutoplayAdded() {
        assertEquals(true, queueMovesOf(index = 3, current = 2, total = 8, end = 6).toEnd)
        assertEquals(false, queueMovesOf(index = 5, current = 2, total = 8, end = 6).toEnd)
    }

    @Test fun focusGoesToTheRowThatMovesIntoThePlace() {
        val rows = listOf("a", "b", "c")
        assertEquals(listOf("b", "c", "b"), rows.indices.map(rows::neighborOf))
        assertEquals(null, listOf("a").neighborOf(0))
    }
}
