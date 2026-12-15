package com.skullpluggery.casaamp.core.lyrics

data class LyricLine(val timeMs: Long, val text: String)

sealed interface Lyrics {
    data class Synced(val lines: List<LyricLine>) : Lyrics
    data class Plain(val text: String) : Lyrics
    data object None : Lyrics
}

private val timestamp = Regex("""\[(\d+):(\d{1,2})(?:[.:](\d{1,3}))?]""")
private val leadingTimestamps = Regex("""^(?:${timestamp.pattern})+""")
private val offsetTag = Regex("""^\[offset:\s*([+-]?\d+)\s*]""", RegexOption.IGNORE_CASE)

private fun MatchResult.timeMs(): Long {
    val (minutes, seconds, fraction) = destructured
    val millis = fraction.padEnd(3, '0').toLongOrNull() ?: 0
    return (minutes.toLong() * 60 + seconds.toLong()) * 1_000 + millis
}

/* LRC's `[offset:]` is in milliseconds and a positive value makes every line come earlier. */
fun parseLrc(text: String): List<LyricLine> {
    val rows = text.removePrefix("\uFEFF").lines().map { it.trim() }
    val offset = rows.firstNotNullOfOrNull { offsetTag.find(it)?.groupValues?.get(1)?.toLongOrNull() } ?: 0
    return rows.flatMap { row ->
        val stamps = leadingTimestamps.find(row) ?: return@flatMap emptyList()
        val words = row.substring(stamps.range.last + 1).trim()
        timestamp.findAll(stamps.value).map { LyricLine((it.timeMs() - offset).coerceAtLeast(0), words) }.toList()
    }.sortedBy { it.timeMs }
}

fun lyricsOf(lrc: String?, plain: String?): Lyrics {
    val synced = listOfNotNull(lrc, plain).map(::parseLrc).firstOrNull { it.isNotEmpty() }
    if (synced != null) return Lyrics.Synced(synced)
    val text = listOfNotNull(plain, lrc).map { it.trim() }.firstOrNull { it.isNotEmpty() }
    return text?.let(Lyrics::Plain) ?: Lyrics.None
}

fun currentLineIndex(lines: List<LyricLine>, positionMs: Long): Int = lines.indexOfLast { it.timeMs <= positionMs }
