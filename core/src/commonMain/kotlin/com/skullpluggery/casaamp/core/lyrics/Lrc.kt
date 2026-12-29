package com.skullpluggery.casaamp.core.lyrics

data class LyricLine(val timeMs: Long, val text: String)

sealed interface Lyrics {
    data class Synced(val lines: List<LyricLine>) : Lyrics
    data class Plain(val text: String) : Lyrics
    data object None : Lyrics
}

private val timestamp = Regex("""\[(\d+):(\d{1,2})(?:[.:](\d+))?]""")
private val wordTag = Regex("""<\d+:\d{1,2}(?:[.:]\d+)?>""")
private val spaces = Regex(""" {2,}""")
private val leadingTimestamps = Regex("""^(?:${timestamp.pattern})+""")
private val offsetTag = Regex("""^\[offset:\s*([+-]?\d+)\s*]""", RegexOption.IGNORE_CASE)

private const val MAX_MINUTES = 1_000_000L
private const val MAX_OFFSET_MS = 86_400_000L
private const val SHIFT_STEP_MS = 500

/* How far a listener can move a track's lyrics: later when positive, unlike LRC's `[offset:]`. */
internal val lyricsShiftRange = -10_000..10_000

private fun MatchResult.timeMs(): Long? {
    val (minutes, seconds, fraction) = destructured
    val wholeMinutes = minutes.toLongOrNull()?.takeIf { it <= MAX_MINUTES } ?: return null
    val millis = fraction.take(3).padEnd(3, '0').toLong()
    return (wholeMinutes * 60 + seconds.toLong()) * 1_000 + millis
}

/* LRC's `[offset:]` is in milliseconds and a positive value makes every line come earlier. */
fun parseLrc(text: String): List<LyricLine> {
    val rows = text.removePrefix("\uFEFF").lines().map { it.trim() }
    val offset = rows.firstNotNullOfOrNull { row ->
        offsetTag.find(row)?.groupValues?.get(1)?.toLongOrNull()?.takeIf { it in -MAX_OFFSET_MS..MAX_OFFSET_MS }
    } ?: 0
    return rows.flatMap { row ->
        val stamps = leadingTimestamps.find(row) ?: return@flatMap emptyList()
        val words = row.substring(stamps.range.last + 1).replace(wordTag, "").replace(spaces, " ").trim()
        val times = timestamp.findAll(stamps.value).map { it.timeMs() }.toList()
        if (times.any { it == null }) return@flatMap emptyList()
        times.filterNotNull().map { LyricLine((it - offset).coerceAtLeast(0), words) }
    }.sortedBy { it.timeMs }
}

fun lyricsOf(lrc: String?, plain: String?): Lyrics {
    val synced = listOfNotNull(lrc, plain).map(::parseLrc).firstOrNull { it.isNotEmpty() }
    if (synced != null) return Lyrics.Synced(synced)
    val text = listOfNotNull(plain, lrc).map { it.trim() }.firstOrNull { it.isNotEmpty() }
    return text?.let(Lyrics::Plain) ?: Lyrics.None
}

internal fun LyricLine.dueMs(shiftMs: Int): Long = timeMs + shiftMs

fun currentLineIndex(lines: List<LyricLine>, positionMs: Long, shiftMs: Int = 0): Int {
    var low = 0
    var high = lines.size
    while (low < high) {
        val middle = (low + high) ushr 1
        if (lines[middle].dueMs(shiftMs) <= positionMs) low = middle + 1 else high = middle
    }
    return low - 1
}

/* The server seeks to whole seconds, so this is the one the line starts in: up to a second before it, never into it. */
fun lineSeekSeconds(lines: List<LyricLine>, index: Int, shiftMs: Int, duration: Int): Int =
    (lines[index].dueMs(shiftMs) / 1_000).coerceIn(0L, (duration - 1).coerceAtLeast(0).toLong()).toInt()

fun steppedShift(shiftMs: Int, later: Boolean): Int = (shiftMs + if (later) SHIFT_STEP_MS else -SHIFT_STEP_MS).coerceIn(lyricsShiftRange)
