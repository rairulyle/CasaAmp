package com.skullpluggery.casaamp.playback

import com.russhwolf.settings.MapSettings
import io.music_assistant.sendspin.api.AudioCodec
import io.music_assistant.sendspin.api.SampleRateRange
import io.music_assistant.sendspin.api.WireVersion
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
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
        sdkInt = 34,
        outputMaxSampleRate = 48000,
    )

    private fun configOf(inputs: SpeakerInputs) = buildConfig(inputs, endpointFor(inputs, null), volume)

    @Test
    fun flacOnlyAndNeverOpus() {
        val config = configOf(inputs)
        assertEquals(listOf(AudioCodec.FLAC), config.codecPreference)
        assertFalse(AudioCodec.OPUS in config.codecPreference)
        assertEquals("Living Room TV", config.deviceName)
        assertEquals(10, config.bufferSeconds)
        assertEquals(0, config.userDelayMs)
        assertNull(config.source)
        assertSame(volume, config.volume)
    }

    @Test
    fun bitDepth24FromApi31() {
        assertEquals(16, configOf(inputs.copy(sdkInt = 30)).bitDepth)
        assertEquals(24, configOf(inputs.copy(sdkInt = 31)).bitDepth)
    }

    @Test
    fun highRatesOnlyWhenOutputSupportsThem() {
        assertEquals(SampleRateRange.STANDARD, configOf(inputs.copy(outputMaxSampleRate = 48000)).sampleRates)
        assertEquals(SampleRateRange.HIGH, configOf(inputs.copy(outputMaxSampleRate = 96000)).sampleRates)
    }

    @Test
    fun endpointIsReusedWhenNothingChanged() {
        val first = endpointFor(inputs, null)
        assertSame(first, endpointFor(inputs.copy(name = "Den", sdkInt = 30, outputMaxSampleRate = 96000), first))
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
