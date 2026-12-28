package com.skullpluggery.casaamp.core.library

import com.skullpluggery.casaamp.core.model.MediaItem
import kotlin.test.Test
import kotlin.test.assertEquals

class EmptyItemsTest {
    @Test fun idsOfOneServerSayNothingAboutAnother() {
        val item = MediaItem("7", "library")
        val known = EmptyItems().of("a").read("7", "library", empty = true)
        assertEquals(true, known.of("a").holds(item))
        assertEquals(false, known.of("b").holds(item))
    }
}
