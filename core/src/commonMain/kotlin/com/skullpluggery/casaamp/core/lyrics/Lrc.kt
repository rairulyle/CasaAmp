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

fun currentLineIndex(lines: List<LyricLine>, positionMs: Long): Int {
    var low = 0
    var high = lines.size
    while (low < high) {
        val middle = (low + high) ushr 1
        if (lines[middle].timeMs <= positionMs) low = middle + 1 else high = middle
    }
    return low - 1
}
