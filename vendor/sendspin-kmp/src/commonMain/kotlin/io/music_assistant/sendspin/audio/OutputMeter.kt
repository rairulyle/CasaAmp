// Added by CasaAmp (see vendored.md).
package io.music_assistant.sendspin.audio

import io.music_assistant.sendspin.api.OutputStats
import io.music_assistant.sendspin.api.SinkFormat
import kotlin.math.abs

/** Sums up for [OutputStats] on the audio thread: numbers only, and one report a second. */
internal class OutputMeter(private val report: (OutputStats) -> Unit) {
    private enum class Cut { NONE, CUTTING, WRITTEN }

    private class Gauge {
        private var least = Long.MAX_VALUE
        private var sum = 0L
        private var count = 0

        fun add(micros: Long) {
            least = minOf(least, micros)
            sum += micros
            count++
        }

        fun clear() {
            least = Long.MAX_VALUE
            sum = 0
            count = 0
        }

        fun level(): OutputStats.Level? = if (count == 0) null else OutputStats.Level(least, sum / count)
    }

    private var format: SinkFormat? = null
    private var decoder: String? = null
    private var bufferFrames: Int? = null
    private val sinkLeft = Gauge()
    private val waiting = Gauge()
    private var writtenMicros = 0L
    private var underrunsBefore = 0
    private var underruns = 0
    private var underrunsInCut = 0
    private var cut = Cut.NONE
    private var decodedMicros = 0L
    private var decodingMicros = 0L
    private var longestDecodeMicros = 0L
    private var longestPauseMicros = 0L
    private var undecoded = 0
    private var breaks = 0
    private var longestBreakMicros = 0L
    private var cutMicros = 0L
    private var paddedMicros = 0L
    private var resampledMicros = 0L
    private var nextChunkMicros = NONE
    private var leadAtFirstMicros: Long? = null
    private var leadMicros: Long? = null
    private var reportedAtMicros = 0L

    val isRunning: Boolean get() = format != null
    private val isSettled: Boolean get() = writtenMicros >= SETTLED_MICROS

    fun begin(format: SinkFormat, decoder: String?, bufferFrames: Int?, underruns: Int, nowMicros: Long) {
        this.format = format
        this.decoder = decoder
        this.bufferFrames = bufferFrames
        underrunsBefore = underruns
        this.underruns = underruns
        underrunsInCut = 0
        cut = Cut.NONE
        sinkLeft.clear()
        waiting.clear()
        writtenMicros = 0
        decodedMicros = 0
        decodingMicros = 0
        longestDecodeMicros = 0
        longestPauseMicros = 0
        undecoded = 0
        breaks = 0
        longestBreakMicros = 0
        cutMicros = 0
        paddedMicros = 0
        resampledMicros = 0
        nextChunkMicros = NONE
        leadAtFirstMicros = null
        leadMicros = null
        reportedAtMicros = nowMicros
    }

    /** [audioMicros] is 0 for a chunk that gave none, [inSinkMicros] null when the sink cannot say what it holds. */
    fun decoded(chunkMicros: Long, audioMicros: Long, tookMicros: Long, inSinkMicros: Long?, waitingMicros: Long) {
        if (!isRunning) return
        decodingMicros += tookMicros
        if (isSettled) {
            longestDecodeMicros = maxOf(longestDecodeMicros, tookMicros)
            waiting.add(waitingMicros)
            if (inSinkMicros != null) sinkLeft.add((inSinkMicros - tookMicros).coerceAtLeast(0L))
        }
        if (audioMicros == 0L) {
            undecoded++
            return
        }
        decodedMicros += audioMicros
        val step = if (nextChunkMicros == NONE) 0L else abs(chunkMicros - nextChunkMicros)
        if (step > BREAK_MICROS) {
            breaks++
            longestBreakMicros = maxOf(longestBreakMicros, step)
        }
        nextChunkMicros = chunkMicros + audioMicros
    }

    /** Asked before each chunk, so what is new came since the last one was taken up. */
    fun underruns(count: Int) {
        if (cut != Cut.NONE) underrunsInCut += (count - underruns).coerceAtLeast(0)
        if (cut == Cut.WRITTEN) cut = Cut.NONE
        underruns = count
    }

    fun paused(micros: Long) {
        if (isSettled) longestPauseMicros = maxOf(longestPauseMicros, micros)
    }

    fun cut(micros: Long) {
        cutMicros += micros
        cut = Cut.CUTTING
    }

    fun padded(micros: Long) {
        paddedMicros += micros
    }

    fun resampled(micros: Long) {
        resampledMicros += abs(micros)
    }

    fun wrote(micros: Long, leadMicros: Long?, nowMicros: Long) {
        writtenMicros += micros
        if (cut == Cut.CUTTING) cut = Cut.WRITTEN
        this.leadMicros = leadMicros
        if (isSettled && leadAtFirstMicros == null) leadAtFirstMicros = leadMicros
        if (nowMicros - reportedAtMicros < REPORT_MICROS) return
        reportedAtMicros = nowMicros
        tell(isOver = false)
    }

    fun end() {
        if (!isRunning) return
        tell(isOver = true)
        format = null
    }

    private fun tell(isOver: Boolean) {
        report(
            OutputStats(
                format = format ?: return,
                decoder = decoder,
                bufferFrames = bufferFrames,
                writtenMicros = writtenMicros,
                underruns = (underruns - underrunsBefore).coerceAtLeast(0),
                underrunsInCut = underrunsInCut,
                sinkLeft = sinkLeft.level(),
                waiting = waiting.level(),
                decodedMicros = decodedMicros,
                decodingMicros = decodingMicros,
                longestDecodeMicros = longestDecodeMicros,
                longestPauseMicros = longestPauseMicros,
                undecoded = undecoded,
                breaks = breaks,
                longestBreakMicros = longestBreakMicros,
                cutMicros = cutMicros,
                paddedMicros = paddedMicros,
                resampledMicros = resampledMicros,
                leadAtFirstMicros = leadAtFirstMicros,
                leadMicros = leadMicros,
                isOver = isOver,
            ),
        )
    }

    private companion object {
        const val NONE = Long.MIN_VALUE
        const val SETTLED_MICROS = 1_000_000L
        const val REPORT_MICROS = 1_000_000L

        /** Timestamps are whole microseconds, and a server may round them to a millisecond. */
        const val BREAK_MICROS = 2_000L
    }
}
