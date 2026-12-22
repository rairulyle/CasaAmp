package com.skullpluggery.casaamp.ui.common

import kotlin.test.Test
import kotlin.test.assertEquals

class PlayBlockTest {
    private var now = 10_000L
    private var plays = 0
    private val block = PlayBlock { now }

    private fun press() = block.unlessBlocked { plays++ }

    @Test fun aPressPlaysUntilAnActionBlocksIt() {
        press()
        assertEquals(1, plays)
        block.start()
        press()
        now += 499
        press()
        assertEquals(1, plays)
        now += 1
        press()
        assertEquals(2, plays)
    }
}
