package com.skullpluggery.casaamp.ui.tv.panels

import com.skullpluggery.casaamp.core.library.HomeRow
import com.skullpluggery.casaamp.core.library.HomeRowChoice
import com.skullpluggery.casaamp.core.providers.ProviderNames
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class HomeRowsPanelTest {
    private fun row(id: String, provider: String) = HomeRow(id, provider, id, null)

    @Test
    fun aRowTakesAnotherPlace() {
        val rows = listOf("a", "b", "c", "d")
        assertEquals(listOf("b", "c", "a", "d"), rows.movedTo("a", 2))
        assertEquals(listOf("d", "a", "b", "c"), rows.movedTo("d", 0))
        assertEquals(rows, rows.movedTo("b", 1))
    }

    @Test
    fun aHeldRowGoesWhereItsMiddleIs() {
        val ends = listOf(72, 144, 216)
        fun under(middle: Float) = placeUnder(middle, ends) { it }
        assertEquals(listOf(72, 72, 144, 216, 216), listOf(-40f, 30f, 73f, 200f, 900f).map(::under))
        assertNull(placeUnder(1f, emptyList<Int>()) { it })
    }

    @Test
    fun rowsThatAreNotOnHomeAreGroupedByTheirSourceWithTheLibraryFirst() {
        val rows = listOf(
            HomeRowChoice(row("hits", "tidal--1"), shown = false),
            HomeRowChoice(row("played", "recommendations"), shown = true),
            HomeRowChoice(row("random", "recommendations"), shown = false),
            HomeRowChoice(row("mixes", "spotify--1"), shown = false),
            HomeRowChoice(row("new", "tidal--1"), shown = false),
        )
        assertEquals(
            listOf("recommendations" to listOf("random"), "tidal--1" to listOf("hits", "new"), "spotify--1" to listOf("mixes")),
            offeredBySource(rows).map { (source, offered) -> source to offered.map { it.itemId } },
        )
    }

    @Test
    fun aSourceIsNamedAsOnTheServer() {
        val names = ProviderNames(mapOf("tidal--1" to "My Tidal"), emptyMap())
        assertNull(sourceNameOf(row("random", "recommendations"), names))
        assertEquals("My Tidal", sourceNameOf(row("hits", "tidal--1"), names))
        assertEquals("spotify", sourceNameOf(row("mixes", "spotify--1"), names))
    }
}
