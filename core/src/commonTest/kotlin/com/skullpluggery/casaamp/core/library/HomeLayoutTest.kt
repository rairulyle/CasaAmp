package com.skullpluggery.casaamp.core.library

import kotlin.test.Test
import kotlin.test.assertEquals

class HomeLayoutTest {
    private val rows = listOf("a", "b", "c", "off").map { RecommendationFolder(itemId = it, uri = it, enabledByDefault = it != "off") }

    private fun HomeLayout.ids() = arrange(rows).map { it.itemId }

    @Test fun withoutALayoutTheServersRowsAndOrderStand() = assertEquals(listOf("a", "b", "c"), HomeLayout().ids())

    @Test fun theSavedOrderWins() = assertEquals(listOf("c", "a", "b"), HomeLayout(order = listOf("c", "a", "b")).ids())

    @Test fun aRowTheOrderDoesNotKnowFollowsItsNeighbour() {
        assertEquals(listOf("c", "a", "b"), HomeLayout(order = listOf("c", "a")).ids())
        assertEquals(listOf("a", "b", "c"), HomeLayout(order = listOf("b")).ids())
    }

    @Test fun aRowThatIsOffByDefaultShowsWhenChosen() =
        assertEquals(listOf("off", "a", "b", "c"), HomeLayout(shown = listOf("off"), order = listOf("off", "a")).ids())

    @Test fun hiddenWinsOverShown() = assertEquals(listOf("b", "c"), HomeLayout(hidden = listOf("a", "off"), shown = listOf("a", "off")).ids())

    @Test fun idsThatAreNoRowsAndRepeatsAreSkipped() =
        assertEquals(listOf("b", "c", "a"), HomeLayout(order = listOf("players", "b", "b", "c", "a"), hidden = listOf("top_picks")).ids())

    @Test fun rowsWithoutAUriAreAllKept() {
        val bare = listOf(RecommendationFolder("x", "p"), RecommendationFolder("y", "p"))
        assertEquals(bare, HomeLayout().arrange(bare))
        assertEquals(bare.take(1), HomeLayout(hidden = listOf("p://folder/y")).arrange(bare))
    }
}
