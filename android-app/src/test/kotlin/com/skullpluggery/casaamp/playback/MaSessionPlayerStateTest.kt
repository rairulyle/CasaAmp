package com.skullpluggery.casaamp.playback

import androidx.media3.common.Player
import com.skullpluggery.casaamp.core.car.CarNode
import com.skullpluggery.casaamp.core.model.Chapter
import com.skullpluggery.casaamp.core.model.MediaImage
import com.skullpluggery.casaamp.core.model.MediaType
import com.skullpluggery.casaamp.core.model.RepeatMode
import com.skullpluggery.casaamp.core.playback.NowPlaying
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

private val transport = setOf(Player.COMMAND_PLAY_PAUSE, Player.COMMAND_GET_CURRENT_MEDIA_ITEM, Player.COMMAND_GET_METADATA)
private val queueSteps = setOf(
    Player.COMMAND_SEEK_TO_NEXT,
    Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
    Player.COMMAND_SEEK_TO_PREVIOUS,
    Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
)
private val seeking = setOf(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM, Player.COMMAND_SEEK_FORWARD, Player.COMMAND_SEEK_BACK)

private fun nowPlaying(
    isPlaying: Boolean = true,
    canSeek: Boolean = true,
    hasQueue: Boolean = true,
    title: String = "Northern Lights",
    available: Boolean = true,
) = NowPlaying(
    speakerId = "own",
    speakerName = "Den TV",
    speakerAvailable = available,
    queueId = "own",
    shuffle = false,
    repeat = RepeatMode.OFF,
    queueItemCount = 12,
    title = title,
    artist = "Aurora",
    album = "Skies",
    baseUrl = "https://music.example.com",
    image = MediaImage(path = "cover.jpg", provider = "library", proxyId = "abc123"),
    imageUrl = null,
    duration = 245,
    isPlaying = isPlaying,
    canSeek = canSeek,
    hasQueue = hasQueue,
    trackRef = null,
    artistPage = null,
    albumPage = null,
)

class MaSessionPlayerStateTest {
    private val chosen = CarNode.Play("library://track/9", MediaType.TRACK, "Tidal Lights", "Aurora")

    @Test
    fun whatIsChosenShowsAsBufferingUntilItIsHeard() {
        listOf(sessionPlayerStateOf(null), sessionPlayerStateOf(nowPlaying(isPlaying = false))).forEach { before ->
            val state = before.asAsked(asked = true, starting = chosen, line = null)
            assertEquals(Player.STATE_BUFFERING, state.playbackState)
            assertTrue(state.playWhenReady)
            assertEquals("Tidal Lights" to "Aurora", state.track?.let { it.title to it.artist })
            assertEquals(transport, state.commands)
        }
        val playing = sessionPlayerStateOf(nowPlaying())
        assertEquals(playing, playing.asAsked(asked = true, starting = chosen, line = null), "what is still heard shows")
    }

    @Test
    fun goingOnBuffersWhatIsThere() {
        val paused = sessionPlayerStateOf(nowPlaying(isPlaying = false))
        val state = paused.asAsked(asked = true, starting = null, line = null)
        assertEquals(paused.track, state.track)
        assertEquals(Player.STATE_BUFFERING, state.playbackState)
        assertEquals(sessionPlayerStateOf(null), sessionPlayerStateOf(null).asAsked(asked = true, starting = null, line = null))
    }

    @Test
    fun theSungLineTakesTheArtistsPlace() {
        val state = sessionPlayerStateOf(nowPlaying())
        val sung = state.asAsked(asked = false, starting = null, line = "Green over the ice")
        assertEquals("Northern Lights · Aurora · Skies" to "Green over the ice", sung.track?.let { it.title to it.artist })
        assertEquals(state.track?.id, sung.track?.id)
        assertEquals(state, state.asAsked(asked = false, starting = null, line = null))
    }

    @Test
    fun playingTrackMapsToReadyAndPlaying() {
        val state = sessionPlayerStateOf(nowPlaying())
        assertEquals(Player.STATE_READY, state.playbackState)
        assertTrue(state.playWhenReady)
        assertEquals("Northern Lights", state.track?.title)
        assertEquals("Aurora · Skies", state.track?.artist)
        assertEquals(245_000L, state.track?.durationMs)
        assertEquals(transport + queueSteps + seeking, state.commands)
    }

    @Test
    fun pausedMapsToReadyAndNotPlaying() {
        val state = sessionPlayerStateOf(nowPlaying(isPlaying = false))
        assertEquals(Player.STATE_READY, state.playbackState)
        assertFalse(state.playWhenReady)
        assertEquals(transport + queueSteps + seeking, state.commands)
    }

    @Test
    fun nothingPlayingMapsToIdle() {
        listOf(null, nowPlaying(isPlaying = false, canSeek = false, hasQueue = false, title = ""), nowPlaying(available = false)).forEach {
            val state = sessionPlayerStateOf(it)
            assertEquals(Player.STATE_IDLE, state.playbackState)
            assertFalse(state.playWhenReady)
            assertNull(state.track)
            assertEquals(emptySet(), state.commands)
        }
    }

    @Test
    fun noSeekWhenTheSourceCannotSeek() {
        assertEquals(transport + queueSteps, sessionPlayerStateOf(nowPlaying(canSeek = false)).commands)
        assertEquals(transport, sessionPlayerStateOf(nowPlaying(canSeek = false, hasQueue = false)).commands)
    }

    @Test
    fun aChapterIsNamedButIsNoItemOfItsOwn() {
        val first = nowPlaying().copy(album = "", chapter = Chapter(1, "The Lamp Room"))
        val second = first.copy(chapter = Chapter(2, "Seventeen Steps", 2_850.0))
        val tracks = listOf(first, second).map { sessionPlayerStateOf(it).track!! }
        assertEquals(listOf("The Lamp Room · Aurora", "Seventeen Steps · Aurora"), tracks.map { it.artist })
        assertEquals(tracks[0].id, tracks[1].id)
    }

    @Test
    fun artworkUsesTheEnteredServerAddress() {
        assertEquals("https://music.example.com/imageproxy/abc123?size=512", sessionPlayerStateOf(nowPlaying()).track?.artworkUrl)
    }

    @Test
    fun aBlankBetweenTracksKeepsTheLastTrackPaused() {
        val playing = sessionPlayerStateOf(nowPlaying())
        listOf(null, nowPlaying(available = false), nowPlaying(isPlaying = false, canSeek = false, hasQueue = false, title = "")).forEach {
            val kept = sessionPlayerStateOf(it, previous = playing, msSinceBlank = 59_999)
            assertEquals(Player.STATE_READY, kept.playbackState)
            assertFalse(kept.playWhenReady)
            assertEquals(playing.track, kept.track)
            assertEquals(playing.commands, kept.commands)
            assertEquals(kept, sessionPlayerStateOf(it, previous = kept, msSinceBlank = 30_000))
        }
    }

    @Test
    fun aLongBlankBecomesIdle() {
        val playing = sessionPlayerStateOf(nowPlaying())
        val idle = sessionPlayerStateOf(null, previous = playing, msSinceBlank = 60_000)
        assertEquals(Player.STATE_IDLE, idle.playbackState)
        assertNull(idle.track)
        assertEquals(emptySet(), idle.commands)
        assertEquals(idle, sessionPlayerStateOf(null, previous = idle, msSinceBlank = 10))
    }

    @Test
    fun audioStillPlayingKeepsTheSessionPlayingThroughAControlOutage() {
        val playing = sessionPlayerStateOf(nowPlaying())
        val stale = sessionPlayerStateOf(nowPlaying(isPlaying = false), previous = playing, localPlaying = true)
        assertTrue(stale.playWhenReady)
        listOf(null, nowPlaying(available = false)).forEach {
            val outage = sessionPlayerStateOf(it, previous = playing, msSinceBlank = 120_000, localPlaying = true)
            assertEquals(Player.STATE_READY, outage.playbackState)
            assertTrue(outage.playWhenReady)
            assertEquals(playing.track, outage.track)
        }
    }

    @Test
    fun pausedOnTheServerWithNoLocalAudioIsPaused() {
        val state = sessionPlayerStateOf(nowPlaying(isPlaying = false), localPlaying = false)
        assertEquals(Player.STATE_READY, state.playbackState)
        assertFalse(state.playWhenReady)
    }
}
