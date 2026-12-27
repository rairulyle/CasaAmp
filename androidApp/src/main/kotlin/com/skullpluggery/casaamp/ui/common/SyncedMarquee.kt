package com.skullpluggery.casaamp.ui.common

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.theme.LocalEffects
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

private val marqueeVelocity = 30.dp
private val marqueeGap = 48.dp
private val marqueeFade = 16.dp
private const val MARQUEE_PAUSE_MS = 1500L

/* Lines that scroll sideways together: they start at once, and the round ends when the longest has come round.
   Between rounds they rest, cut short. */
@Stable
class MarqueeGroup {
    private val distances = mutableStateMapOf<Any, Float>()
    internal var scrolled by mutableFloatStateOf(0f)
    internal var running by mutableStateOf(false)
    internal val longest: Float get() = distances.values.maxOrNull() ?: 0f

    internal fun report(line: Any, distance: Float) {
        if (distances[line] != distance) distances[line] = distance
    }

    internal fun forget(line: Any) {
        distances.remove(line)
    }

    internal fun rest() {
        running = false
        scrolled = 0f
    }
}

/* The lines scroll one round for each new value of `round`, after a pause, and none while it is null. */
@Composable
fun rememberMarqueeGroup(round: Any?): MarqueeGroup {
    val group = remember { MarqueeGroup() }
    val velocity = with(LocalDensity.current) { marqueeVelocity.toPx() }
    LaunchedEffect(group, velocity, round) {
        if (round == null) return@LaunchedEffect group.rest()
        snapshotFlow { group.longest }.collectLatest { longest ->
            group.rest()
            if (longest <= 0f) return@collectLatest
            delay(MARQUEE_PAUSE_MS)
            group.running = true
            animate(0f, longest, animationSpec = tween((longest / velocity * 1000).roundToInt(), easing = LinearEasing)) { value, _ ->
                group.scrolled = value
            }
            group.rest()
        }
    }
    return group
}

/* One line of a group; it scrolls only when it is too long for its room, fading at both ends while it does. With
   reduce effects it stays cut short. The scroll is read while drawing, so a round recomposes nothing. */
@Composable
fun MarqueeText(text: String, style: TextStyle, group: MarqueeGroup, modifier: Modifier = Modifier, color: Color = Color.Unspecified, textAlign: TextAlign = TextAlign.Start) {
    if (!LocalEffects.current.motion) {
        Text(text = text, style = style, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = textAlign, modifier = modifier)
        return
    }
    val line = remember { Any() }
    val gap = with(LocalDensity.current) { marqueeGap.toPx() }
    val fade = with(LocalDensity.current) { marqueeFade.toPx() }
    var distance by remember { mutableFloatStateOf(0f) }
    DisposableEffect(group, line) { onDispose { group.forget(line) } }
    Text(
        text = text,
        style = style,
        color = color,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        textAlign = textAlign,
        modifier = modifier
            .graphicsLayer { compositingStrategy = if (group.running && distance > 0f) CompositingStrategy.Offscreen else CompositingStrategy.Auto }
            .drawWithContent {
                val scrolling = group.running && distance > 0f
                val offset = min(group.scrolled, distance)
                clipRect {
                    translate(left = -offset) { this@drawWithContent.drawContent() }
                    if (scrolling) translate(left = distance - offset) { this@drawWithContent.drawContent() }
                }
                if (scrolling) {
                    if (offset > 0f) drawRect(Brush.horizontalGradient(listOf(Color.Black, Color.Transparent), endX = fade), blendMode = BlendMode.DstOut)
                    drawRect(Brush.horizontalGradient(listOf(Color.Transparent, Color.Black), startX = size.width - fade, endX = size.width), blendMode = BlendMode.DstOut)
                }
            }
            .layout { measurable, constraints ->
                val natural = measurable.maxIntrinsicWidth(Constraints.Infinity)
                /* An intrinsic measurement has no width to compare with. */
                if (constraints.hasBoundedWidth) {
                    distance = if (natural > constraints.maxWidth) natural + gap else 0f
                    group.report(line, distance)
                }
                val placeable = measurable.measure(if (group.running && natural > constraints.maxWidth) constraints.copy(minWidth = 0, maxWidth = Constraints.Infinity) else constraints)
                val width = min(placeable.width, constraints.maxWidth)
                layout(width, placeable.height) { placeable.place(0, 0) }
            },
    )
}
