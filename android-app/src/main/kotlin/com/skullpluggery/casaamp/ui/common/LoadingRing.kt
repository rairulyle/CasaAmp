package com.skullpluggery.casaamp.ui.common

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.LocalEffects

private val ringSize = 24.dp
private val ringStroke = 3.dp
private const val RING_SWEEP = 270f

/* Something that is on its way, without a word. */
@Composable
fun LoadingRing(modifier: Modifier = Modifier) {
    val color = CasaTheme.colors.textSecondary
    Canvas(modifier = modifier.size(ringSize).spinning()) {
        val stroke = ringStroke.toPx()
        drawArc(
            color = color,
            startAngle = -90f,
            sweepAngle = RING_SWEEP,
            useCenter = false,
            topLeft = Offset(stroke / 2, stroke / 2),
            size = Size(size.width - stroke, size.height - stroke),
            style = Stroke(stroke, cap = StrokeCap.Round),
        )
    }
}

/* Stands still where effects are reduced. */
@Composable
internal fun Modifier.spinning(): Modifier {
    if (!LocalEffects.current.motion) return this
    val angle = rememberInfiniteTransition(label = "spin").animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(durationMillis = 1_200, easing = LinearEasing)),
        label = "spinAngle",
    )
    return graphicsLayer { rotationZ = angle.value }
}
