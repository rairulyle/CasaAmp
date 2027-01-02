package com.skullpluggery.casaamp.ui.common

import com.skullpluggery.casaamp.core.audio.LocalStage
import com.skullpluggery.casaamp.core.audio.MixerFormat
import com.skullpluggery.casaamp.core.audio.OutputFormat
import com.skullpluggery.casaamp.core.audio.SpeakerCodec
import com.skullpluggery.casaamp.core.audio.SpeakerRequest
import com.skullpluggery.casaamp.core.audio.NotBitPerfectReason
import com.skullpluggery.casaamp.core.audio.PathFix
import com.skullpluggery.casaamp.core.audio.PathStage
import com.skullpluggery.casaamp.core.audio.PathVerdict
import com.skullpluggery.casaamp.core.audio.PlayingAudio
import com.skullpluggery.casaamp.core.audio.ServerSetting
import com.skullpluggery.casaamp.core.audio.StreamFormat
import com.skullpluggery.casaamp.core.audio.QualityTier
import com.skullpluggery.casaamp.core.model.AudioFidelity
import com.skullpluggery.casaamp.core.model.AudioFormat
import com.skullpluggery.casaamp.core.model.AudioProcessing
import com.skullpluggery.casaamp.core.model.AudioQuality
import com.skullpluggery.casaamp.core.model.CrossfadeMode
import com.skullpluggery.casaamp.core.model.OutputDetails
import com.skullpluggery.casaamp.core.model.QueueProcessing
import com.skullpluggery.casaamp.core.model.Player
import com.skullpluggery.casaamp.core.model.StreamDetails
import com.skullpluggery.casaamp.core.playback.PlayingNow
import com.skullpluggery.casaamp.core.playback.PlayingStream
import com.skullpluggery.casaamp.core.providers.ProviderNames
import com.skullpluggery.casaamp.ui.tv.frame.previewNowPlaying
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

private val hiRes = AudioFormat("flac", 96000, 24)
private val details = StreamDetails(
    provider = "qobuz--a",
    audioFormat = hiRes,
    audioProcessing = AudioProcessing(
        AudioFidelity(AudioQuality.HI_RES, null),
        QueueProcessing(pcmFormat = AudioFormat("s24le", 96000, 24), crossfadeMode = CrossfadeMode.DISABLED),
        listOf(OutputDetails(listOf("tv"), null, hiRes, AudioFidelity(AudioQuality.HI_RES, true))),
    ),
)

private val AudioPathViewModel.path get() = playing.value?.path?.path

@OptIn(ExperimentalCoroutinesApi::class)
class AudioPathViewModelTest {
    private val stream = MutableStateFlow<PlayingStream?>(PlayingStream(details, "tv", "tv", "tv"))
    private val playing = stream.map { PlayingNow(previewNowPlaying, it) }
    private val own = MutableStateFlow(false)
    private val stage = MutableStateFlow<LocalStage?>(null)
    private val names = MutableStateFlow(ProviderNames.NONE)

    @BeforeTest fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest fun tearDown() {
        scope.cancel()
        Dispatchers.resetMain()
    }

    private val players = MutableStateFlow(listOf(Player("tv", name = "Den")))
    private val scopes = MutableStateFlow<Set<String>?>(null)
    private val matchOutput = MutableStateFlow(true)
    private val highSampleRates = MutableStateFlow(false)
    private val streamFormat = MutableStateFlow(StreamFormat.LOSSLESS)

    private val scope = CoroutineScope(UnconfinedTestDispatcher())

    private fun viewModel() = AudioPathViewModel(PlayingAudio(playing, own, stage, names, players, scope).track, players, scopes, matchOutput, highSampleRates, streamFormat)

    @Test fun anotherSpeakerGetsTheServersPathAndTier() = runTest {
        val model = viewModel()
        assertEquals(QualityTier.HI_RES, model.playing.value?.quality?.tier)
        assertEquals(PathVerdict.BIT_PERFECT, model.path?.verdict)
        assertFalse(model.path!!.onThisDevice)
    }

    @Test fun onThisDeviceTheStageIsAddedAndFollowsVolumeAndOutput() = runTest {
        val model = viewModel()
        own.value = true
        assertNull(model.path, "this device's stage is not known yet")
        assertNull(model.playing.value?.quality)
        stage.value = LocalStage(null, OutputFormat(48000, 16, fromDevice = true), 100, muted = false)
        assertTrue(model.path!!.onThisDevice)
        assertEquals(QualityTier.LOSSLESS, model.playing.value?.quality?.tier)
        assertEquals(48000, model.playing.value?.quality?.format?.sampleRate)
        stage.value = stage.value!!.copy(volumeLevel = 50)
        assertEquals(50, model.path!!.stages.filterIsInstance<PathStage.Volume>().single().level)
    }

    @Test fun theSourceNameArrivesWithTheProviders() = runTest {
        val model = viewModel()
        assertNull(model.playing.value?.quality?.source?.name)
        names.value = ProviderNames(mapOf("qobuz--a" to "Qobuz"), emptyMap())
        assertEquals("Qobuz", model.playing.value?.quality?.source?.name)
    }

    @Test fun theFixesFollowTheAccountAndTheSetting() = runTest {
        val model = viewModel()
        assertEquals(emptyMap(), model.fixes.value)
        val chain = details.audioProcessing!!
        val crossfaded = chain.copy(queueProcessing = chain.queueProcessing!!.copy(crossfadeMode = CrossfadeMode.STANDARD_CROSSFADE))
        stream.value = PlayingStream(details.copy(audioProcessing = crossfaded), "tv", "tv", "tv")
        val crossfade = PathFix.Server(ServerSetting.CROSSFADE, "tv", "Den", allowed = true)
        assertEquals(mapOf<NotBitPerfectReason, PathFix>(NotBitPerfectReason.Crossfade to crossfade), model.fixes.value)
        scopes.value = emptySet()
        assertEquals(listOf<PathFix>(crossfade.copy(allowed = false)), model.fixes.value.values.toList())
        own.value = true
        stage.value = LocalStage(null, OutputFormat(48000, 16, fromDevice = true), 100, muted = false)
        assertFalse(PathFix.MatchOutput in model.fixes.value.values)
        matchOutput.value = false
        assertTrue(PathFix.MatchOutput in model.fixes.value.values)
        streamFormat.value = StreamFormat.FLAC
        assertFalse(PathFix.MatchOutput in model.fixes.value.values)
    }

    @Test fun aTrackThatIsConvertedForTheSwitchAloneLeadsToIt() = runTest {
        val model = viewModel()
        own.value = true
        val dac = OutputFormat(48000, 24, fromDevice = true, mixerFormats = listOf(MixerFormat(48000, 24), MixerFormat(96000, 24)))
        stage.value = LocalStage(null, dac, 100, muted = false, SpeakerRequest(SpeakerCodec.FLAC, 24))
        fun sent(format: AudioFormat) {
            val outputs = listOf(OutputDetails(listOf("tv"), null, format, AudioFidelity(AudioQuality.LOSSLESS, false)))
            stream.value = PlayingStream(details.copy(audioProcessing = details.audioProcessing!!.copy(outputs = outputs)), "tv", "tv", "tv")
        }
        sent(AudioFormat("flac", 48000, 24))
        assertEquals(mapOf<NotBitPerfectReason, PathFix>(NotBitPerfectReason.Resampled(96000, 48000) to PathFix.HighSampleRates), model.fixes.value)
        sent(AudioFormat("s16le", 48000, 16))
        assertEquals(emptyMap(), model.fixes.value)
        sent(AudioFormat("flac", 48000, 24))
        highSampleRates.value = true
        assertEquals(emptyMap(), model.fixes.value)
    }

    @Test fun nothingPlayingGivesNothing() = runTest {
        val model = viewModel()
        stream.value = null
        assertNull(model.playing.value?.quality)
        assertNull(model.path)
    }
}
