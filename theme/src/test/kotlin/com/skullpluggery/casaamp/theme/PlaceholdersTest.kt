package com.skullpluggery.casaamp.theme

import com.skullpluggery.casaamp.core.image.Placeholder
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PlaceholdersTest {
    @Test
    fun eachHasAnIconOfItsOwn() = assertEquals(Placeholder.entries.size, Placeholder.entries.map { it.icon }.distinct().size)

    @Test
    fun allAreBold() = Placeholder.entries.forEach { missing ->
        assertTrue(!missing.icon.linear && missing.icon.parts.all { it.line == null }, missing.name)
    }
}
