package com.skullpluggery.casaamp.playback

import kotlin.test.Test
import kotlin.test.assertEquals

class DecoderRecoveryTest {
    @Test
    fun theFirstFailureRestarts() = assertEquals(DecoderRecovery.Restart, decoderRecovery(nowMs = 5_000, lastRestartMs = null, userPaused = false))

    @Test
    fun aSecondFailureWithin30SecondsPauses() {
        assertEquals(DecoderRecovery.Pause, decoderRecovery(nowMs = 34_999, lastRestartMs = 5_000, userPaused = false))
        assertEquals(DecoderRecovery.Pause, decoderRecovery(nowMs = 5_000, lastRestartMs = 5_000, userPaused = false))
    }

    @Test
    fun aFailureAfter30SecondsRestartsAgain() =
        assertEquals(DecoderRecovery.Restart, decoderRecovery(nowMs = 35_000, lastRestartMs = 5_000, userPaused = false))

    @Test
    fun nothingIsDoneWhileTheUserHasPaused() {
        assertEquals(DecoderRecovery.Leave, decoderRecovery(nowMs = 5_000, lastRestartMs = null, userPaused = true))
        assertEquals(DecoderRecovery.Leave, decoderRecovery(nowMs = 6_000, lastRestartMs = 5_000, userPaused = true))
    }
}
