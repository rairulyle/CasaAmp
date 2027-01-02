package com.skullpluggery.casaamp.core.audio

import com.skullpluggery.casaamp.core.model.AudioFormat
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame

class MixerFormatTest {
    private val dac = listOf(44_100, 48_000, 96_000, 192_000).flatMap { rate -> listOf(32, 16, 24).map { MixerFormat(rate, it) } }
    private val usb = OutputFormat(48_000, null, fromDevice = true, OutputDevice("DAC", OutputRoute.USB, 192_000, 32), dac)

    private fun asked(output: OutputFormat?, format: StreamFormat = StreamFormat.LOSSLESS, match: Boolean = true, deep: Boolean = true, metered: Boolean = false) =
        requestFor(output, canPlay24Bit = true, match, format, deep, metered)

    @Test
    fun theMixerGetsTheTracksOwnRateInTheSmallestDepthThatHoldsIt() {
        assertEquals(MixerFormat(44_100, 16), mixerFormatFor(44_100, 16, dac))
        assertEquals(MixerFormat(192_000, 24), mixerFormatFor(192_000, 24, dac))
        assertEquals(MixerFormat(192_000, 32), mixerFormatFor(192_000, 24, dac.filter { it.bitDepth != 24 }))
        assertEquals(MixerFormat(96_000, 16), mixerFormatFor(96_000, 24, dac.filter { it.bitDepth == 16 }))
    }

    @Test
    fun aRateTheDacDoesNotHaveIsLeftToTheSystem() {
        assertNull(mixerFormatFor(88_200, 24, dac))
        assertNull(mixerFormatFor(48_000, 16, emptyList()))
    }

    @Test
    fun theDacsHighRatesAreAskedForInEveryLosslessFormat() {
        val high = listOf(96_000, 192_000)
        assertEquals(SpeakerRequest(SpeakerCodec.FLAC, 24, hiResRates = high), asked(usb))
        assertEquals(asked(usb), asked(usb, match = false))
        assertEquals(asked(usb), asked(usb, StreamFormat.AUTOMATIC))
        assertEquals(SpeakerRequest(SpeakerCodec.PCM, 24, hiResRates = high), asked(usb, StreamFormat.PCM))
        assertEquals(SpeakerRequest(SpeakerCodec.FLAC, 16, hiResRates = high), asked(usb, StreamFormat.FLAC, deep = false))
        assertEquals(SpeakerRequest(SpeakerCodec.OPUS, 16), asked(usb, StreamFormat.OPUS))
        assertEquals(SpeakerRequest(SpeakerCodec.OPUS, 16), asked(usb, StreamFormat.AUTOMATIC, metered = true))
    }

    @Test
    fun ratesNoTrackIsOpenedAtAreNotAskedFor() {
        val odd = usb.copy(mixerFormats = listOf(32_000, 48_000, 384_000).map { MixerFormat(it, 24) })
        assertEquals(SpeakerRequest(SpeakerCodec.FLAC, 24), asked(odd))
    }

    @Test
    fun withoutMixerFormatsNothingElseIsAskedFor() = listOf(null, usb.copy(mixerFormats = emptyList()), OutputFormat(48_000, 16, true)).forEach { output ->
        StreamFormat.entries.forEach { format -> listOf(true, false).forEach { assertEquals(emptyList(), asked(output, format, match = it).hiResRates) } }
    }

    @Test
    fun a16BitDacIsMatchedInDepthOnlyAndA16BitTrackDoesNotMakeADeeperOne16Bit() {
        val only16 = usb.copy(mixerFormats = dac.filter { it.bitDepth == 16 })
        assertEquals(SpeakerRequest(SpeakerCodec.FLAC, 16, hiResRates = listOf(96_000, 192_000)), asked(only16))
        assertEquals(24, asked(only16, match = false).bitDepth)
        val playingCd = usb.runningAt(RunningMixer(44_100, 16))
        assertEquals(asked(usb), asked(playingCd))
        assertFalse(matchesOutput(playingCd, matchOutput = true, StreamFormat.LOSSLESS))
    }

    @Test
    fun theOutputRunsAtWhatTheMixerIsSetToOnlyWhereItFollowsTheTrack() {
        assertEquals(usb.copy(sampleRate = 192_000, bitDepth = 32), usb.runningAt(RunningMixer(192_000, 32)))
        assertSame(usb, usb.runningAt(null))
        val fixed = usb.copy(mixerFormats = emptyList())
        assertSame(fixed, fixed.runningAt(RunningMixer(192_000, 32)))
    }

    @Test
    fun whatIsSentKeepsARateThatWasAskedForAndIsRaisedToTheNextOne() {
        val flac = asked(usb)
        fun sent(request: SpeakerRequest, rate: Int) = request.asFormat(AudioFormat("flac", rate, 24)).sampleRate
        assertEquals(listOf(44_100, 48_000, 96_000, 96_000, 192_000, 192_000), listOf(44_100, 48_000, 88_200, 96_000, 192_000, 384_000).map { sent(flac, it) })
        assertEquals(48_000, sent(flac.copy(hiResRates = emptyList()), 192_000))
    }
}
