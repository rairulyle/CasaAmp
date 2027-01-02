package com.skullpluggery.casaamp.playback

import com.skullpluggery.casaamp.core.diagnostics.ReportRow
import io.music_assistant.sendspin.api.OutputStats
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch

private const val TROUBLE_EVERY_MICROS = 10_000_000L
private const val MICROS_PER_MILLI = 1_000L
private const val MICROS_PER_SECOND = 1_000_000L

private val log = playbackLog("Sound")

/** How the sound got to the output, for a report: the last stretch as it stands, and a few lines of each in the log. */
class OutputWatch(scope: CoroutineScope) {
    private val told = MutableSharedFlow<OutputStats>(extraBufferCapacity = 16, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    private val lines = OutputLines()

    @Volatile private var last: OutputStats? = null

    val rows: List<ReportRow> get() = last?.let(::rowsOf).orEmpty()

    init {
        scope.launch {
            told.collect { stats ->
                last = stats
                lines.of(stats).forEach { line -> log.i { line } }
            }
        }
    }

    /* Called on the audio thread. */
    fun take(stats: OutputStats) {
        told.tryEmit(stats)
    }
}

/** One line when a stretch starts, one when it ends, and one at most every ten seconds for what went wrong in between. */
internal class OutputLines {
    private var running = false
    private var troubles = emptyList<String>()
    private var toldAtMicros = 0L

    fun of(stats: OutputStats): List<String> {
        val start = if (running) null else "goes out: ${formatOf(stats)}, buffer ${bufferOf(stats)}, decoder ${decoderOf(stats)}"
        if (!running) {
            troubles = emptyList()
            toldAtMicros = -TROUBLE_EVERY_MICROS
        }
        running = !stats.isOver
        val now = troublesOf(stats)
        val isNews = now != troubles && stats.writtenMicros - toldAtMicros >= TROUBLE_EVERY_MICROS
        val news = if (isNews && !stats.isOver) "after ${secondsOf(stats)}: ${now.joinToString(", ")}" else null
        if (news != null) {
            troubles = now
            toldAtMicros = stats.writtenMicros
        }
        val end = if (stats.isOver) rowsOf(stats).joinToString("; ") { "${it.label.lowercase()}: ${it.value}" } else null
        return listOfNotNull(start, news, end)
    }
}

internal fun rowsOf(stats: OutputStats): List<ReportRow> = listOf(
    ReportRow("Sound went out", "${formatOf(stats)} for ${secondsOf(stats)}, ${if (stats.isOver) "over" else "not over"}"),
    ReportRow("Output buffer", "${bufferOf(stats)}, ${leftOf(stats.sinkLeft)}"),
    ReportRow("Underruns", stats.underruns.toString()),
    ReportRow("Received ahead", leftOf(stats.waiting)),
    ReportRow("Decoding", "${decoderOf(stats)}, ${shareOf(stats)}, longest ${millis(stats.longestDecodeMicros)}"),
    ReportRow("Longest wait between writes", millis(stats.longestPauseMicros)),
    ReportRow("Lost or altered", (lostOf(stats) + listOfNotNull(amount("resampled by", stats.resampledMicros))).joinToString(", ").ifEmpty { "nothing" }),
    ReportRow("Against the server's time", "${leadOf(stats.leadAtFirstMicros)} at first, ${leadOf(stats.leadMicros)} at last"),
)

private fun troublesOf(stats: OutputStats): List<String> = listOfNotNull(counted(stats.underruns, "underrun")) + lostOf(stats)

private fun lostOf(stats: OutputStats): List<String> = listOfNotNull(
    counted(stats.breaks, "break")?.let { "$it of up to ${millis(stats.longestBreakMicros)}" },
    counted(stats.undecoded, "block")?.let { "$it not decoded" },
    amount("cut", stats.cutMicros),
    amount("padded", stats.paddedMicros),
)

private fun counted(count: Int, what: String): String? = if (count == 0) null else "$count $what${if (count == 1) "" else "s"}"

private fun amount(what: String, micros: Long): String? = if (micros == 0L) null else "$what ${millis(micros)}"

/* Its dots would have the log take it for the name of a server. */
private fun decoderOf(stats: OutputStats): String = stats.decoder?.replace('.', ' ') ?: "none"

private fun formatOf(stats: OutputStats): String = "${stats.format.sampleRate} Hz ${stats.format.bitDepth} bit"

private fun bufferOf(stats: OutputStats): String =
    stats.bufferFrames?.let { "$it frames (${millis(it * MICROS_PER_SECOND / stats.format.sampleRate)})" } ?: "not known"

private fun leftOf(level: OutputStats.Level?): String =
    level?.let { "least ${millis(it.leastMicros)}, usually ${millis(it.averageMicros)}" } ?: "not measured"

private fun shareOf(stats: OutputStats): String =
    if (stats.decodedMicros == 0L) "not measured" else "${stats.decodingMicros * 100 / stats.decodedMicros}% of the time"

private fun leadOf(micros: Long?): String = when {
    micros == null -> "not known"
    micros / MICROS_PER_MILLI == 0L -> "in time"
    micros < 0 -> "${millis(-micros)} behind"
    else -> "${millis(micros)} ahead"
}

private fun millis(micros: Long): String = "${micros / MICROS_PER_MILLI} ms"

private fun secondsOf(stats: OutputStats): String = "${stats.writtenMicros / MICROS_PER_SECOND} s"
