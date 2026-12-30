package com.skullpluggery.casaamp.core.playback

import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType
import com.skullpluggery.casaamp.core.model.PlaybackState
import com.skullpluggery.casaamp.core.model.Player
import com.skullpluggery.casaamp.core.playback.MoreAction.ADD_TO_PLAYLIST
import com.skullpluggery.casaamp.core.playback.MoreAction.AUDIO_PATH
import com.skullpluggery.casaamp.core.playback.MoreAction.LOOK
import com.skullpluggery.casaamp.core.playback.MoreAction.LYRICS
import com.skullpluggery.casaamp.core.playback.MoreAction.PARTY
import com.skullpluggery.casaamp.core.playback.MoreAction.QUEUE
import com.skullpluggery.casaamp.core.playback.MoreAction.REPEAT
import com.skullpluggery.casaamp.core.playback.MoreAction.SHUFFLE
import com.skullpluggery.casaamp.core.playback.MoreAction.SLEEP_TIMER
import com.skullpluggery.casaamp.core.playback.MoreAction.SPEED
import com.skullpluggery.casaamp.core.playback.MoreAction.SPEAKER
import com.skullpluggery.casaamp.core.playback.MoreAction.STOP
import com.skullpluggery.casaamp.core.playback.PlayerAction.NEXT
import com.skullpluggery.casaamp.core.playback.PlayerAction.PLAY_PAUSE
import com.skullpluggery.casaamp.core.playback.PlayerAction.PREVIOUS
import com.skullpluggery.casaamp.core.playback.PlayerAction.SKIP_BACK
import com.skullpluggery.casaamp.core.playback.PlayerAction.SKIP_FORWARD
import kotlin.test.Test
import kotlin.test.assertEquals

class PlayerActionsTest {
    private val outside = nowPlayingOf(sourceOf(Player(playerId = "p1", name = "Kitchen", available = true, playbackState = PlaybackState.PLAYING), emptyList(), emptyMap()), "https://music.example.com")
        .copy(title = "Line in", stops = null)

    private fun playing(type: MediaType) = outside.copy(
        hasQueue = true,
        canSeek = type != MediaType.RADIO,
        queueItemCount = 1,
        playingItem = MediaItem(itemId = "1", provider = "library", name = "Item", uri = "library://item/1", mediaType = type),
    )

    private fun more(playing: NowPlaying?, lyrics: Boolean = true, timer: Boolean = true, party: Boolean = false, look: Boolean = false) =
        moreActions(playing, lyricsUseful = lyrics, timerOffered = timer, streamKnown = false, partyOffered = party, lookOffered = look)

    @Test fun aTrackSkipsToItsNeighbors() {
        assertEquals(listOf(PREVIOUS, PLAY_PAUSE, NEXT), playing(MediaType.TRACK).transportActions)
    }

    @Test fun spokenItemsKeepTheirSkipsAroundPlay() {
        listOf(MediaType.AUDIOBOOK, MediaType.PODCAST_EPISODE).forEach {
            assertEquals(listOf(PREVIOUS, SKIP_BACK, PLAY_PAUSE, SKIP_FORWARD, NEXT), playing(it).transportActions)
        }
        assertEquals(listOf(PREVIOUS, PLAY_PAUSE, NEXT), playing(MediaType.AUDIOBOOK).copy(canSeek = false).transportActions)
    }

    @Test fun aStationAloneOnlyPlaysAndPauses() {
        assertEquals(listOf(PLAY_PAUSE), playing(MediaType.RADIO).transportActions)
        assertEquals(listOf(PREVIOUS, PLAY_PAUSE, NEXT), playing(MediaType.RADIO).copy(queueItemCount = 2).transportActions)
        assertEquals(listOf(PLAY_PAUSE), outside.transportActions)
    }

    @Test fun aTrackOffersEverythingTheMostUsedFirst() {
        assertEquals(
            listOf(SPEAKER, QUEUE, SHUFFLE, REPEAT, SLEEP_TIMER, ADD_TO_PLAYLIST, LYRICS, AUDIO_PATH, PARTY),
            more(playing(MediaType.TRACK), party = true),
        )
        assertEquals(LOOK, more(playing(MediaType.TRACK), party = true, look = true).last())
    }

    @Test fun stopIsOfferedWhileThereIsSomethingToStop() {
        assertEquals(listOf(SPEAKER, QUEUE, STOP, SLEEP_TIMER, AUDIO_PATH), more(playing(MediaType.RADIO).copy(stops = StopReach.SPEAKER)))
        assertEquals(listOf(SPEAKER, STOP, SLEEP_TIMER), more(outside.copy(stops = StopReach.GROUP), lyrics = false))
    }

    @Test fun whatDoesNothingForAnItemIsNotOffered() {
        assertEquals(listOf(SPEAKER, QUEUE, SLEEP_TIMER, AUDIO_PATH), more(playing(MediaType.RADIO)))
        listOf(MediaType.AUDIOBOOK, MediaType.PODCAST_EPISODE).forEach {
            assertEquals(listOf(SPEAKER, QUEUE, SPEED, SLEEP_TIMER, AUDIO_PATH), more(playing(it)), "$it")
            assertEquals(listOf(SPEAKER, QUEUE, SLEEP_TIMER, AUDIO_PATH), more(playing(it).copy(canSeek = false)), "$it")
        }
        assertEquals(listOf(SPEAKER, QUEUE, SLEEP_TIMER, ADD_TO_PLAYLIST, LYRICS, AUDIO_PATH), more(playing(MediaType.TRACK).copy(ordersItself = true)))
        assertEquals(listOf(SPEAKER, QUEUE, SHUFFLE, REPEAT, SLEEP_TIMER, ADD_TO_PLAYLIST, AUDIO_PATH), more(playing(MediaType.TRACK), lyrics = false))
    }

    @Test fun musicFromOutsideAQueueHasNoQueueActions() {
        assertEquals(listOf(SPEAKER, SLEEP_TIMER), more(outside, lyrics = false))
        assertEquals(listOf(SPEAKER, SLEEP_TIMER, AUDIO_PATH), moreActions(outside, lyricsUseful = false, timerOffered = true, streamKnown = true, partyOffered = false, lookOffered = false))
    }

    @Test fun withNothingPlayingTheSpeakerAndItsQueueStay() {
        listOf(null, outside.copy(title = "")).forEach {
            assertEquals(listOf(SPEAKER, QUEUE), more(it, timer = false, look = true))
            assertEquals(listOf(SPEAKER, QUEUE, SLEEP_TIMER, PARTY), more(it, party = true))
        }
    }
}
