package com.skullpluggery.casaamp.playback

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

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

    @Test
    fun theResumeFollowsOurOwnPause() =
        assertTrue(shouldResume(OwnPlayback("a", true), OwnPlayback("a", false), pauseSeen = true))

    @Test
    fun aTrackChangedBySomeoneElseIsNotResumed() {
        assertFalse(shouldResume(OwnPlayback("a", true), OwnPlayback("b", true), pauseSeen = true))
        assertFalse(shouldResume(OwnPlayback("a", true), OwnPlayback("b", false), pauseSeen = true))
    }

    @Test
    fun aPlayerSomeoneResumedAfterOurPauseIsNotResumedAgain() =
        assertFalse(shouldResume(OwnPlayback("a", true), OwnPlayback("a", true), pauseSeen = true))

    @Test
    fun aPauseTheServerHasNotReportedYetStillResumes() =
        assertTrue(shouldResume(OwnPlayback("a", true), OwnPlayback("a", true), pauseSeen = false))

    @Test
    fun aPlayerWhoseStateIsUnknownIsResumed() =
        assertTrue(shouldResume(null, null, pauseSeen = false))
}
