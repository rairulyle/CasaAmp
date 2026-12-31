package com.skullpluggery.casaamp.ui.common

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

private val handleArrow = 8.dp

/* How far down a sheet has to be for its handle to be an arrow. */
internal val HandleBentBy = 48.dp

/* How much of an arrow the handle of a sheet is that is at `offset` and belongs at `rest`, in pixels. */
internal fun handleBend(offset: Float, rest: Float, bentBy: Float): Float = ((offset - rest) / bentBy).coerceIn(0f, 1f)

/* A sheet's handle in the middle of this place: a pill at rest, and an arrow down while it is pulled that way. */
internal fun DrawScope.drawHandle(color: Color, length: Dp, thickness: Dp, bend: Float) {
    val half = (length - thickness).toPx() / 2
    val drop = handleArrow.toPx() / 2 * bend
    val path = Path().apply {
        moveTo(center.x - half, center.y - drop)
        lineTo(center.x, center.y + drop)
        lineTo(center.x + half, center.y - drop)
    }
    drawPath(path, color, style = Stroke(thickness.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
}
