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
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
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
private const val MARQUEE_PAUSE_MS = 1500L

/* Lines that scroll sideways together: every round they all start at once, and a line that has come round
   waits for the longest one before the next round begins. */
@Stable
class MarqueeGroup {
    private val distances = mutableStateMapOf<Any, Float>()
    internal var scrolled by mutableFloatStateOf(0f)
    internal val longest: Float get() = distances.values.maxOrNull() ?: 0f

    internal fun report(line: Any, distance: Float) {
        if (distances[line] != distance) distances[line] = distance
    }

    internal fun forget(line: Any) {
        distances.remove(line)
    }
}

@Composable
fun rememberMarqueeGroup(): MarqueeGroup {
    val group = remember { MarqueeGroup() }
    val velocity = with(LocalDensity.current) { marqueeVelocity.toPx() }
    LaunchedEffect(group, velocity) {
        snapshotFlow { group.longest }.collectLatest { longest ->
            group.scrolled = 0f
            if (longest <= 0f) return@collectLatest
            while (true) {
                delay(MARQUEE_PAUSE_MS)
                animate(0f, longest, animationSpec = tween((longest / velocity * 1000).roundToInt(), easing = LinearEasing)) { value, _ ->
                    group.scrolled = value
                }
                group.scrolled = 0f
            }
        }
    }
    return group
}

/* One line of a group; it scrolls only when it is too long for its room. With reduce effects it is cut
   short instead. The scroll is read while drawing, so a round recomposes nothing. */
@Composable
fun MarqueeText(text: String, style: TextStyle, group: MarqueeGroup, modifier: Modifier = Modifier, color: Color = Color.Unspecified) {
    if (!LocalEffects.current.motion) {
        Text(text = text, style = style, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = modifier)
        return
    }
    val line = remember { Any() }
    val gap = with(LocalDensity.current) { marqueeGap.toPx() }
    var distance by remember { mutableFloatStateOf(0f) }
    DisposableEffect(group, line) { onDispose { group.forget(line) } }
    Text(
        text = text,
        style = style,
        color = color,
        maxLines = 1,
        softWrap = false,
        modifier = modifier
            .clipToBounds()
            .drawWithContent {
                val offset = min(group.scrolled, distance)
                translate(left = -offset) { this@drawWithContent.drawContent() }
                if (distance > 0f) translate(left = distance - offset) { this@drawWithContent.drawContent() }
            }
            .layout { measurable, constraints ->
                val placeable = measurable.measure(constraints.copy(maxWidth = Constraints.Infinity))
                val width = min(placeable.width, constraints.maxWidth)
                distance = if (placeable.width > width) placeable.width + gap else 0f
                group.report(line, distance)
                layout(width, placeable.height) { placeable.place(0, 0) }
            },
    )
}
