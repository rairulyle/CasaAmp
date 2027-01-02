package com.skullpluggery.casaamp.playback

import android.media.AudioDeviceInfo
import android.media.AudioFormat
import com.skullpluggery.casaamp.core.audio.MixerFormat
import com.skullpluggery.casaamp.core.audio.OutputDevice
import com.skullpluggery.casaamp.core.audio.OutputFormat
import com.skullpluggery.casaamp.core.audio.OutputRoute
import com.skullpluggery.casaamp.core.audio.RunningMixer
import com.skullpluggery.casaamp.core.audio.SpeakerCodec
import com.skullpluggery.casaamp.core.audio.SpeakerRequest
import com.skullpluggery.casaamp.core.audio.StreamFormat
import com.skullpluggery.casaamp.core.audio.matchesOutput
import com.skullpluggery.casaamp.core.audio.requestFor
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

@OptIn(ExperimentalCoroutinesApi::class)
class OutputDetectorTest {
    private val hdmi = intArrayOf(AudioFormat.ENCODING_PCM_16BIT, AudioFormat.ENCODING_AC3, AudioFormat.ENCODING_E_AC3, AudioFormat.ENCODING_DTS)

    @Test
    fun anOutputListingOnly16BitPcmIs16Bit() {
        assertEquals(OutputFormat(48_000, 16, fromDevice = true), outputFormatOf("48000", AudioDeviceInfo.TYPE_HDMI, hdmi))
    }

    @Test
    fun onlyWhatIsConnectedByHdmiOrUsbIsTakenAtItsWordFor16Bit() {
        val only16Bit = intArrayOf(AudioFormat.ENCODING_PCM_16BIT)
        fun depthOf(type: Int) = outputFormatOf("48000", type, only16Bit)?.bitDepth to device(type = type, encodings = only16Bit).maxBitDepth
        listOf(AudioDeviceInfo.TYPE_HDMI_ARC, AudioDeviceInfo.TYPE_HDMI_EARC, AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_HEADSET)
            .forEach { assertEquals(16 to 16, depthOf(it)) }
        listOf(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER, AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BUS)
            .forEach { assertEquals(null to null, depthOf(it)) }
    }

    @Test
    fun theBuiltInSpeakerIsSent24BitUnlessAnotherFormatIsChosen() {
        val speaker = outputFormatOf("48000", AudioDeviceInfo.TYPE_BUILTIN_SPEAKER, intArrayOf(AudioFormat.ENCODING_PCM_16BIT))
        fun asked(format: StreamFormat, sdkInt: Int = 36) =
            requestFor(speaker, canPlay24Bit(sdkInt), matchOutput = true, format, prefer24Bit = true, metered = false, highRates = true)
        listOf(StreamFormat.LOSSLESS, StreamFormat.AUTOMATIC, StreamFormat.FLAC).forEach { assertEquals(SpeakerRequest(SpeakerCodec.FLAC, 24), asked(it)) }
        assertEquals(SpeakerRequest(SpeakerCodec.PCM, 24), asked(StreamFormat.PCM))
        assertEquals(SpeakerRequest(SpeakerCodec.FLAC, 16), asked(StreamFormat.LOSSLESS, sdkInt = 30))
        assertEquals(false, matchesOutput(speaker, matchOutput = true, StreamFormat.LOSSLESS))
    }

    @Test
    fun aDeeperPcmEncodingMakesTheDepthUnknown() {
        listOf(AudioFormat.ENCODING_PCM_24BIT_PACKED, AudioFormat.ENCODING_PCM_32BIT, AudioFormat.ENCODING_PCM_FLOAT).forEach {
            assertEquals(OutputFormat(48_000, null, fromDevice = true), outputFormatOf("48000", AudioDeviceInfo.TYPE_HDMI, hdmi + it))
        }
    }

    @Test
    fun anOutputThatListsNoEncodingTakesAnyAndIsUnknown() {
        assertEquals(OutputFormat(44_100, null, fromDevice = true), outputFormatOf("44100", AudioDeviceInfo.TYPE_HDMI, intArrayOf()))
    }

    @Test
    fun anUnknownRoutedDeviceLeavesTheDepthUnknownAndNotFromTheDevice() {
        assertEquals(OutputFormat(48_000, null, fromDevice = false), outputFormatOf("48000", null, null))
    }

    @Test
    fun noMixerRateMeansNothingIsKnown() {
        assertNull(outputFormatOf(null, AudioDeviceInfo.TYPE_HDMI, hdmi))
        assertNull(outputFormatOf("", AudioDeviceInfo.TYPE_HDMI, hdmi))
        assertNull(outputFormatOf("0", AudioDeviceInfo.TYPE_HDMI, hdmi))
    }

    private fun device(name: String? = "AV Receiver", type: Int = AudioDeviceInfo.TYPE_HDMI, rates: IntArray = intArrayOf(), encodings: IntArray = hdmi) =
        outputDeviceOf(name, type, rates, encodings, model = "TV Box")

    @Test
    fun theDeviceIsWhatAndroidSaysOfIt() {
        val rates = intArrayOf(192_000, 44_100, 48_000)
        assertEquals(OutputDevice("AV Receiver", OutputRoute.HDMI, 192_000, 24), device(rates = rates, encodings = hdmi + AudioFormat.ENCODING_PCM_24BIT_PACKED))
        assertEquals(OutputDevice("AV Receiver", OutputRoute.HDMI, null, 16), device())
        assertEquals(OutputRoute.HDMI_EARC, device(type = AudioDeviceInfo.TYPE_HDMI_EARC).route)
        assertNull(device(type = AudioDeviceInfo.TYPE_BUS).route)
    }

    @Test
    fun aDeviceThatOnlyCarriesThisOnesModelHasNoName() {
        listOf("TV Box", " ", null).forEach { assertNull(device(name = it).name) }
    }

    @Test
    fun theDepthADeviceTakesIsLeftOutWhenItIsNotSaid() {
        assertNull(device(encodings = intArrayOf()).maxBitDepth)
        assertNull(device(encodings = hdmi + AudioFormat.ENCODING_PCM_FLOAT).maxBitDepth)
    }

    @Test
    fun aBurstOfRouteChangesAppliesOnce() = runTest {
        val hdmiOutput = OutputFormat(48_000, 16, fromDevice = true)
        val usbOutput = OutputFormat(96_000, null, fromDevice = true)
        var current = hdmiOutput
        var reads = 0
        val detector = OutputDetector(read = { reads++; current }, scope = backgroundScope)
        val seen = mutableListOf<OutputFormat?>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { detector.output.collect { seen += it } }
        runCurrent()
        current = usbOutput
        repeat(5) {
            detector.routeChanged()
            advanceTimeBy(100)
        }
        assertEquals(1, reads)
        advanceTimeBy(500)
        assertEquals(2, reads)
        assertEquals(listOf<OutputFormat?>(hdmiOutput, usbOutput), seen)
    }

    @Test
    fun aMixerThatFollowsTheTrackIsShownAtOnce() = runTest {
        val dac = OutputFormat(48_000, null, fromDevice = true, mixerFormats = listOf(MixerFormat(192_000, 24)))
        val running = MutableStateFlow<RunningMixer?>(null)
        val detector = OutputDetector(read = { dac }, scope = backgroundScope, mixer = running)
        runCurrent()
        assertEquals(dac, detector.output.value)
        running.value = RunningMixer(192_000, 24)
        runCurrent()
        assertEquals(dac.copy(sampleRate = 192_000, bitDepth = 24), detector.output.value)
    }

    @Test
    fun onlyIntegerPcmHasADepth() {
        val encodings = listOf(AudioFormat.ENCODING_PCM_16BIT, AudioFormat.ENCODING_PCM_24BIT_PACKED, AudioFormat.ENCODING_PCM_32BIT, AudioFormat.ENCODING_PCM_FLOAT)
        assertEquals(listOf(16, 24, 32, null), encodings.map(::depthOfPcm))
    }
}
