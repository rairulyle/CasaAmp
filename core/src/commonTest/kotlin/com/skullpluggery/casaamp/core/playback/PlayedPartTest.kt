package com.skullpluggery.casaamp.core.playback

import com.skullpluggery.casaamp.core.model.Chapter
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType
import com.skullpluggery.casaamp.core.model.Metadata
import com.skullpluggery.casaamp.core.model.PlaybackState
import com.skullpluggery.casaamp.core.model.Player
import com.skullpluggery.casaamp.core.model.PlayerMedia
import com.skullpluggery.casaamp.core.model.PlayerQueue
import com.skullpluggery.casaamp.core.model.QueueItem
import com.skullpluggery.casaamp.core.queues.heldUntilStarted
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

class PlayedPartTest {
    private fun queue(type: MediaType = MediaType.TRACK, duration: Int? = 200, elapsed: Double = 50.0, state: PlaybackState = PlaybackState.PLAYING, item: String = "q1", stamp: Double = 1_000.0) = PlayerQueue(
        queueId = "p",
        currentIndex = 0,
        itemCount = 1,
        state = state,
        elapsedTime = elapsed,
        elapsedTimeLastUpdated = stamp,
        currentItem = QueueItem(item, "p", name = "Song", duration = duration, mediaItem = MediaItem(item, "library", name = "Song", mediaType = type)),
    )

    private fun playing(queue: PlayerQueue?, mediaDuration: Int? = null): NowPlaying {
        val player = Player("p", activeSource = "p", currentMedia = PlayerMedia(title = "Song", artist = "Band", duration = mediaDuration))
        return nowPlayingOf(PlaybackSource(player, player, queue), baseUrl = "")
    }

    private fun part(queue: PlayerQueue, serverNow: Double, mediaDuration: Int? = null) = playing(queue, mediaDuration).playedPart(queue.positionAt(serverNow))

    @Test fun aTrackIsAsFarAsItsPosition() {
        assertEquals(0.25, part(queue(), serverNow = 1_000.0))
        assertEquals(0.5, part(queue(), serverNow = 1_050.0))
    }

    @Test fun itNeverPassesEitherEnd() {
        assertEquals(1.0, playing(queue()).playedPart(200.4))
        assertEquals(0.0, playing(queue()).playedPart(-1.0))
    }

    @Test fun pausedItStandsStill() {
        val paused = queue(state = PlaybackState.PAUSED)
        assertEquals(listOf<Double?>(0.25, 0.25), listOf(1_000.0, 1_050.0).map { part(paused, it) })
    }

    @Test fun aTrackThatStartsWaitsAtItsStart() {
        val next = queue(item = "q2", elapsed = 0.0, stamp = 1_010.0).heldUntilStarted(queue())
        assertEquals(0.0, part(next, serverNow = 1_012.0))
    }

    @Test fun aStationHasNoLengthAlsoWhileItsSongHasOne() {
        assertNull(part(queue(MediaType.RADIO, duration = null), serverNow = 1_000.0))
        val station = playing(queue(MediaType.RADIO, duration = null), mediaDuration = 180)
        assertNull(station.duration)
        assertFalse(station.canSeek)
        assertNull(station.playedPart(50.0))
    }

    @Test fun nothingIsShownOfAnUnknownLength() {
        assertNull(part(queue(duration = null), serverNow = 1_000.0))
        assertNull(part(queue(duration = 0), serverNow = 1_000.0))
    }

    @Test fun aLengthTheSpeakerTellsCountsForATrack() = assertEquals(0.5, part(queue(duration = null), serverNow = 1_000.0, mediaDuration = 100))

    /* A speaker that plays from elsewhere tells of no position. */
    @Test fun nothingIsShownOfAnUnknownPosition() = assertNull(playing(queue = null, mediaDuration = 180).playedPart(0.0))

    @Test fun aBookIsAsFarAsInAllOfIt() {
        val book = queue(MediaType.AUDIOBOOK, duration = 7_200, elapsed = 3_600.0).let {
            val chapters = listOf(Chapter(1, "One", 0.0), Chapter(2, "Two", 3_500.0))
            it.copy(currentItem = it.currentItem!!.let { item -> item.copy(mediaItem = item.mediaItem!!.copy(metadata = Metadata(chapters = chapters))) })
        }
        assertEquals(0.5, part(book, serverNow = 1_000.0))
    }
}
