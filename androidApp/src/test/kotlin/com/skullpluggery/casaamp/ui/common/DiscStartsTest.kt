package com.skullpluggery.casaamp.ui.common

import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType
import kotlin.test.Test
import kotlin.test.assertEquals

private fun onDiscs(vararg discs: Int) = discs.mapIndexed { i, disc -> MediaItem(itemId = "t$i", mediaType = MediaType.TRACK, discNumber = disc) }

class DiscStartsTest {
    @Test
    fun aNewDiscStartsWhereTheDiscNumberChanges() {
        assertEquals(mapOf(3 to 2, 5 to 3), discStarts(onDiscs(1, 1, 1, 2, 2, 3)))
    }

    @Test
    fun aSingleDiscHasNoBreaks() {
        assertEquals(emptyMap(), discStarts(onDiscs(1, 1, 1)))
        assertEquals(emptyMap(), discStarts(onDiscs(0, 0)))
        assertEquals(emptyMap(), discStarts(emptyList()))
    }
}
