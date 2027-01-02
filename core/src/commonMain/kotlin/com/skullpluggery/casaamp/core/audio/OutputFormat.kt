package com.skullpluggery.casaamp.core.audio

import com.skullpluggery.casaamp.core.model.AudioFormat

internal const val MIXER_RATE = 48_000
private const val CD_RATE = 44_100
internal const val BASE_DEPTH = 16
private const val HI_RES_DEPTH = 24

/**
 * What this device reports about its audio output. [bitDepth] is null when the device does not say;
 * [fromDevice] is true when the depth comes from the capabilities that the device media is routed to
 * reports. The rate is the primary mixer's. Neither value is measured on the audio that plays.
 * [device] is null when the system does not say which device media goes to. [mixerFormats] are those the mixer can be
 * set to for each track, in which case rate and depth are the ones it is set to (see [runningAt]); mostly there are none.
 */
data class OutputFormat(
    val sampleRate: Int,
    val bitDepth: Int?,
    val fromDevice: Boolean,
    val device: OutputDevice? = null,
    val mixerFormats: List<MixerFormat> = emptyList(),
) {
    /* The depth the output is limited to, which is not the depth it has for the track that plays now. */
    val takenDepth: Int? get() = if (mixerFormats.isEmpty()) bitDepth else mixerFormats.maxOf { it.bitDepth }
}

enum class OutputRoute { HDMI, HDMI_ARC, HDMI_EARC, USB, BLUETOOTH, DIGITAL, ANALOG, HEADPHONES, BUILT_IN }

/** What the system says of the device media goes to; what it can take at most is not what it is running at. */
data class OutputDevice(val name: String?, val route: OutputRoute?, val maxSampleRate: Int?, val maxBitDepth: Int?)

/** FLAC and PCM are lossless, at 48 and 44.1 kHz; OPUS is lossy, at 48 kHz. */
enum class SpeakerCodec { FLAC, PCM, OPUS }

/**
 * What this device advertises to the server. Without [keepsTrackRate] it is only the 16-bit 48 kHz PCM that every
 * Sendspin server must produce, which is also what a server falls back to when it cannot make what is asked for.
 * [hiResRates] are advertised beside 48 kHz and, with [keeps44k], 44.1 kHz.
 */
data class SpeakerRequest(
    val codec: SpeakerCodec,
    val bitDepth: Int,
    val keepsTrackRate: Boolean = true,
    val hiResRates: List<Int> = emptyList(),
    val keeps44k: Boolean = true,
)

internal fun SpeakerRequest.asParts(): FormatParts {
    val lossless = codec != SpeakerCodec.OPUS
    return FormatParts(codec.name, lossless, bitDepth.takeIf { lossless }, MIXER_RATE.takeUnless { keepsTrackRate })
}

internal fun SpeakerRequest.asFormat(source: AudioFormat?): AudioFormat = AudioFormat(
    contentType = if (codec == SpeakerCodec.PCM) "s${bitDepth}le" else codec.name.lowercase(),
    sampleRate = source?.sampleRate?.takeIf { keepsTrackRate }?.let(::rateSentFor) ?: MIXER_RATE,
    bitDepth = bitDepth,
)

/* A rate that is not advertised is raised to the next one that is, as Music Assistant does. */
private fun SpeakerRequest.rateSentFor(rate: Int): Int = when {
    rate == CD_RATE && !keeps44k -> MIXER_RATE
    rate <= MIXER_RATE -> rate
    else -> hiResRates.filter { it >= rate }.minOrNull() ?: hiResRates.maxOrNull() ?: MIXER_RATE
}

internal fun deepestOf(canPlay24Bit: Boolean): Int = if (canPlay24Bit) HI_RES_DEPTH else BASE_DEPTH

/* Whether the music is brought to the output's 16 bits before it gets there. */
fun matchesOutput(output: OutputFormat?, matchOutput: Boolean, format: StreamFormat): Boolean =
    matchOutput && format.followsOutput && output?.takenDepth == BASE_DEPTH

/* A mixer that follows the track, but not at 44.1 kHz: a track that Music Assistant brings to 48 kHz passes it as it is. */
internal fun converts44kBefore(output: OutputFormat?, matchOutput: Boolean, format: StreamFormat): Boolean {
    val rates = output?.mixerFormats.orEmpty().map { it.sampleRate }
    return matchOutput && format.followsOutput && MIXER_RATE in rates && CD_RATE !in rates
}

/*
 * Music Assistant keeps a track's own rate whenever the player advertises it, so the only way to have
 * its resampler and dither do the one conversion to a 48 kHz 16-bit output is to advertise nothing else. A mixer that
 * follows the track needs no conversion of the rate.
 */
internal fun losslessRequestFor(output: OutputFormat?, canPlay24Bit: Boolean, matchOutput: Boolean): SpeakerRequest {
    val flac = SpeakerRequest(SpeakerCodec.FLAC, deepestOf(canPlay24Bit))
    if (!matchOutput || output?.takenDepth != BASE_DEPTH) return flac
    val codec = if (output.mixerFormats.isEmpty()) matchedCodecAt(output.sampleRate) else SpeakerCodec.FLAC
    return SpeakerRequest(codec, BASE_DEPTH, keepsTrackRate = codec != SpeakerCodec.PCM)
}

/* Only the matched PCM comes at one rate; FLAC keeps a track's own, so the output still resamples. */
internal fun matchedCodecAt(sampleRate: Int): SpeakerCodec = if (sampleRate == MIXER_RATE) SpeakerCodec.PCM else SpeakerCodec.FLAC

/* Whether the matching is off and would change what this device asks for. */
fun matchingHelps(output: OutputFormat?, matchOutput: Boolean, format: StreamFormat): Boolean =
    !matchOutput && (matchesOutput(output, matchOutput = true, format) || converts44kBefore(output, matchOutput = true, format))
