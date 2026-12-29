package com.skullpluggery.casaamp.core.lyrics

private const val BREAK_FROM_MS = 4_000L

/* What there is of the lyrics at one moment, for a place that shows a single line of them. A break has no words, from one
   time in the track to another; at the end of the track nothing ends it. */
sealed interface LyricsBrief {
    data object Loading : LyricsBrief
    data object Unsynced : LyricsBrief
    data class Line(val index: Int) : LyricsBrief
    data class Break(val index: Int, val fromMs: Long, val toMs: Long?) : LyricsBrief
}

/* The first line shows through a short intro, a break through a long one. */
fun lyricsBriefAt(lyrics: Lyrics, positionMs: Long, shiftMs: Int): LyricsBrief = when (lyrics) {
    Lyrics.None -> LyricsBrief.Loading
    is Lyrics.Plain -> LyricsBrief.Unsynced
    is Lyrics.Synced -> {
        val index = currentLineIndex(lyrics.lines, positionMs, shiftMs)
        val next = lyrics.lines.getOrNull(index + 1)?.dueMs(shiftMs)
        val words = lyrics.lines.getOrNull(index)?.text
        when {
            !words.isNullOrBlank() -> LyricsBrief.Line(index)
            words == null && next != null && next < BREAK_FROM_MS && lyrics.lines.first().text.isNotBlank() -> LyricsBrief.Line(0)
            else -> LyricsBrief.Break(index, lyrics.lines.getOrNull(index)?.dueMs(shiftMs) ?: 0, next)
        }
    }
}

/* Whether now playing offers lyrics: radio, audiobooks and podcasts are not `music` and have none. */
fun lyricsOffered(music: Boolean, wanted: Boolean, present: Boolean): Boolean = music && wanted && present
