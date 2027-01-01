package com.skullpluggery.casaamp.core.playback

import com.skullpluggery.casaamp.core.model.RepeatMode
import kotlin.test.Test
import kotlin.test.assertEquals

class OtherSpeakerTest {
    private val playing = NowPlaying(
        speakerId = "living",
        speakerName = "Living Room",
        speakerAvailable = true,
        queueId = "living",
        shuffle = false,
        repeat = RepeatMode.OFF,
        queueItemCount = 3,
        title = "Neon Rain",
        artist = "Aurora",
        album = "Skies",
        baseUrl = "https://music.example.com",
        image = null,
        imageUrl = null,
        duration = 215,
        isPlaying = true,
        canSeek = true,
        hasQueue = true,
        trackRef = null,
        artistPage = null,
        albumPage = null,
    )

    private fun other(
        television: Boolean = false,
        switchedOn: Boolean = true,
        neededHere: Boolean = false,
        selectedPlaysHere: Boolean = false,
        live: Boolean = true,
        now: NowPlaying? = playing,
    ) = otherSpeakerOf(television, switchedOn, neededHere, selectedPlaysHere, live, now)

    @Test
    fun theSelectedSpeakerPlaysOrIsSilent() {
        assertEquals(OtherSpeaker.PLAYING, other())
        assertEquals(OtherSpeaker.SILENT, other(now = playing.copy(isPlaying = false)))
        assertEquals(OtherSpeaker.SILENT, other(now = null))
    }

    @Test
    fun aLostConnectionSaysNothingOfWhatPlays() = assertEquals(OtherSpeaker.SILENT, other(live = false))

    @Test
    fun thereIsNoneWhereTheControlsAreNotForIt() = listOf(
        other(television = true),
        other(switchedOn = false),
        other(neededHere = true),
        other(selectedPlaysHere = true),
    ).forEach { assertEquals(OtherSpeaker.NONE, it) }
}
