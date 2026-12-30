package com.skullpluggery.casaamp.playback

import co.touchlab.kermit.Logger
import co.touchlab.kermit.platformLogWriter
import com.skullpluggery.casaamp.core.diagnostics.LogRing
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

class RingLogWriterTest {
    private val ring = LogRing { 0 }

    @AfterTest fun restore() = Logger.setLogWriters(platformLogWriter())

    @Test
    fun onlyTheAppsOwnLinesAreKept() {
        Logger.setLogWriters(RingLogWriter(ring))
        playbackLog("Speaker").i { "connected" }
        playbackLog("CarProbe").i { "Harbour Song" }
        Logger.withTag("Sendspin.Transport").w { "failed to connect to music.example.com" }
        assertEquals(listOf("Speaker" to "connected"), ring.lines.value.map { it.tag to it.message })
    }
}
