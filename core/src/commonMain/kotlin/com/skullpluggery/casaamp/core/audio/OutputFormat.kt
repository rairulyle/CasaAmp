package com.skullpluggery.casaamp.core.audio

private const val MIXER_RATE = 48_000
internal const val BASE_DEPTH = 16
private const val HI_RES_DEPTH = 24

/**
 * What this device reports about its audio output. [bitDepth] is null when the device does not say;
 * [fromDevice] is true when the depth comes from the capabilities that the device media is routed to
 * reports. The rate is always the primary mixer's. Neither value is measured on the audio that plays.
 * [device] is null when the system does not say which device media goes to.
 */
data class OutputFormat(val sampleRate: Int, val bitDepth: Int?, val fromDevice: Boolean, val device: OutputDevice? = null)

enum class OutputRoute { HDMI, HDMI_ARC, HDMI_EARC, USB, BLUETOOTH, DIGITAL, ANALOG, HEADPHONES, BUILT_IN }

/** What the system says of the device media goes to; what it can take at most is not what it is running at. */
data class OutputDevice(val name: String?, val route: OutputRoute?, val maxSampleRate: Int?, val maxBitDepth: Int?)

/** [PCM] is the uncompressed 16-bit 48 kHz stream every Sendspin server must produce; FLAC is offered at 48 and 44.1 kHz; OPUS is lossy, at 48 kHz. */
enum class SpeakerCodec { FLAC, PCM, OPUS }

/** What this TV advertises to the server, best first. */
data class SpeakerRequest(val codec: SpeakerCodec, val bitDepth: Int)

/*
 * Music Assistant keeps a track's own rate whenever the player advertises it, so the only way to have
 * its resampler and dither do the one conversion to a 48 kHz 16-bit output is to advertise nothing else.
 */
internal fun losslessRequestFor(output: OutputFormat?, canPlay24Bit: Boolean, matchOutput: Boolean): SpeakerRequest {
    val flac = SpeakerRequest(SpeakerCodec.FLAC, if (canPlay24Bit) HI_RES_DEPTH else BASE_DEPTH)
    if (!matchOutput || output?.bitDepth != BASE_DEPTH) return flac
    return SpeakerRequest(matchedCodecAt(output.sampleRate), BASE_DEPTH)
}

/* Only the PCM request comes at one rate; FLAC keeps a track's own, so the output still resamples. */
internal fun matchedCodecAt(sampleRate: Int): SpeakerCodec = if (sampleRate == MIXER_RATE) SpeakerCodec.PCM else SpeakerCodec.FLAC

/* Whether the matching is off and would change what this device asks for. */
fun matchingHelps(output: OutputFormat?, matchOutput: Boolean): Boolean =
    !matchOutput && losslessRequestFor(output, canPlay24Bit = true, matchOutput = true) != losslessRequestFor(output, canPlay24Bit = true, matchOutput = false)
