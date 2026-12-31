package com.skullpluggery.casaamp.core.lyrics

import com.skullpluggery.casaamp.core.theme.LyricsLook

/* How long the lines take to move on to the next one. */
const val LINES_MOVE_MS = 950

private const val TRAILING_ROWS = 8

enum class LineStand { PASSED, JUST_PASSED, CURRENT, NEXT, LATER }

fun lineStand(index: Int, current: Int): LineStand = when {
    index == current -> LineStand.CURRENT
    index == current + 1 -> LineStand.NEXT
    index == current - 1 -> LineStand.JUST_PASSED
    index < current -> LineStand.PASSED
    else -> LineStand.LATER
}

/* `alpha` null: as faint as words can be and still read on what they stand on. */
data class LineLook(val alpha: Float?, val scale: Float, val blur: Float = 0f)

/* How the lines of synced lyrics look and move, in their page and in the player's column. Lines have a time and their words
   have none, so a style knows only when a line starts.
   `size`: of the letters, against the usual. `rest`: where the current line stands, and `roomBelow` what is kept under the last
   one, as parts of the height. `rowDelayMs`: how much later each row sets out than the one above it. `hop`: how high the new
   line jumps, in dp. */
data class LyricsStyle(
    val passed: LineLook = LineLook(0.24f, 0.93f, blur = 12f),
    val justPassed: LineLook = LineLook(0.24f, 0.93f, blur = 5f),
    val current: LineLook = LineLook(1f, 1.06f),
    val next: LineLook = LineLook(alpha = null, scale = 0.98f, blur = 5f),
    val later: LineLook = LineLook(0.38f, 0.95f, blur = 12f),
    val size: Float = 1f,
    val rest: Float = 0.055f,
    val roomBelow: Float = 0.55f,
    val rowDelayMs: Int = 0,
    val hop: Float = 0f,
) {
    val hidesLines: Boolean get() = later.alpha == 0f

    val longestDelayMs: Int get() = rowDelayMs * TRAILING_ROWS

    /* With effects reduced: the same lines, which only change. */
    val still: LyricsStyle
        get() = copy(
            passed = passed.copy(blur = 0f),
            justPassed = justPassed.copy(blur = 0f),
            next = next.copy(blur = 0f),
            later = later.copy(blur = 0f),
            rowDelayMs = 0,
            hop = 0f,
        )

    /* While someone is `reading` elsewhere in the lyrics, every line can be read. */
    fun look(stand: LineStand, reading: Boolean): LineLook {
        val look = when (stand) {
            LineStand.PASSED -> passed
            LineStand.JUST_PASSED -> justPassed
            LineStand.CURRENT -> current
            LineStand.NEXT -> next
            LineStand.LATER -> later
        }
        return if (reading && stand != LineStand.CURRENT) look.copy(alpha = null, blur = 0f) else look
    }

    fun rowDelay(index: Int, lead: Int): Int = (index - lead).coerceIn(0, TRAILING_ROWS) * rowDelayMs

    /* Whether a change of line is made in the style's own way: only as the song goes on, and if all of it is over before the
       line after that. Any other change, such as a seek, just moves the lines. */
    fun movesOn(lines: List<LyricLine>, from: Int, to: Int): Boolean {
        if (to != from + 1) return false
        val after = lines.getOrNull(to + 1) ?: return true
        return after.timeMs - lines[to].timeMs >= LINES_MOVE_MS + longestDelayMs
    }
}

private val classic = LyricsStyle()
private val cascade = LyricsStyle(rowDelayMs = 50)
private val spotlight = LyricsStyle(
    passed = LineLook(0f, 0.9f),
    justPassed = LineLook(0f, 0.9f),
    current = LineLook(1f, 1f),
    next = LineLook(alpha = null, scale = 0.9f),
    later = LineLook(0f, 0.9f),
    size = 1.25f,
    rest = 0.2f,
    roomBelow = 0.8f,
)
private val bounce = LyricsStyle(hop = 8f)

val LyricsLook.style: LyricsStyle
    get() = when (this) {
        LyricsLook.CLASSIC -> classic
        LyricsLook.CASCADE -> cascade
        LyricsLook.SPOTLIGHT -> spotlight
        LyricsLook.BOUNCE -> bounce
    }
