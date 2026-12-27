package com.skullpluggery.casaamp.playback

import android.media.AudioDeviceInfo
import android.media.AudioFormat
import com.skullpluggery.casaamp.core.audio.OutputDevice
import com.skullpluggery.casaamp.core.audio.OutputFormat
import com.skullpluggery.casaamp.core.audio.OutputRoute
import kotlinx.coroutines.ExperimentalCoroutinesApi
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
        assertEquals(OutputFormat(48_000, 16, fromDevice = true), outputFormatOf("48000", hdmi))
    }

    @Test
    fun aDeeperPcmEncodingMakesTheDepthUnknown() {
        listOf(AudioFormat.ENCODING_PCM_24BIT_PACKED, AudioFormat.ENCODING_PCM_32BIT, AudioFormat.ENCODING_PCM_FLOAT).forEach {
            assertEquals(OutputFormat(48_000, null, fromDevice = true), outputFormatOf("48000", hdmi + it))
        }
    }

    @Test
    fun anOutputThatListsNoEncodingTakesAnyAndIsUnknown() {
        assertEquals(OutputFormat(44_100, null, fromDevice = true), outputFormatOf("44100", intArrayOf()))
    }

    @Test
    fun anUnknownRoutedDeviceLeavesTheDepthUnknownAndNotFromTheDevice() {
        assertEquals(OutputFormat(48_000, null, fromDevice = false), outputFormatOf("48000", null))
    }

    @Test
    fun noMixerRateMeansNothingIsKnown() {
        assertNull(outputFormatOf(null, hdmi))
        assertNull(outputFormatOf("", hdmi))
        assertNull(outputFormatOf("0", hdmi))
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
}
