// Added by CasaAmp (see vendored.md).
package io.music_assistant.sendspin.api

/**
 * How one stretch of sound got to the sink, from its first write to a seek, a skip, a pause, another format or its end.
 * The totals run from its start. What is the least, the usual or the longest leaves out the first second, in which the sink fills.
 */
public data class OutputStats(
    val format: SinkFormat,
    /** The platform's name of the decoder, or null when it has none. */
    val decoder: String?,
    /** What the sink itself can hold, or null when the platform cannot say. */
    val bufferFrames: Int?,
    val writtenMicros: Long,
    /** How often the device had nothing to play. */
    val underruns: Int,
    /** Those of them that came between the start of a cut and the first write after it. */
    val underrunsInCut: Int,
    /** Left in the sink once the next chunk was decoded. */
    val sinkLeft: Level?,
    /** Received and not yet decoded. */
    val waiting: Level?,
    /** Audio decoded, and the time that took. */
    val decodedMicros: Long,
    val decodingMicros: Long,
    val longestDecodeMicros: Long,
    /** The longest time between the end of a write and the next. */
    val longestPauseMicros: Long,
    /** Chunks that gave no audio. */
    val undecoded: Int,
    /** Places where a chunk does not start where the audio of the last one ended, and the longest such step. */
    val breaks: Int,
    val longestBreakMicros: Long,
    val cutMicros: Long,
    val paddedMicros: Long,
    val resampledMicros: Long,
    /** How far ahead of the server's time the sound was after the first second, and is now; below zero it is behind. */
    val leadAtFirstMicros: Long?,
    val leadMicros: Long?,
    val isOver: Boolean,
) {
    public data class Level(val leastMicros: Long, val averageMicros: Long)
}
