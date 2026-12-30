package com.skullpluggery.casaamp.ui.common

import com.skullpluggery.casaamp.core.playback.Stopped
import com.skullpluggery.casaamp.core.playback.StopReach
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.api.MaException
import com.skullpluggery.casaamp.core.model.PlayOption
import com.skullpluggery.casaamp.core.playback.AskedMusic
import com.skullpluggery.casaamp.theme.AppIcons
import com.skullpluggery.casaamp.ui.tv.frame.previewNowPlaying
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
class PlayWaitTest {
    private val playlist = AskedMusic.Media(listOf("library://playlist/8"), PlayOption.REPLACE)
    private val starting = PlaybackMessage(R.string.playback_starting, MessageTone.Info)

    @Test
    fun aPlayThatTakesLongIsSaidAfterTheGraceUntilItIsAnswered() = runTest {
        val asked = MutableStateFlow<AskedMusic?>(null)
        val shown = mutableListOf<AskedMusic?>()
        backgroundScope.launch { asked.settled().collect { shown += it } }
        runCurrent()
        asked.value = playlist
        advanceTimeBy(1_999)
        assertEquals<List<AskedMusic?>>(listOf(null), shown)
        advanceTimeBy(2)
        assertEquals<List<AskedMusic?>>(listOf(null, playlist), shown)
        asked.value = null
        runCurrent()
        assertEquals<List<AskedMusic?>>(listOf(null, playlist, null), shown)
    }

    @Test
    fun theWaitIsSaidWhileTheOldTrackIsHeardAndWhereNothingElseShowsIt() {
        assertEquals(starting, messageOf(null, playlist, previewNowPlaying))
        assertEquals(starting, messageOf(null, playlist, null))
        assertNull(messageOf(null, playlist, previewNowPlaying.copy(isStarting = true, showsStarting = true)))
        assertNull(messageOf(null, playlist, previewNowPlaying.copy(isPlaying = false, isStarting = true)))
        assertNull(messageOf(null, null, previewNowPlaying))
        val failed = PlaybackMessage(R.string.playback_failed, MessageTone.Error)
        assertEquals(failed, messageOf(failed, playlist, previewNowPlaying))
    }

    @Test
    fun aButtonOffersNoPauseOnceTheWaitShows() {
        assertEquals(AppIcons.Starting to R.string.playback_starting, playPauseFace(isPlaying = true, showsStarting = true))
        assertEquals(AppIcons.Pause to R.string.action_pause, playPauseFace(isPlaying = true, showsStarting = false))
        assertEquals(AppIcons.Play to R.string.action_play, playPauseFace(isPlaying = false, showsStarting = false))
    }

    @Test
    fun theLogTellsHowLongAPlayTookAndNothingOfWhatWasPlayed() = runTest {
        val time = TestTimeSource()
        val lines = mutableListOf<String>()
        logged(PlayOption.REPLACE, { lines += it }, time) {
            time += 8.seconds
            true
        }
        logged(PlayOption.REPLACE, { lines += it }, time) { false }
        assertFailsWith<MaException> { logged(PlayOption.PLAY, { lines += it }, time) { throw MaException(3, "Quiet Hours not found") } }
        assertEquals(listOf("asked: replace", "answered: replace after 8000 ms", "asked: replace", "no speaker: replace", "asked: play", "failed: play after 0 ms, MaException 3"), lines)
    }

    @Test fun aStopSaysWhomItSilenced() {
        assertEquals(PlaybackMessage(R.string.playback_stopped, MessageTone.Info, "Kitchen"), stoppedMessage(Stopped("Kitchen", StopReach.SPEAKER)))
        assertEquals(PlaybackMessage(R.string.playback_stopped_group, MessageTone.Info, "Living Room"), stoppedMessage(Stopped("Living Room", StopReach.GROUP)))
        assertEquals(listOf(R.string.action_stop, R.string.action_stop_group), listOf(StopReach.SPEAKER, StopReach.GROUP).map(::stopLabel))
    }
}
