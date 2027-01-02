package com.skullpluggery.casaamp.core.audio

import kotlin.test.Test
import kotlin.test.assertEquals

class OutputFormatTest {
    private val hdmi48 = OutputFormat(sampleRate = 48_000, bitDepth = 16, fromDevice = true)
    private val today = SpeakerRequest(SpeakerCodec.FLAC, bitDepth = 24)

    @Test
    fun anOutputOf48kHz16BitAsksForPcmAtThatFormatOnly() {
        val pcm = SpeakerRequest(SpeakerCodec.PCM, bitDepth = 16, keepsTrackRate = false)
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

    private val opus = SpeakerRequest(SpeakerCodec.OPUS, bitDepth = 16)
    private val bools = listOf(true, false)
    private val outputs = listOf(null, hdmi48, hdmi48.copy(sampleRate = 44_100), hdmi48.copy(bitDepth = 24), hdmi48.copy(bitDepth = null))

    private data class Situation(val output: OutputFormat?, val canPlay24Bit: Boolean, val matchOutput: Boolean, val prefer24Bit: Boolean, val metered: Boolean)

    private val situations = outputs.flatMap { output ->
        bools.flatMap { can -> bools.flatMap { match -> bools.flatMap { deep -> bools.map { metered -> Situation(output, can, match, deep, metered) } } } }
    }

    private fun Situation.asks(format: StreamFormat) = requestFor(output, canPlay24Bit, matchOutput, format, prefer24Bit, metered, highRates = false)

    private fun Situation.lossless() = losslessRequestFor(output, canPlay24Bit, matchOutput)

    @Test
    fun losslessFollowsTheOutputOnEveryNetwork() =
        situations.forEach { assertEquals(it.lossless(), it.asks(StreamFormat.LOSSLESS), "$it") }

    @Test
    fun automaticIsLosslessUntilTheNetworkIsMetered() =
        situations.forEach { assertEquals(if (it.metered) opus else it.lossless(), it.asks(StreamFormat.AUTOMATIC), "$it") }

    @Test
    fun opusIsAlwaysTheSame16BitRequest() =
        situations.forEach { assertEquals(opus, it.asks(StreamFormat.OPUS), "$it") }

    @Test
    fun aChosenLosslessCodecIsAskedForWhateverTheOutputAndTheNetwork() =
        listOf(StreamFormat.FLAC to SpeakerCodec.FLAC, StreamFormat.PCM to SpeakerCodec.PCM).forEach { (format, codec) ->
            situations.forEach {
                assertEquals(SpeakerRequest(codec, if (it.prefer24Bit && it.canPlay24Bit) 24 else 16), it.asks(format), "$it")
            }
        }

    @Test
    fun onlyAFormatThatFollowsTheOutputIsReducedForIt() {
        val following = setOf(StreamFormat.LOSSLESS, StreamFormat.AUTOMATIC)
        assertEquals(following, StreamFormat.entries.filter { matchesOutput(hdmi48, matchOutput = true, it) }.toSet())
        assertEquals(emptyList(), StreamFormat.entries.filter { matchesOutput(hdmi48, matchOutput = false, it) })
        assertEquals(emptyList(), StreamFormat.entries.filter { matchesOutput(hdmi48.copy(bitDepth = 24), matchOutput = true, it) })
        assertEquals(emptyList(), StreamFormat.entries.filter { matchesOutput(null, matchOutput = true, it) })
    }

    @Test
    fun aDepthIsChosenOnlyForAChosenLosslessCodec() =
        assertEquals(listOf(StreamFormat.FLAC, StreamFormat.PCM), StreamFormat.entries.filter { it.hasDepthChoice })
}
