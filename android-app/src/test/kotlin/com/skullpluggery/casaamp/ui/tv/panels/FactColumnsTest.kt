package com.skullpluggery.casaamp.ui.tv.panels

import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals

class FactColumnsTest {
    @Test fun asManyColumnsAsHaveRoom() {
        assertEquals(listOf(1, 1, 2, 3, 4, 4), listOf(0, 239, 240, 368, 496, 2000).map { factColumns(it.dp, cell = 112.dp, gap = 16.dp) })
        assertEquals(1, factColumns(331.dp, cell = 224.dp, gap = 16.dp))
    }
}
