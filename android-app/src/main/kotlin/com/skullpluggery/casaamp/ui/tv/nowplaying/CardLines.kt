package com.skullpluggery.casaamp.ui.tv.nowplaying

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.core.lyrics.Lyrics
import com.skullpluggery.casaamp.core.lyrics.LyricsBrief
import com.skullpluggery.casaamp.core.lyrics.lyricsBriefAt
import com.skullpluggery.casaamp.core.theme.NowPlayingLook
import com.skullpluggery.casaamp.theme.CasaMotion
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.LocalEffects
import com.skullpluggery.casaamp.theme.lyricNearAlpha
import com.skullpluggery.casaamp.ui.common.LocalWindowLayout

/* The lines before the current one that can still be seen: one, and as it leaves another. */
private const val PASSED_LINES = 2

/* A long one is not worth more than this part of the room. */
private const val MOST_FOR_PASSED = 3
private val linesTop = 13.dp

/* A line that does not fit whole is not shown, and one on its way in or out shows over this much of it. */
private val lineShowsOver = 14.dp
private val lineDot = 7.dp

/* Each line's top, down from the current one's at `at`, in lines of these heights with `gap` between them. */
internal fun lineTops(heights: List<Int>, current: Int, at: Int, gap: Int): List<Int> {
    val tops = heights.runningFold(0) { top, height -> top + height + gap }
    val from = tops.getOrElse(current) { 0 }
    return tops.dropLast(1).map { it - from + at }
}

/* How much of a line shows, 0 to 1, where `room` high is all there is. */
internal fun lineShows(top: Float, height: Int, room: Int, over: Float): Float =
    minOf(1f + top / over, 1f + (room - top - height) / over).coerceIn(0f, 1f)

/* Where the lines stood, so that they go on from there when the song does. */
private class LinesWay {
    private var line = NO_LINE
    var tops = emptyMap<Int, Float>()
    var from = 0f
        private set

    fun leadTo(line: Int, top: Int) {
        if (this.line == line) return
        from = tops[line]?.minus(top) ?: 0f
        this.line = line
    }
}

private val balancedLine = cardLineStyle.copy(lineBreak = LineBreak.Heading)

/* The lyrics around the current line, which stands under the one before it. They have no pointer input of their own: the card
   under them has it, and they are read in full on the page that it opens. */
@Composable
internal fun CardLines(stage: LyricsStage, look: NowPlayingLook, lyrics: Lyrics, shiftMs: Int, position: () -> Double, width: Dp, modifier: Modifier) {
    val now = rememberPosition(position)
    val brief by remember(lyrics, shiftMs, now) { derivedStateOf { lyricsBriefAt(lyrics, (now.value * 1_000).toLong(), shiftMs) } }
    val nearAlpha = lyricNearAlpha(
        onCover = when (look) {
            NowPlayingLook.COVER -> true
            NowPlayingLook.VINYL -> false
        },
    )
    val motion = LocalEffects.current.motion
    val layout = LocalWindowLayout.current
    val texts = remember(lyrics) {
        when (lyrics) {
            Lyrics.None -> listOf("")
            is Lyrics.Plain -> lyrics.text.lines().map { it.trim() }.filter { it.isNotEmpty() }
            is Lyrics.Synced -> lyrics.lines.map { it.text }
        }
    }
    val current = when (val shown = brief) {
        is LyricsBrief.Line -> shown.index
        is LyricsBrief.Break -> shown.index
        LyricsBrief.Loading, LyricsBrief.Unsynced -> 0
    }
    val ahead = (layout.height / lyricsRow(layout)).toInt()
    key(lyrics) {
        val way = remember { LinesWay() }
        val still = remember(current) { Animatable(1f) }
        LaunchedEffect(still, motion) { if (motion) still.animateTo(0f, CasaMotion.linesMoveOn) else still.snapTo(0f) }
        val shown = (current - PASSED_LINES..current + ahead).filter { it in texts.indices || it == current }
        Layout(
            modifier = modifier,
            content = {
                shown.forEach { line ->
                    key(line) {
                        val target = if (brief == LyricsBrief.Unsynced) nearAlpha else pageLineLook(line, current, nearAlpha, reading = false).alpha
                        val light = animateFloatAsState(target, if (motion) CasaMotion.lineLights else snap(), label = "cardLineLight")
                        Box(
                            modifier = Modifier
                                .layoutId(line)
                                .then(if (line == current) Modifier.lineOnCard(stage) else Modifier)
                                .graphicsLayer {
                                    if (line == current) flyToPage(stage, pivot = Offset(0f, size.height / 2), cardToPage = CARD_TO_PAGE) else alpha = 1f - smoothStep(stage.progress / CARD_GONE_BY)
                                    alpha *= light.value
                                    compositingStrategy = CompositingStrategy.ModulateAlpha
                                },
                        ) {
                            val text = texts.getOrElse(line) { "" }
                            if (text.isBlank()) {
                                BreakDots(lineDot, Modifier.padding(vertical = (layout.lineOf(cardLineStyle) - lineDot) / 2)) { (brief as? LyricsBrief.Break)?.takeIf { line == current }?.let { breakPassed(it, now.value) } ?: 0f }
                            } else {
                                Text(text = text, style = balancedLine, color = CasaTheme.colors.text)
                            }
                        }
                    }
                }
            },
        ) { measurables, constraints ->
            val lines = measurables.map { it.measure(Constraints(maxWidth = width.roundToPx())) }
            val at = shown.indexOf(current)
            val before = lines.getOrNull(at - 1)?.let { it.height + lineGap.roundToPx() } ?: 0
            val top = linesTop.roundToPx() + if (before * MOST_FOR_PASSED <= constraints.maxHeight) before else 0
            val tops = lineTops(lines.map { it.height }, at, top, lineGap.roundToPx())
            layout(constraints.maxWidth, constraints.maxHeight) {
                way.leadTo(current, top)
                val ys = tops.map { it + way.from * still.value }
                way.tops = shown.zip(ys).toMap()
                lines.zip(ys) { line, y ->
                    val shows = lineShows(y, line.height, constraints.maxHeight, lineShowsOver.toPx())
                    if (shows > 0f) line.placeWithLayer(0, y.toInt()) { alpha = shows; compositingStrategy = CompositingStrategy.ModulateAlpha }
                }
            }
        }
    }
}
