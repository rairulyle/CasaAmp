package com.skullpluggery.casaamp.core.audio

import com.skullpluggery.casaamp.core.model.AudioQuality
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.StreamDetails
import com.skullpluggery.casaamp.core.model.RepeatMode
import com.skullpluggery.casaamp.core.playback.NowPlaying
import com.skullpluggery.casaamp.core.playback.PlayingNow
import com.skullpluggery.casaamp.core.playback.PlayingStream
import com.skullpluggery.casaamp.core.providers.ProviderNames
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.plus
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

private val PHONE_OUTPUT = OutputFormat(48000, null, fromDevice = true)
private val FLAC_24 = SpeakerRequest(SpeakerCodec.FLAC, 24)

/* The server drops its description of the path when a speaker stops, which is how one that cannot pause pauses. */
private fun StreamDetails.paused() = copy(audioProcessing = null)

private fun named(title: String) = NowPlaying(
    speakerId = "living", speakerName = "Living", speakerAvailable = true, queueId = "living", shuffle = false, repeat = RepeatMode.OFF,
    queueItemCount = 1, title = title, artist = "", album = "", baseUrl = "", image = null, imageUrl = null, duration = null,
    isPlaying = false, canSeek = true, hasQueue = true, trackRef = null, artistPage = null, albumPage = null,
)

@OptIn(ExperimentalCoroutinesApi::class)
class PlayingAudioTest {
    private val playing = MutableStateFlow<PlayingNow?>(null)
    private val own = MutableStateFlow(false)
    private val stage = MutableStateFlow<LocalStage?>(null)

    private fun TestScope.audio() =
        PlayingAudio(playing, own, stage, flowOf(ProviderNames.NONE), flowOf(emptyList()), backgroundScope + UnconfinedTestDispatcher(testScheduler))

    private fun show(details: StreamDetails, track: String = "1", speaker: String = "living") {
        playing.value = PlayingNow(named(track), PlayingStream(details, speaker, speaker, speaker, MediaItem(itemId = track, uri = "library://track/$track")))
    }

    private fun onThisDevice(output: OutputFormat = PHONE_OUTPUT, asked: SpeakerRequest = FLAC_24) {
        own.value = true
        stage.value = LocalStage(null, output, 100, false, asked)
    }

    private val hiRes = stream(FLAC_24_44, inputQuality = AudioQuality.HI_RES)

    private val PlayingAudio.line get() = track.value?.quality

    @Test fun onThisDeviceTheLineIsTheSamePausedAsPlaying() = runTest {
        onThisDevice()
        val audio = audio()
        show(hiRes)
        val whilePlaying = audio.line
        assertEquals(QualityLine(QualityTier.HI_RES, FormatParts("FLAC", lossless = true, bitDepth = 24, sampleRate = 48000), null), whilePlaying)
        show(hiRes.paused())
        assertEquals(whilePlaying, audio.line)
        show(hiRes)
        assertEquals(whilePlaying, audio.line)
    }

    @Test fun onThisDeviceTheTierIsTheShownFormatsWhenItWasNeverSeenToPlay() = runTest {
        onThisDevice()
        val audio = audio()
        show(hiRes.paused())
        assertEquals(QualityLine(QualityTier.HI_RES, FormatParts("FLAC", lossless = true, bitDepth = 24, sampleRate = 48000), null), audio.line)
        onThisDevice(asked = SpeakerRequest(SpeakerCodec.FLAC, 16))
        assertEquals(QualityLine(QualityTier.LOSSLESS, FormatParts("FLAC", lossless = true, bitDepth = 16, sampleRate = 48000), null), audio.line)
        onThisDevice(asked = SpeakerRequest(SpeakerCodec.OPUS, 16))
        assertEquals(QualityLine(null, FormatParts("OPUS", lossless = false), null), audio.line)
        assertEquals(PathOutcome.LOSSY_DELIVERY, audio.now.value?.path?.outcome)
    }

    @Test fun anotherOutputOrFormatOfThisDeviceCountsWhilePaused() = runTest {
        onThisDevice()
        val audio = audio()
        show(hiRes)
        show(hiRes.paused())
        onThisDevice(PHONE_OUTPUT.copy(device = OutputDevice("Headphones", OutputRoute.BLUETOOTH, null, null)))
        assertNull(audio.line?.tier)
        onThisDevice(asked = SpeakerRequest(SpeakerCodec.OPUS, 16))
        assertEquals(QualityLine(null, FormatParts("OPUS", lossless = false), null), audio.line)
    }
}
