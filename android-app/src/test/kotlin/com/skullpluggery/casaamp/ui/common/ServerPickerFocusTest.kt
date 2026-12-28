package com.skullpluggery.casaamp.ui.common

import com.skullpluggery.casaamp.core.server.DiscoveredServer
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ServerPickerFocusTest {
    private fun server(baseUrl: String, id: String = baseUrl) = DiscoveredServer(serverId = id, name = id, baseUrl = baseUrl, version = null)

    private val attic = "http://192.0.2.20:8095"
    private val den = "http://192.0.2.21:8095"

    @Test
    fun focusMustMoveWhenTheFocusedRowLeavesTheList() {
        assertTrue(focusedRowLeaves(attic, listOf(server(den))))
        assertTrue(focusedRowLeaves(attic, emptyList()))
    }

    @Test
    fun focusStaysWhenTheFocusedRowIsStillListedOrNoRowHasFocus() {
        assertFalse(focusedRowLeaves(attic, listOf(server(den), server(attic))))
        assertFalse(focusedRowLeaves(null, emptyList()))
    }

    @Test
    fun rowsThatShareAnIdAreToldApartByTheirAddress() {
        assertFalse(focusedRowLeaves(attic, listOf(server(attic, id = "a"), server(den, id = "a"))))
        assertTrue(focusedRowLeaves(attic, listOf(server(den, id = "a"))))
    }
}
