package com.skullpluggery.casaamp.core.playback

import com.skullpluggery.casaamp.core.library.Listened
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType
import com.skullpluggery.casaamp.core.model.Player
import com.skullpluggery.casaamp.core.model.PlayerQueue
import com.skullpluggery.casaamp.core.model.PlaybackState
import com.skullpluggery.casaamp.core.model.QueueItem
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ListenedToTest {
    private val episode = MediaItem("e1", "files--1", uri = "files--1://podcast_episode/e1", mediaType = MediaType.PODCAST_EPISODE, resumePositionMs = 77_000)

    private fun on(item: MediaItem, state: PlaybackState): NowPlaying {
        val player = Player("p", activeSource = "p")
        val queue = PlayerQueue("p", currentIndex = 0, state = state, currentItem = QueueItem("q", "p", duration = 600, mediaItem = item))
        return nowPlayingOf(PlaybackSource(player, player, queue), baseUrl = "")
    }

    @Test fun theItemThatPlaysIsWhereItIsNow() {
        assertEquals(Listened.Playing(130), on(episode, PlaybackState.PLAYING).listenedTo(episode) { 130.6 })
        assertEquals(Listened.Playing(0), on(episode, PlaybackState.PLAYING).listenedTo(episode.copy(fullyPlayed = true)) { 0.2 })
    }

    @Test fun pausedItStopsThereAndNotWhereItWasSavedBefore() {
        val paused = on(episode, PlaybackState.PAUSED)
        assertEquals(Listened.Partly(130), paused.listenedTo(episode) { 130.6 })
        assertEquals(Listened.Played, paused.listenedTo(episode) { 595.0 })
        assertEquals(Listened.Partly(77), paused.listenedTo(episode) { 0.0 })
    }

    @Test fun anyOtherItemIsWhereItWasSaved() {
        val other = episode.copy(itemId = "e2", uri = "files--1://podcast_episode/e2")
        assertEquals(Listened.Partly(77), on(other, PlaybackState.PLAYING).listenedTo(episode) { 130.0 })
        assertEquals(Listened.Partly(77), null.listenedTo(episode) { 130.0 })
        val track = MediaItem("t", "library", mediaType = MediaType.TRACK)
        assertNull(on(track, PlaybackState.PLAYING).listenedTo(track) { 130.0 })
    }
}
