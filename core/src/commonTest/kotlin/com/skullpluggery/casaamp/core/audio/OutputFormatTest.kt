package com.skullpluggery.casaamp.core.audio

import kotlin.test.Test
import kotlin.test.assertEquals

class OutputFormatTest {
    private val hdmi48 = OutputFormat(sampleRate = 48_000, bitDepth = 16, fromDevice = true)
    private val today = SpeakerRequest(SpeakerCodec.FLAC, bitDepth = 24)

    @Test
    fun anOutputOf48kHz16BitAsksForPcmAtThatFormatOnly() {
        val pcm = SpeakerRequest(SpeakerCodec.PCM, bitDepth = 16)
        assertEquals(pcm, losslessRequestFor(hdmi48, canPlay24Bit = true, matchOutput = true))
        assertEquals(pcm, losslessRequestFor(hdmi48, canPlay24Bit = false, matchOutput = true))
    }

    @Test
    fun a16BitOutputAtAnotherRateKeepsFlacAt16Bit() {
        val output = OutputFormat(sampleRate = 44_100, bitDepth = 16, fromDevice = true)
        assertEquals(today.copy(bitDepth = 16), losslessRequestFor(output, canPlay24Bit = true, matchOutput = true))
    }

    @Test
    fun anUnknownOrDeeperOutputKeepsTodaysRequest() {
        val unknownDepth = OutputFormat(sampleRate = 48_000, bitDepth = null, fromDevice = false)
        val deeper = OutputFormat(sampleRate = 48_000, bitDepth = 24, fromDevice = true)
        assertEquals(today, losslessRequestFor(unknownDepth, canPlay24Bit = true, matchOutput = true))
        assertEquals(today, losslessRequestFor(deeper, canPlay24Bit = true, matchOutput = true))
        assertEquals(today, losslessRequestFor(null, canPlay24Bit = true, matchOutput = true))
    }

    @Test
    fun below24BitDecodingTodaysRequestIs16Bit() {
        assertEquals(today.copy(bitDepth = 16), losslessRequestFor(null, canPlay24Bit = false, matchOutput = true))
    }

    @Test
    fun matchOutputOffIgnoresTheOutput() {
        assertEquals(today, losslessRequestFor(hdmi48, canPlay24Bit = true, matchOutput = false))
        assertEquals(today.copy(bitDepth = 16), losslessRequestFor(hdmi48, canPlay24Bit = false, matchOutput = false))
    }

    @Test
    fun onlyLosslessCodecsAreEverAsked() {
        val outputs = listOf(null, hdmi48, hdmi48.copy(sampleRate = 44_100), hdmi48.copy(bitDepth = null))
        val asked = outputs.flatMap { output ->
            listOf(true, false).flatMap { deep -> listOf(true, false).map { match -> losslessRequestFor(output, deep, match).codec } }
        }.toSet()
        assertEquals(setOf(SpeakerCodec.PCM, SpeakerCodec.FLAC), asked)
    }

    private fun asked(format: StreamFormat, metered: Boolean) = requestFor(hdmi48, canPlay24Bit = true, matchOutput = false, format, metered)

    @Test
    fun automaticIsSmallerOnlyOnAMeteredNetwork() {
        assertEquals(today, asked(StreamFormat.AUTOMATIC, metered = false))
        assertEquals(SpeakerRequest(SpeakerCodec.OPUS, bitDepth = 16), asked(StreamFormat.AUTOMATIC, metered = true))
    }

    @Test
    fun aChosenFormatIgnoresTheNetwork() {
        listOf(true, false).forEach { metered ->
            assertEquals(today, asked(StreamFormat.LOSSLESS, metered))
            assertEquals(SpeakerRequest(SpeakerCodec.OPUS, bitDepth = 16), asked(StreamFormat.SMALLER, metered))
        }
    }

    @Test
    fun losslessStillMatchesTheOutput() {
        val matched = requestFor(hdmi48, canPlay24Bit = true, matchOutput = true, StreamFormat.LOSSLESS, metered = true)
        assertEquals(SpeakerRequest(SpeakerCodec.PCM, bitDepth = 16), matched)
    }
}
