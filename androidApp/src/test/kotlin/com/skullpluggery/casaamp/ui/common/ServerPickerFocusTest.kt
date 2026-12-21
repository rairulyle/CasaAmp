package com.skullpluggery.casaamp.ui.common

import com.skullpluggery.casaamp.core.server.DiscoveredServer
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ServerPickerFocusTest {
    private fun server(id: String) = DiscoveredServer(serverId = id, name = id, baseUrl = "http://192.0.2.20:8095", version = null)

    @Test
    fun focusMustMoveWhenTheFocusedRowLeavesTheList() {
        assertTrue(focusedRowLeaves("a", listOf(server("b"))))
        assertTrue(focusedRowLeaves("a", emptyList()))
    }

    @Test
    fun focusStaysWhenTheFocusedRowIsStillListedOrNoRowHasFocus() {
        assertFalse(focusedRowLeaves("a", listOf(server("b"), server("a"))))
        assertFalse(focusedRowLeaves(null, emptyList()))
    }
}
