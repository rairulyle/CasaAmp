package com.skullpluggery.casaamp.core.audio

import kotlinx.coroutines.flow.StateFlow

/** What the user wants this device to be sent: [AUTOMATIC] is lossless, but the smaller format where data is charged for. */
enum class StreamFormat { AUTOMATIC, LOSSLESS, SMALLER }

interface NetworkCost {
    /** Whether data is charged for on the network in use, or on the last one while there is none. */
    val metered: StateFlow<Boolean>
}

fun requestFor(output: OutputFormat?, canPlay24Bit: Boolean, matchOutput: Boolean, format: StreamFormat, metered: Boolean): SpeakerRequest {
    val smaller = format == StreamFormat.SMALLER || (format == StreamFormat.AUTOMATIC && metered)
    return if (smaller) SpeakerRequest(SpeakerCodec.OPUS, BASE_DEPTH) else losslessRequestFor(output, canPlay24Bit, matchOutput)
}
