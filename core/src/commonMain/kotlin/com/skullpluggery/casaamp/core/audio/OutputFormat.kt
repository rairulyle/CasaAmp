package com.skullpluggery.casaamp.core.audio

private const val CD_RATE = 44_100
private const val MIXER_RATE = 48_000
private const val BASE_DEPTH = 16
private const val HI_RES_DEPTH = 24

/**
 * What this device reports about its audio output. [bitDepth] is null when the device does not say;
 * [fromDevice] is true when the depth comes from the capabilities that the device media is routed to
 * reports. The rate is always the primary mixer's. Neither value is measured on the audio that plays.
 */
data class OutputFormat(val sampleRate: Int, val bitDepth: Int?, val fromDevice: Boolean)

/** [PCM] is the uncompressed 16-bit 48 kHz stream every Sendspin server must produce. */
enum class SpeakerCodec { FLAC, PCM }

/** What this TV advertises to the server, best first. */
data class SpeakerRequest(val codec: SpeakerCodec, val bitDepth: Int, val sampleRates: List<Int>)

/*
 * Music Assistant keeps a track's own rate whenever the player advertises it, so the only way to have
 * its resampler and dither do the one conversion to a 48 kHz 16-bit output is to advertise nothing else.
 */
fun requestFor(output: OutputFormat?, canPlay24Bit: Boolean, matchOutput: Boolean): SpeakerRequest {
    val flac = SpeakerRequest(SpeakerCodec.FLAC, if (canPlay24Bit) HI_RES_DEPTH else BASE_DEPTH, listOf(MIXER_RATE, CD_RATE))
    if (!matchOutput || output?.bitDepth != BASE_DEPTH) return flac
    return if (output.sampleRate == MIXER_RATE) {
        SpeakerRequest(SpeakerCodec.PCM, BASE_DEPTH, listOf(MIXER_RATE))
    } else {
        flac.copy(bitDepth = BASE_DEPTH)
    }
}
