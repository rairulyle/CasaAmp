package com.skullpluggery.casaamp.core.car

import com.skullpluggery.casaamp.core.lyrics.LyricLine
import com.skullpluggery.casaamp.core.lyrics.Lyrics
import com.skullpluggery.casaamp.core.model.RepeatMode
import com.skullpluggery.casaamp.core.playback.NowPlaying
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

private val synced = Lyrics.Synced(listOf(LyricLine(1_000, "One"), LyricLine(5_000, ""), LyricLine(12_000, "Two"), LyricLine(14_000, "Three")))

@OptIn(ExperimentalCoroutinesApi::class)
class CarLyricsTest {
    private val song = CarSong("1" to "library", "Neon Rain", 200, synced)
    private val playing = NowPlaying(
        speakerId = "own", speakerName = "", speakerAvailable = true, queueId = "own", shuffle = false, repeat = RepeatMode.OFF, queueItemCount = 5,
        title = "Neon Rain", artist = "", album = "", baseUrl = "", image = null, imageUrl = null, duration = 200, isPlaying = true, canSeek = true,
        hasQueue = true, trackRef = "1" to "library", artistPage = null, albumPage = null,
    )

    @Test fun breaksHaveNoRow() {
        assertEquals(listOf("One", "Two", "Three"), song.rows)
        assertEquals(listOf(0, null, 1, 2), listOf(2_000L, 6_000L, 12_500L, 20_000L).map(song::rowAt))
        assertEquals(12, song.seekSeconds(1))
    }

    @Test fun theUsersTimingCounts() = assertNull(song.copy(shiftMs = 2_000).rowAt(13_000))

    @Test fun wordsWithoutTimesAreOnlyRead() {
        val plain = song.copy(lyrics = Lyrics.Plain("One\n\nTwo"))
        assertEquals(listOf("One", "Two"), plain.rows)
        assertNull(plain.rowAt(2_000))
    }

    @Test fun theLineFollowsTheSong() = runTest {
        val now = MutableStateFlow<NowPlaying?>(playing)
        val seen = mutableListOf<Pair<Long, String?>>()
        CarLyrics(now, { currentTime / 1_000.0 }, { _, _ -> synced }, { _, _ -> 0 }).line.onEach { seen += currentTime to it }.launchIn(backgroundScope)
        advanceTimeBy(14_500)
        assertEquals(listOf(0L to null, 0L to "One", 5_000L to null, 12_000L to "Two", 14_000L to "Three"), seen.map { (at, line) -> at / 1_000 * 1_000 to line })
        now.value = null
        advanceTimeBy(1)
        assertNull(seen.last().second)
    }
}
