package com.skullpluggery.casaamp.playback

import io.music_assistant.sendspin.api.AudioCodec
import io.music_assistant.sendspin.api.Endpoint
import io.music_assistant.sendspin.api.LocalPlayerConfig
import io.music_assistant.sendspin.api.SampleRateRange
import io.music_assistant.sendspin.api.VolumeControl

private const val HI_RES_MIN_SDK = 31
private const val STANDARD_MAX_RATE = 48000
private const val BUFFER_SECONDS = 10

data class SpeakerInputs(
    val sendspinUrl: String,
    val token: String,
    val serverVersion: String,
    val name: String,
    val sdkInt: Int,
    val outputMaxSampleRate: Int,
) {
    // It holds the session token: keep it out of any log or crash report.
    override fun toString(): String = "SpeakerInputs(redacted)"
}

fun buildConfig(inputs: SpeakerInputs, endpoint: Endpoint.WebSocket, volume: VolumeControl): LocalPlayerConfig = LocalPlayerConfig(
    endpoint = endpoint,
    deviceName = inputs.name,
    codecPreference = listOf(AudioCodec.FLAC),
    bitDepth = if (inputs.sdkInt >= HI_RES_MIN_SDK) 24 else 16,
    bufferSeconds = BUFFER_SECONDS,
    userDelayMs = 0,
    source = null,
    sampleRates = if (inputs.outputMaxSampleRate > STANDARD_MAX_RATE) SampleRateRange.HIGH else SampleRateRange.STANDARD,
    volume = volume,
)

fun endpointFor(inputs: SpeakerInputs, previous: Endpoint.WebSocket?): Endpoint.WebSocket {
    val wire = wireFor(inputs.serverVersion)
    return previous?.takeIf { it.url == inputs.sendspinUrl && it.wire == wire && it.authToken == inputs.token }
        ?: Endpoint.WebSocket(inputs.sendspinUrl, wire, inputs.token)
}
