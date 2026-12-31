/*
 * Contains parts adapted from Mochy Music (https://github.com/realidkroo/Mochy-Music),
 * licensed under the GNU General Public License, version 3. Changed for CasaAmp, 2026.
 */
package com.skullpluggery.casaamp.ui.tv.nowplaying

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.width
import androidx.compose.ui.util.lerp
import androidx.compose.ui.zIndex
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.lyrics.Lyrics
import com.skullpluggery.casaamp.core.lyrics.LyricsBrief
import com.skullpluggery.casaamp.core.lyrics.LyricsStyle
import com.skullpluggery.casaamp.core.lyrics.currentLineIndex
import com.skullpluggery.casaamp.core.lyrics.lyricsBriefAt
import com.skullpluggery.casaamp.core.theme.NowPlayingLook
import com.skullpluggery.casaamp.theme.CasaMotion
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.theme.LocalEffects
import com.skullpluggery.casaamp.ui.common.CasaSurface
import com.skullpluggery.casaamp.ui.common.TouchTarget
import com.skullpluggery.casaamp.ui.common.WindowLayout
import com.skullpluggery.casaamp.ui.common.theme.CasaFocus

internal val cardMaxWidth = 600.dp
private val lineStart = 18.dp
private val lineFade = 18.dp
private const val QUIET_ALPHA = 0.55f
internal val cardLineStyle = CasaType.rowTitle.copy(fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.Bold)

/* The card of one line. */
internal val lyricsCardRoom = TouchTarget
internal val lyricsCardTakes = lyricsCardRoom + CasaSpace.small

internal fun cardAcross(columnStart: Float, columnEnd: Float, maxWidth: Float): ClosedFloatingPointRange<Float> {
    val width = (columnEnd - columnStart).coerceAtMost(maxWidth)
    val start = (columnStart + columnEnd - width) / 2
    return start..start + width
}

/* The player with the card's room taken from it counts that as the system's. */
internal fun WindowLayout.withLyricsCard(): WindowLayout = copy(insets = insets.copy(bottom = insets.bottom + lyricsCardTakes), lyricsCard = lyricsCardTakes)

/* The lyrics in the player: a card with one line at its bottom, or where its column has the room, the lines as they flow on
   their page, without a card around them and laid out for `linesHigh`, all the room they ever get. A press or a pull upwards
   opens them all. `place` is their own in the window. */
@Composable
internal fun LyricsCard(stage: LyricsStage, look: NowPlayingLook, style: LyricsStyle, lyrics: Lyrics, shiftMs: Int, position: () -> Double, linesHigh: (() -> Dp)?, place: () -> DpRect) {
    val bare = linesHigh != null
    DisposableEffect(stage) {
        stage.cardStands = true
        onDispose { stage.cardStands = false }
    }
    val colors = CasaTheme.colors
    val label = stringResource(R.string.settings_group_lyrics)
    val shape = if (bare) RoundedCornerShape(lyricsCardCorner) else RoundedCornerShape(topStart = lyricsCardCorner, topEnd = lyricsCardCorner)
    Box(
        modifier = Modifier
            .layout { measurable, constraints ->
                val at = place()
                val top = at.top.roundToPx().coerceAtMost(constraints.maxHeight)
                val card = measurable.measure(Constraints.fixed(at.width.roundToPx().coerceAtLeast(0), (at.bottom.roundToPx() - top).coerceAtLeast(0)))
                layout(constraints.maxWidth, constraints.maxHeight) { card.place(at.left.roundToPx(), top) }
            }
            .onPlaced { stage.cardPart = it }
            .lyricsPart(stage) { stage.card = it }
            .pulledUp(stage)
            .then(if (bare) Modifier.pressed(stage::show) else Modifier.drawBehind { if (stage.progress == 0f) drawLyricsCard(pastTheEdge(Rect(Offset.Zero, size)), lyricsCardCorner.toPx(), colors.text) }),
    ) {
        CasaSurface(
            onClick = stage::show,
            shape = ClickableSurfaceDefaults.shape(shape),
            colors = CasaFocus.colors(container = Color.Transparent),
            border = CasaFocus.border(shape),
            scale = CasaFocus.still,
            modifier = Modifier.okOrLooks(stage::show).fillMaxSize().focusRequester(stage.cardFocus).semantics { contentDescription = label },
        ) {}
        /* Over the surface, which would cut the line as it flies out of it, and which rises when it has focus. */
        if (linesHigh == null) {
            SideEffect { stage.lineToPage = cardToPage(style) }
            CardLine(stage, lyrics, shiftMs, position, Modifier.zIndex(1f).fillMaxWidth().height(lyricsCardRoom).padding(horizontal = lineStart))
        } else {
            val asHigh = Modifier.layout { measurable, constraints ->
                val lines = measurable.measure(Constraints.fixed(constraints.maxWidth, linesHigh().roundToPx()))
                layout(constraints.maxWidth, constraints.maxHeight) { lines.place(0, 0) }
            }
            ColumnLines(stage, look, style, lyrics, shiftMs, position, room = { place().height }, Modifier.zIndex(1f).then(asHigh).clearAndSetSemantics {})
        }
    }
}

/* The page's lines in the player's column. A finger goes to what they stand in, and so does a screen reader: they are not
   scrolled here, and lying over the button they would leave it a strip at their side. */
@Composable
private fun ColumnLines(stage: LyricsStage, look: NowPlayingLook, style: LyricsStyle, lyrics: Lyrics, shiftMs: Int, position: () -> Double, room: () -> Dp, modifier: Modifier) = BoxWithConstraints(modifier) {
    val type = remember(maxWidth, style.size) { linesTypeIn(maxWidth - blurRoom, style.size) }
    val wordsAt = with(LocalDensity.current) { blurRoom.toPx() }
    DisposableEffect(stage, type) {
        stage.bare = true
        stage.lineToPage = type.toPage
        onDispose {
            stage.bare = false
            stage.lineToPage = cardToPage(style)
        }
    }
    val goes = Modifier.graphicsLayer {
        alpha = 1f - smoothStep(stage.progress / CARD_GONE_BY)
        compositingStrategy = CompositingStrategy.ModulateAlpha
    }
    when (lyrics) {
        Lyrics.None -> BreakDots(type.dot, goes.padding(start = blurRoom, top = type.space * 2)) { 0f }
        is Lyrics.Plain -> PlainLines(lyrics.text, rememberLazyListState(), goes.padding(start = blurRoom).fillMaxSize(), scrolls = false, room = room) { Modifier.alpha(QUIET_ALPHA) }
        is Lyrics.Synced -> key(lyrics) {
            val lines = lyrics.lines
            val now = rememberPosition(position)
            val state = remember { LinesState().apply { current = currentLineIndex(lines, (position() * 1_000).toLong(), shiftMs) } }
            val onCard by rememberLineOnCard(lyrics, shiftMs, now)
            FollowPosition(state, lines, shiftMs, position)
            FlowingLines(
                lines = lines,
                state = state,
                list = remember { LazyListState(firstVisibleItemIndex = state.current.coerceAtLeast(0)) },
                type = type,
                look = look,
                style = style,
                now = now,
                shiftMs = shiftMs,
                scrolls = false,
                rest = restIn(maxHeight, with(LocalDensity.current) { type.style.lineHeight.toDp() }, type.space),
                room = room,
                modifier = Modifier.fillMaxSize(),
            ) { index ->
                if (index == onCard) Modifier.lineOnCard(stage, wordsAt).graphicsLayer { flyToPage(stage, pivot = Offset(wordsAt, size.height / 2)) } else goes
            }
        }
    }
}

/* The card follows the finger up. A pull downwards is left to the player, which it closes. */
private fun Modifier.pulledUp(stage: LyricsStage): Modifier = pointerInput(stage) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        val speed = VelocityTracker()
        var travelled = 0f
        var taken = false
        val distance = (stage.card?.top ?: size.height.toFloat()).coerceAtLeast(1f)
        while (true) {
            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
            if (!change.pressed) break
            val dy = change.positionChange().y
            travelled += dy
            if (!taken) {
                if (travelled > viewConfiguration.touchSlop) return@awaitEachGesture
                if (travelled > -viewConfiguration.touchSlop) continue
                taken = true
                stage.take()
            }
            change.consume()
            speed.addPosition(change.uptimeMillis, change.position)
            stage.move(-dy / distance)
        }
        if (taken) stage.letGo(-speed.calculateVelocity().y / distance)
    }
}

@Composable
private fun CardLine(stage: LyricsStage, lyrics: Lyrics, shiftMs: Int, position: () -> Double, modifier: Modifier) {
    val now = rememberPosition(position)
    val brief by remember(lyrics, shiftMs, now) { derivedStateOf { lyricsBriefAt(lyrics, (now.value * 1_000).toLong(), shiftMs) } }
    val motion = LocalEffects.current.motion
    /* Lines roll within a song. One of the last song would still roll out under the next one's title. */
    key(lyrics) {
        AnimatedContent(
            targetState = lyrics to brief,
            transitionSpec = {
                val roll = if (motion) {
                    (slideInVertically(CasaMotion.lineRolls) { it } + fadeIn(CasaMotion.lineFades)) togetherWith (slideOutVertically(CasaMotion.lineRolls) { -it } + fadeOut(CasaMotion.lineFades))
                } else {
                    EnterTransition.None togetherWith ExitTransition.None
                }
                roll using SizeTransform(clip = false)
            },
            contentAlignment = Alignment.CenterStart,
            label = "cardLine",
            modifier = modifier
                .lineOnCard(stage)
                .graphicsLayer { flyToPage(stage, pivot = Offset(0f, size.height / 2)) }
                .clipToBounds(),
        ) { (from, shown) ->
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.CenterStart) {
                when (shown) {
                    LyricsBrief.Loading -> BreakDots(dot = cardDot) { 0f }
                    LyricsBrief.Unsynced -> Text(
                        text = stringResource(R.string.lyrics_unsynced),
                        style = cardLineStyle,
                        color = CasaTheme.colors.text.copy(alpha = QUIET_ALPHA),
                        maxLines = 1,
                    )
                    is LyricsBrief.Break -> BreakDots(dot = cardDot) { breakPassed(shown, now.value) }
                    is LyricsBrief.Line -> (from as? Lyrics.Synced)?.lines?.getOrNull(shown.index)?.let { line ->
                        val ends = from.lines.getOrNull(shown.index + 1)?.timeMs ?: (line.timeMs + LAST_LINE_MS)
                        SlidingLine(line.text) { ((now.value * 1_000 - shiftMs - line.timeMs) / (ends - line.timeMs).coerceAtLeast(1)).toFloat() }
                    }
                }
            }
        }
    }
}

private const val LAST_LINE_MS = 5_000L

internal fun breakPassed(pause: LyricsBrief.Break, seconds: Double): Float =
    pause.toMs?.let { ((seconds * 1_000 - pause.fromMs) / (it - pause.fromMs).coerceAtLeast(1)).toFloat().coerceIn(0f, 1f) } ?: 0f

/* How much of what does not fit has slid away when `sung` of the line is: it waits for the first words and is there before
   the last. */
internal fun lineSlid(sung: Float): Float = smoothStep((sung - 0.1f) / 0.75f)

@Composable
private fun SlidingLine(text: String, sung: () -> Float) {
    var room by remember { mutableIntStateOf(0) }
    var length by remember { mutableIntStateOf(0) }
    val hidden = (length - room).coerceAtLeast(0)
    val still = LocalStillPlayer.current
    val target = remember(hidden, sung, still) { derivedStateOf { if (hidden == 0 || still) 0f else hidden * lineSlid(sung()) } }
    val slid = animateFloatAsState(target.value, CasaMotion.lineSlides, label = "lineSlides")
    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { room = it.width }
            .clipToBounds()
            .then(if (hidden > 0) Modifier.cutEnds(hidden.toFloat(), slid) else Modifier),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(
            text = text,
            style = cardLineStyle,
            color = CasaTheme.colors.text,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier
                .wrapContentWidth(Alignment.Start, unbounded = true)
                .onSizeChanged { length = it.width }
                .graphicsLayer { translationX = -slid.value },
        )
    }
}

/* Only the end that the line runs past fades, and only as far as it does. */
private fun Modifier.cutEnds(hidden: Float, slid: State<Float>): Modifier = graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
    drawContent()
    val fade = lineFade.toPx()
    val edge = (fade / size.width).coerceIn(0f, 0.5f)
    drawRect(
        brush = Brush.horizontalGradient(
            0f to Color.Black.copy(alpha = 1f - (slid.value / fade).coerceIn(0f, 1f)),
            edge to Color.Black,
            1f - edge to Color.Black,
            1f to Color.Black.copy(alpha = 1f - ((hidden - slid.value) / fade).coerceIn(0f, 1f)),
        ),
        blendMode = BlendMode.DstIn,
    )
}

private const val DOTS = 3
private const val DOT_REST_ALPHA = 0.3f
private val cardDot = 7.dp

/* A break in the words, filling as it passes. */
@Composable
internal fun BreakDots(dot: Dp, modifier: Modifier = Modifier, passed: () -> Float) {
    val color = CasaTheme.colors.text
    Canvas(modifier = modifier.size(width = dot * (DOTS * 2 - 1), height = dot)) {
        val at = passed() * DOTS
        repeat(DOTS) { i ->
            drawCircle(
                color = color.copy(alpha = lerp(DOT_REST_ALPHA, 1f, (at - i).coerceIn(0f, 1f))),
                radius = size.height / 2,
                center = Offset(size.height * (i * 2 + 0.5f), size.height / 2),
            )
        }
    }
}
