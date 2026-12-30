package com.skullpluggery.casaamp.core.car

import com.skullpluggery.casaamp.core.library.KnownLikes
import com.skullpluggery.casaamp.core.library.PlayingLike
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType
import com.skullpluggery.casaamp.core.model.RepeatMode
import com.skullpluggery.casaamp.core.playback.NowPlaying
import com.skullpluggery.casaamp.core.playback.StationSong
import kotlin.test.Test
import kotlin.test.assertEquals

class CarButtonsTest {
    private fun playing(type: MediaType, favorite: Boolean? = null) = NowPlaying(
        speakerId = "own", speakerName = "", speakerAvailable = true, queueId = "own", shuffle = true, repeat = RepeatMode.ONE, queueItemCount = 5,
        title = "Neon Rain", artist = "", album = "", baseUrl = "", image = null, imageUrl = null, duration = 200, isPlaying = true, canSeek = true,
        hasQueue = true, trackRef = null, artistPage = null, albumPage = null,
        playingItem = MediaItem(itemId = "1", provider = "library", uri = "library://x/1", mediaType = type, favorite = favorite),
    )

    private fun buttons(now: NowPlaying, like: PlayingLike? = PlayingLike("own", now.playingItem!!)) = carButtonsOf(now, like, KnownLikes())

    @Test fun musicHasItsLikeAndItsOrder() =
        assertEquals(listOf(CarButton.Like(true), CarButton.Shuffle(true), CarButton.Repeat(RepeatMode.ONE)), buttons(playing(MediaType.TRACK, favorite = true)))

    @Test fun spokenItemsSkipSecondsAndKeepTheirOrder() {
        assertEquals(listOf(CarButton.SkipBack, CarButton.SkipForward, CarButton.Like(false)), buttons(playing(MediaType.AUDIOBOOK)))
        assertEquals(listOf(CarButton.SkipBack, CarButton.SkipForward), buttons(playing(MediaType.PODCAST_EPISODE), like = null))
    }

    @Test fun anEndlessMixOrdersItself() =
        assertEquals(listOf(CarButton.Like(false)), buttons(playing(MediaType.TRACK).copy(ordersItself = true)))

    @Test fun aLikeThatIsNotKnownToBeOfThisSongIsLeftOut() {
        val now = playing(MediaType.RADIO)
        assertEquals(emptyList(), buttons(now, PlayingLike("own", now.playingItem!!, StationSong("The Lanterns", "Neon Rain"))))
        assertEquals(emptyList(), buttons(now, PlayingLike("living", now.playingItem!!)))
    }

    @Test fun outsideACarOnlyTheLikeIsLeft() {
        val book = playing(MediaType.AUDIOBOOK)
        val like = PlayingLike("own", book.playingItem!!)
        assertEquals(listOf(CarButton.Like(false)), sessionButtonsOf(inCar = false, book, like, KnownLikes()))
        assertEquals(buttons(book), sessionButtonsOf(inCar = true, book, like, KnownLikes()))
    }

    @Test fun nothingPlayingHasNone() = assertEquals(emptyList(), carButtonsOf(null, null, KnownLikes()))
}
