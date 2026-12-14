package com.skullpluggery.casaamp.ui.common

import com.skullpluggery.casaamp.core.model.AudioFormat
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class QualityLabelTest {
    @Test
    fun showsCodecBitDepthAndSampleRate() {
        assertEquals("FLAC 24/48", qualityLabel(AudioFormat(contentType = "flac", sampleRate = 48000, bitDepth = 24)))
        assertEquals("FLAC 16/44.1", qualityLabel(AudioFormat(contentType = "flac", sampleRate = 44100, bitDepth = 16)))
    }

    @Test
    fun isMissingWithoutAKnownFormat() {
        assertNull(qualityLabel(AudioFormat(contentType = "?")))
        assertNull(qualityLabel(null))
    }

    @Test
    fun isMissingWhenBitDepthOrSampleRateIsZero() {
        assertNull(qualityLabel(AudioFormat(contentType = "flac", sampleRate = 0, bitDepth = 24)))
        assertNull(qualityLabel(AudioFormat(contentType = "flac", sampleRate = 48000, bitDepth = 0)))
    }
}
