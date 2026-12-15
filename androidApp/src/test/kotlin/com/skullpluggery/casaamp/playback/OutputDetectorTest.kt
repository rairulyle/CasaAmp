package com.skullpluggery.casaamp.playback

import android.media.AudioFormat
import com.skullpluggery.casaamp.core.audio.OutputFormat
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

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
}
