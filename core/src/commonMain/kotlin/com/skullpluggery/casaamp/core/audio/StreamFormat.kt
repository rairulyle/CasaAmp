package com.skullpluggery.casaamp.core.audio

import kotlinx.coroutines.flow.StateFlow

/**
 * What the user wants this device to be sent. [LOSSLESS] follows the audio output, and so does [AUTOMATIC], which is
 * Opus where data is charged for. A codec chosen by name is what is asked for, whatever the output and the network.
 */
enum class StreamFormat { LOSSLESS, AUTOMATIC, OPUS, FLAC, PCM }

val StreamFormat.followsOutput: Boolean get() = this == StreamFormat.LOSSLESS || this == StreamFormat.AUTOMATIC

/* Opus has no depth of its own, and what follows the output takes its depth from there. */
val StreamFormat.hasDepthChoice: Boolean get() = this == StreamFormat.FLAC || this == StreamFormat.PCM

interface NetworkCost {
    /** Whether data is charged for on the network in use, or on the last one while there is none. */
    val metered: StateFlow<Boolean>
}

fun requestFor(
    output: OutputFormat?,
    canPlay24Bit: Boolean,
    matchOutput: Boolean,
    format: StreamFormat,
    prefer24Bit: Boolean,
    metered: Boolean,
    highRates: Boolean,
): SpeakerRequest {
    val opus = SpeakerRequest(SpeakerCodec.OPUS, BASE_DEPTH)
    val chosenDepth = deepestOf(prefer24Bit && canPlay24Bit)
    val request = when (format) {
        StreamFormat.LOSSLESS -> losslessRequestFor(output, canPlay24Bit, matchOutput)
        StreamFormat.AUTOMATIC -> if (metered) opus else losslessRequestFor(output, canPlay24Bit, matchOutput)
        StreamFormat.OPUS -> opus
        StreamFormat.FLAC -> SpeakerRequest(SpeakerCodec.FLAC, chosenDepth)
        StreamFormat.PCM -> SpeakerRequest(SpeakerCodec.PCM, chosenDepth)
    }
    return if (request.codec == SpeakerCodec.OPUS) {
        request
    } else {
        request.copy(hiResRates = if (highRates) hiResRatesOf(output?.mixerFormats.orEmpty()) else emptyList(), keeps44k = !converts44kBefore(output, matchOutput, format))
    }
}
