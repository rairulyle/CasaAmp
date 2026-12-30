package com.skullpluggery.casaamp.core.diagnostics

import com.skullpluggery.casaamp.core.api.CallOutcome
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.milliseconds

private const val PLAY = "player_queues/play_media"

class StartTimerTest {
    private val silent = StartTimer().playing(PlayingItem(), at = 0)
    private fun heard(item: String) = PlayingItem(item, heard = true)

    @Test
    fun aStartIsAnsweredThenNamedAndThenHeard() {
        val last = silent.asked(PLAY, "playlist from spotify", 1_000).answered(PLAY, CallOutcome.Answered, 800.milliseconds)
            .playing(PlayingItem("a", items = 312, source = "spotify"), at = 1_900)
            .playing(PlayingItem("a", heard = true, items = 312, source = "spotify"), at = 3_400)
            .playing(PlayingItem("b", heard = true, items = 9), at = 9_000).last
        assertEquals(
            MusicStart(PLAY, 1_000, "playlist from spotify", CallOutcome.Answered, 800.milliseconds, 900.milliseconds, 2_400.milliseconds, items = 312, source = "spotify"),
            last,
        )
    }

    @Test
    fun whatStillSoundsIsNotWhatWasAskedFor() {
        val skipped = StartTimer().playing(heard("a"), at = 0).asked("player_queues/next", null, 1_000).playing(heard("a"), at = 1_100)
        assertNull(skipped.last?.heardAfter)
        assertNull(skipped.last?.items)
        assertEquals(700.milliseconds, skipped.playing(heard("b"), at = 1_700).last?.heardAfter)
    }

    @Test
    fun goingOnWithTheSameItemNamesNoOther() {
        val last = StartTimer().playing(PlayingItem("a"), at = 0).asked("player_queues/resume", null, 100).playing(heard("a"), at = 600).last
        assertEquals(null to 500.milliseconds, last?.namedAfter to last?.heardAfter)
    }

    @Test
    fun aRefusalIsKept() =
        assertEquals(CallOutcome.Refused(5), silent.asked(PLAY, null, 0).answered(PLAY, CallOutcome.Refused(5), 90.milliseconds).last?.outcome)

    @Test
    fun aPauseAndOtherCommandsStartNothing() {
        val playing = StartTimer().playing(heard("a"), at = 0)
        assertNull(playing.asked("player_queues/play_pause", null, 1).asked("players/cmd/volume_set", null, 2).asked("music/play", null, 3).last)
    }
}
