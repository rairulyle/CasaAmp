package com.skullpluggery.casaamp.playback

import android.media.AudioFormat
import com.skullpluggery.casaamp.core.audio.OutputFormat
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
