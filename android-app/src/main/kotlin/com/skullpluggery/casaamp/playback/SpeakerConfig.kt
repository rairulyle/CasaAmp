package com.skullpluggery.casaamp.playback

import com.skullpluggery.casaamp.core.audio.SpeakerCodec
import com.skullpluggery.casaamp.core.audio.SpeakerRequest
import io.music_assistant.sendspin.api.AudioCodec
import io.music_assistant.sendspin.api.Endpoint
import io.music_assistant.sendspin.api.LocalPlayerConfig
import io.music_assistant.sendspin.api.SampleRateRange
import io.music_assistant.sendspin.api.VolumeControl

private const val HI_RES_MIN_SDK = 31
private const val BUFFER_SECONDS = 10
private const val CD_RATE = 44_100

internal fun canPlay24Bit(sdkInt: Int): Boolean = sdkInt >= HI_RES_MIN_SDK

data class SpeakerInputs(
    val sendspinUrl: String,
    val token: String,
    val serverVersion: String,
    val name: String,
    val request: SpeakerRequest,
    val delayMs: Int,
) {
    // It holds the session token: keep it out of any log or crash report.
    override fun toString(): String = "SpeakerInputs(redacted)"
}

fun buildConfig(inputs: SpeakerInputs, endpoint: Endpoint.WebSocket, volume: VolumeControl): LocalPlayerConfig = LocalPlayerConfig(
    endpoint = endpoint,
    deviceName = inputs.name,
    codecPreference = when (inputs.request.codec) {
        SpeakerCodec.FLAC -> listOf(AudioCodec.FLAC)
        SpeakerCodec.OPUS -> listOf(AudioCodec.OPUS)
        // With no codec listed, the module advertises only PCM at 48 kHz and 16 bits.
        SpeakerCodec.PCM -> if (inputs.request.keepsTrackRate) listOf(AudioCodec.PCM) else emptyList()
    },
    bitDepth = inputs.request.bitDepth,
    bufferSeconds = BUFFER_SECONDS,
    // The module adds this to the time each sound is due, so a late output needs it negative.
    userDelayMs = -inputs.delayMs,
    source = null,
    sampleRates = (if (inputs.request.keeps44k) SampleRateRange.STANDARD else SampleRateRange.STANDARD - CD_RATE) + inputs.request.hiResRates,
    volume = volume,
)

fun endpointFor(inputs: SpeakerInputs, previous: Endpoint.WebSocket?): Endpoint.WebSocket {
    val wire = wireFor(inputs.serverVersion)
    return previous?.takeIf { it.url == inputs.sendspinUrl && it.wire == wire && it.authToken == inputs.token }
        ?: Endpoint.WebSocket(inputs.sendspinUrl, wire, inputs.token)
}
