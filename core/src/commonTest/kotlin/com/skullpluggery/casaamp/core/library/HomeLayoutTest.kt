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
        assertEquals(bare.map { it.named(null) }, HomeLayout().arrange(bare))
        assertEquals(listOf("x"), HomeLayout(hidden = listOf("p://folder/y")).arrange(bare).map { it.itemId })
    }

    @Test fun choicesListTheRowsThatAreOffInTheirPlace() = assertEquals(
        listOf("a" to false, "b" to true, "c" to true, "off" to false),
        HomeLayout(hidden = listOf("a")).choices(rows).map { it.row.itemId to it.shown },
    )

    @Test fun anOrderOfOtherRowsChangesNothing() {
        val offered = rows.map { it.id }
        val layout = HomeLayout(order = listOf("a", "b"))
        assertEquals(layout, layout.inOrder(listOf("b", "gone"), offered))
        assertEquals(layout, layout.inOrder(listOf("b", "b"), offered))
        assertEquals(listOf("c", "b", "a", "off"), layout.inOrder(listOf("c", "a"), offered).order)
    }

    @Test fun aTimelineIsOne() = assertEquals(listOf(true, false), HomeLayout().arrange(listOf(RecommendationFolder("t", type = "timeline"), RecommendationFolder("d"))).map { it.isTimeline })
}
