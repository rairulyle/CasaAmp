package com.skullpluggery.casaamp.core.playback

import com.skullpluggery.casaamp.core.model.RepeatMode
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ScreenOnTest {
    private val playing = NowPlaying(
        speakerId = "living", speakerName = "Living Room", speakerAvailable = true, queueId = "living",
        shuffle = false, repeat = RepeatMode.OFF, queueItemCount = 1,
        title = "Northern Lights", artist = "The Example Band", album = "Quiet Hours",
        baseUrl = "https://music.example.com", image = null, imageUrl = null, duration = 212,
        isPlaying = true, canSeek = true, hasQueue = true, trackRef = null, artistPage = null, albumPage = null,
    )

    @Test fun aTelevisionStaysOnWithMusicInNowPlaying() = assertTrue(keepsScreenOn(playing, nowPlayingInFront = true, television = true))

    @Test fun notWithoutMusicThatIsHeard() = listOf(null, playing.copy(isPlaying = false), playing.copy(isStarting = true)).forEach {
        assertFalse(keepsScreenOn(it, nowPlayingInFront = true, television = true), "$it")
    }

    @Test fun notOutsideNowPlaying() = assertFalse(keepsScreenOn(playing, nowPlayingInFront = false, television = true))

    @Test fun notOnATouchDevice() = assertFalse(keepsScreenOn(playing, nowPlayingInFront = true, television = false))
}
