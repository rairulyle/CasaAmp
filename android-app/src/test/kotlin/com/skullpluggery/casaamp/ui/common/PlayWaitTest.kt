package com.skullpluggery.casaamp.ui.common

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.HourglassEmpty
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.api.MaException
import com.skullpluggery.casaamp.core.model.PlayOption
import com.skullpluggery.casaamp.core.playback.AskedMusic
import com.skullpluggery.casaamp.ui.tv.frame.previewNowPlaying
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource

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
        assertEquals(Icons.Rounded.HourglassEmpty to R.string.playback_starting, playPauseFace(isPlaying = true, showsStarting = true))
        assertEquals(Icons.Rounded.Pause to R.string.action_pause, playPauseFace(isPlaying = true, showsStarting = false))
        assertEquals(Icons.Rounded.PlayArrow to R.string.action_play, playPauseFace(isPlaying = false, showsStarting = false))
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
}
