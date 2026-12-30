package com.skullpluggery.casaamp.ui.common

import kotlin.test.Test
import kotlin.test.assertEquals

class ComingRowsTest {
    private data class Row(val id: String, val text: String = id)

    private fun rows(vararg ids: String) = ids.map { Row(it) }
    private fun listed(before: List<Row>, now: List<Row>) = withLeaving(before, now, Row::id)

    @Test fun rowsThatStayShowWhatTheySayNow() {
        val now = listOf(Row("a", "new"), Row("b"))
        assertEquals(now, listed(rows("a", "b"), now))
    }

    @Test fun aRowThatIsGoneStaysInItsPlaceAsItWas() {
        val gone = Row("b", "last")
        assertEquals(listOf(Row("a"), gone, Row("c")), listed(listOf(Row("a"), gone, Row("c")), rows("a", "c")))
    }

    @Test fun rowsThatAreGoneKeepTheirOrderAlsoAtTheTopAndWithNothingLeft() {
        assertEquals(rows("a", "b", "c"), listed(rows("a", "b", "c"), rows("c")))
        assertEquals(rows("a", "b"), listed(rows("a", "b"), emptyList()))
    }

    @Test fun aNewRowComesWhereTheListHasIt() =
        assertEquals(rows("a", "b", "c", "d"), listed(rows("a", "b", "d"), rows("a", "c", "d")).sortedBy { it.id })

    @Test fun rowsKeepTheirOrderUntilTheySetOut() {
        val order = listOf("a", "b", "c")
        assertEquals(rows("a", "b", "c"), inOrderOf(order, rows("b", "c", "a"), Row::id))
        assertEquals(rows("a", "new", "c"), inOrderOf(order, rows("c", "new", "a"), Row::id))
        assertEquals(rows("a", "c"), inOrderOf(order, rows("a", "c"), Row::id))
    }

    @Test fun aRowThatIsGoneFollowsTheOneItStoodUnder() = assertEquals(rows("c", "a", "b"), listed(rows("a", "b", "c"), rows("c", "a")))
}
