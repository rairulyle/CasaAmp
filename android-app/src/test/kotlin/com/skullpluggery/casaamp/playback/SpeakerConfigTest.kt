package com.skullpluggery.casaamp.playback

import com.russhwolf.settings.MapSettings
import com.skullpluggery.casaamp.core.audio.SpeakerCodec
import com.skullpluggery.casaamp.core.audio.SpeakerRequest
import io.music_assistant.sendspin.api.AudioCodec
import io.music_assistant.sendspin.api.SampleRateRange
import io.music_assistant.sendspin.api.WireVersion
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotSame
import kotlin.test.assertNull
import kotlin.test.assertSame

class SpeakerConfigTest {
    private val volume = GainVolumeControl(MapSettings())
    private val inputs = SpeakerInputs(
        sendspinUrl = "wss://music.example.com/sendspin",
        token = "token-1",
        serverVersion = "2.10.16",
        name = "Living Room TV",
        request = SpeakerRequest(SpeakerCodec.FLAC, bitDepth = 24),
        delayMs = 0,
    )
    private val pcmOnly = SpeakerRequest(SpeakerCodec.PCM, bitDepth = 16, keepsTrackRate = false)

    private fun configOf(inputs: SpeakerInputs) = buildConfig(inputs, endpointFor(inputs, null), volume)

    @Test
    fun losslessAdvertisesFlacOnly() {
        val config = configOf(inputs)
        assertEquals(listOf(AudioCodec.FLAC), config.codecPreference)
        assertEquals("Living Room TV", config.deviceName)
        assertEquals(10, config.bufferSeconds)
        assertEquals(0, config.userDelayMs)
        assertNull(config.source)
        assertSame(volume, config.volume)
    }

    @Test
    fun aDelayedOutputIsPlayedEarlier() {
        assertEquals(-120, configOf(inputs.copy(delayMs = 120)).userDelayMs)
    }

    @Test
    fun theRequestedBitDepthIsAdvertised() {
        assertEquals(24, configOf(inputs).bitDepth)
        assertEquals(16, configOf(inputs.copy(request = inputs.request.copy(bitDepth = 16))).bitDepth)
    }

    @Test
    fun flacIsAdvertisedAtTheStandardRates() {
        assertEquals(SampleRateRange.STANDARD, configOf(inputs).sampleRates)
    }

    @Test
    fun theRatesOfAUsbDacAreAdvertisedToo() {
        val config = configOf(inputs.copy(request = inputs.request.copy(hiResRates = listOf(96_000, 192_000))))
        assertEquals(SampleRateRange.STANDARD + listOf(96_000, 192_000), config.sampleRates)
    }

    @Test
    fun withoutCdRateOnly48kAndTheRatesOfTheDacAreAdvertised() {
        val config = configOf(inputs.copy(request = inputs.request.copy(hiResRates = listOf(96_000), keeps44k = false)))
        assertEquals(SampleRateRange.STANDARD - 44_100 + listOf(96_000), config.sampleRates)
    }

    @Test
    fun pcmOnlyAdvertisesNoCodecSoOnlyTheGuaranteedPcmFormatRemains() {
        val config = configOf(inputs.copy(request = pcmOnly))
        assertEquals(emptyList(), config.codecPreference)
        assertEquals(16, config.bitDepth)
        assertEquals(SampleRateRange.STANDARD, config.sampleRates)
    }

    @Test
    fun aChosenPcmIsAdvertisedAtItsDepthAndTheStandardRates() =
        listOf(16, 24).forEach { depth ->
            val config = configOf(inputs.copy(request = SpeakerRequest(SpeakerCodec.PCM, depth)))
            assertEquals(listOf(AudioCodec.PCM), config.codecPreference)
            assertEquals(depth, config.bitDepth)
            assertEquals(SampleRateRange.STANDARD, config.sampleRates)
        }

    @Test
    fun theSmallerFormatAdvertisesOpusWithoutFlac() {
        val config = configOf(inputs.copy(request = SpeakerRequest(SpeakerCodec.OPUS, bitDepth = 16)))
        assertEquals(listOf(AudioCodec.OPUS), config.codecPreference)
    }

    @Test
    fun endpointIsReusedWhenNothingChanged() {
        val first = endpointFor(inputs, null)
        assertSame(first, endpointFor(inputs.copy(name = "Den", request = pcmOnly), first))
        assertSame(first, endpointFor(inputs.copy(serverVersion = "2.10.20"), first))
    }

    @Test
    fun endpointChangesWithTokenUrlOrWire() {
        val first = endpointFor(inputs, null)
        assertNotSame(first, endpointFor(inputs.copy(token = "token-2"), first))
        assertNotSame(first, endpointFor(inputs.copy(sendspinUrl = "ws://other.example.com:8095/sendspin"), first))
        val older = endpointFor(inputs.copy(serverVersion = "2.10.8"), first)
        assertNotSame(first, older)
        assertEquals(WireVersion.SPEC_1_0, older.wire)
    }

    @Test
    fun endpointCarriesTheToken() {
        val endpoint = endpointFor(inputs, null)
        assertEquals("token-1", endpoint.authToken)
        assertEquals("wss://music.example.com/sendspin", endpoint.url)
        assertEquals(WireVersion.SPEC_1_0_RC2, endpoint.wire)
    }
}
