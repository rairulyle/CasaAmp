package com.skullpluggery.casaamp.core.diagnostics

import kotlin.test.Test
import kotlin.test.assertEquals

class LogRingTest {
    private var time = 0L
    private val ring = LogRing(capacity = 3) { time++ }

    @Test fun theLastLinesStayNewestLast() {
        (1..5).forEach { ring.add("Speaker", "line $it") }
        assertEquals(
            listOf(LogLine(3, 2, "Speaker", "line 3"), LogLine(4, 3, "Speaker", "line 4"), LogLine(5, 4, "Speaker", "line 5")),
            ring.lines.value,
        )
    }

    @Test fun nothingPrivateGetsIn() {
        ring.add("Session", "connecting to https://music.example.com:8095/ws?token=abc as listener@music.example.com")
        assertEquals("connecting to <server> as <server>", ring.lines.value.single().message)
    }
}
