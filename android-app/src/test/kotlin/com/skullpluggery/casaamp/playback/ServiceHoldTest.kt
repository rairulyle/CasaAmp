package com.skullpluggery.casaamp.playback

import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

class ServiceHoldTest {
    private suspend fun calls(vararg wanted: Boolean): List<String> {
        val calls = mutableListOf<String>()
        ServiceHold(bind = { calls += "bind" }, unbind = { calls += "unbind" }).follow(flowOf(*wanted.toTypedArray()))
        return calls
    }

    @Test
    fun theServiceIsHeldOnlyWhileItIsWanted() = runTest {
        assertEquals(listOf("bind", "unbind", "bind"), calls(false, true, true, false, false, true))
    }

    @Test
    fun whatWasNeverHeldIsNotLetGo() = runTest { assertEquals(emptyList(), calls(false, false)) }
}
