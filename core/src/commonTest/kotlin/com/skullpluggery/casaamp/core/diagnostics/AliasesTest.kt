package com.skullpluggery.casaamp.core.diagnostics

import kotlin.test.Test
import kotlin.test.assertEquals

class AliasesTest {
    @Test
    fun whatIsNamedKeepsItsNumber() {
        val aliases = Aliases()
        assertEquals(listOf("speaker#1", "speaker#2", "speaker#1"), listOf("ma-den", "ma-kitchen", "ma-den").map(aliases::speaker))
        assertEquals(listOf("item#1", "item#2", "item#1"), listOf("Slow Comet", "Harbour Song", "Slow Comet").map(aliases::item))
        assertEquals(mapOf("item#1" to "Slow Comet", "item#2" to "Harbour Song"), aliases.titles)
    }
}
