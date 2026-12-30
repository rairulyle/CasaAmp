package com.skullpluggery.casaamp.core.diagnostics

import com.skullpluggery.casaamp.core.api.CallOutcome
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.milliseconds

private const val PLAY = "player_queues/play_media"

class StartTimerTest {
    private val silent = StartTimer().playing(null, heard = false, now = 0)

    @Test
    fun aStartIsAnsweredAndThenHeard() {
        val last = silent.asked(PLAY, 1_000).answered(PLAY, CallOutcome.Answered, 800.milliseconds)
            .playing("a", heard = false, now = 1_900).playing("a", heard = true, now = 3_400).playing("a", heard = true, now = 9_000).last
        assertEquals(MusicStart(PLAY, 1_000, CallOutcome.Answered, 800.milliseconds, 2_400.milliseconds), last)
    }

    @Test
    fun whatStillSoundsIsNotWhatWasAskedFor() {
        val skipped = StartTimer().playing("a", heard = true, now = 0).asked("player_queues/next", 1_000).playing("a", heard = true, now = 1_100)
        assertNull(skipped.last?.heardAfter)
        assertEquals(700.milliseconds, skipped.playing("b", heard = true, now = 1_700).last?.heardAfter)
    }

    @Test
    fun aRefusalIsKept() =
        assertEquals(CallOutcome.Refused(5), silent.asked(PLAY, 0).answered(PLAY, CallOutcome.Refused(5), 90.milliseconds).last?.outcome)

    @Test
    fun aPauseAndOtherCommandsStartNothing() {
        val playing = StartTimer().playing("a", heard = true, now = 0)
        assertNull(playing.asked("player_queues/play_pause", 1).asked("players/cmd/volume_set", 2).asked("music/play", 3).last)
    }
}
