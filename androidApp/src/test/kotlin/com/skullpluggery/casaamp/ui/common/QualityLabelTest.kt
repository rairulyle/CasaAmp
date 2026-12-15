package com.skullpluggery.casaamp.ui.common

import com.skullpluggery.casaamp.playback.StreamQuality
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class QualityLabelTest {
    @Test
    fun showsCodecBitDepthAndSampleRate() {
        assertEquals("FLAC 24/48", qualityLabel(StreamQuality("FLAC", 48000, 24)))
        assertEquals("FLAC 16/44.1", qualityLabel(StreamQuality("FLAC", 44100, 16)))
        assertEquals("PCM 24/96", qualityLabel(StreamQuality("PCM", 96000, 24)))
    }

    @Test
    fun isMissingWithoutAKnownFormat() {
        assertNull(qualityLabel(StreamQuality("", 48000, 24)))
        assertNull(qualityLabel(null))
    }

    @Test
    fun isMissingWhenBitDepthOrSampleRateIsZero() {
        assertNull(qualityLabel(StreamQuality("FLAC", 0, 24)))
        assertNull(qualityLabel(StreamQuality("FLAC", 48000, 0)))
    }
}
