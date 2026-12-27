package com.skullpluggery.casaamp.ui.common

import com.skullpluggery.casaamp.core.audio.LocalStage
import com.skullpluggery.casaamp.core.audio.OutputFormat
import com.skullpluggery.casaamp.core.audio.PathVerdict
import com.skullpluggery.casaamp.core.audio.QualityTier
import com.skullpluggery.casaamp.core.model.AudioFidelity
import com.skullpluggery.casaamp.core.model.AudioFormat
import com.skullpluggery.casaamp.core.model.AudioProcessing
import com.skullpluggery.casaamp.core.model.AudioQuality
import com.skullpluggery.casaamp.core.model.CrossfadeMode
import com.skullpluggery.casaamp.core.model.OutputDetails
import com.skullpluggery.casaamp.core.model.QueueProcessing
import com.skullpluggery.casaamp.core.model.StreamDetails
import com.skullpluggery.casaamp.core.playback.PlayingStream
import com.skullpluggery.casaamp.core.providers.ProviderNames
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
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

@OptIn(ExperimentalCoroutinesApi::class)
class AudioPathViewModelTest {
    private val stream = MutableStateFlow<PlayingStream?>(PlayingStream(details, "tv", "tv", "tv"))
    private val own = MutableStateFlow(false)
    private val stage = MutableStateFlow<LocalStage?>(null)
    private val names = MutableStateFlow(ProviderNames.NONE)

    @BeforeTest fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest fun tearDown() = Dispatchers.resetMain()

    private fun viewModel() = AudioPathViewModel(stream, own, stage, names)

    @Test fun anotherSpeakerGetsTheServersPathAndTier() = runTest {
        val model = viewModel()
        assertEquals(QualityTier.HI_RES, model.line.value?.tier)
        assertEquals(PathVerdict.BIT_PERFECT, model.path.value?.verdict)
        assertFalse(model.path.value!!.onThisDevice)
    }

    @Test fun onThisDeviceTheStageIsAddedAndFollowsVolumeAndOutput() = runTest {
        val model = viewModel()
        own.value = true
        assertNull(model.path.value, "this device's stage is not known yet")
        assertNull(model.line.value)
        stage.value = LocalStage(null, OutputFormat(48000, 16, fromDevice = true), 100, muted = false)
        assertTrue(model.path.value!!.onThisDevice)
        assertEquals(QualityTier.LOSSLESS, model.line.value?.tier)
        assertEquals(48000, model.line.value?.format?.sampleRate)
        stage.value = stage.value!!.copy(volumeLevel = 50)
        assertEquals(50, model.path.value!!.stages.filterIsInstance<com.skullpluggery.casaamp.core.audio.PathStage.Volume>().single().level)
    }

    @Test fun theSourceNameArrivesWithTheProviders() = runTest {
        val model = viewModel()
        assertNull(model.line.value?.source?.name)
        names.value = ProviderNames(mapOf("qobuz--a" to "Qobuz"), emptyMap())
        assertEquals("Qobuz", model.line.value?.source?.name)
    }

    @Test fun nothingPlayingGivesNothing() = runTest {
        val model = viewModel()
        stream.value = null
        assertNull(model.line.value)
        assertNull(model.path.value)
    }
}
