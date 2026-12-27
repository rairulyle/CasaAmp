package com.skullpluggery.casaamp.ui.tv.panels

import kotlin.test.Test
import kotlin.test.assertEquals

class QueueMovesTest {
    @Test fun theNextItemCanOnlyMoveDown() =
        assertEquals(QueueMoves(playNext = false, up = false, down = true), queueMovesOf(index = 3, current = 2, total = 6))

    @Test fun aLaterItemCanMoveBothWaysAndPlayNext() =
        assertEquals(QueueMoves(playNext = true, up = true, down = true), queueMovesOf(index = 4, current = 2, total = 6))

    @Test fun theLastItemCannotMoveDown() =
        assertEquals(QueueMoves(playNext = true, up = true, down = false), queueMovesOf(index = 5, current = 2, total = 6))

    @Test fun theLastLoadedItemOfALongerQueueCanMoveDown() =
        assertEquals(true, queueMovesOf(index = 499, current = 2, total = 1_200).down)
}
