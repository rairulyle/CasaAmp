package com.skullpluggery.casaamp.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.graphics.vector.toPath
import androidx.compose.ui.unit.dp
import java.util.concurrent.ConcurrentHashMap

internal const val ICON_GRID = 24f

/* What Solar draws its lines with. */
internal const val DRAWN_STROKE = 1.5f
private const val THIN_STROKE = 1f
private const val TELEVISION_STROKE = 2f

/* How thick the lines of the icons are, on their grid of 24: a TV is seen from further away. */
fun iconStroke(television: Boolean): Float = if (television) TELEVISION_STROKE else DRAWN_STROKE

val LocalIconStroke = staticCompositionLocalOf { DRAWN_STROKE }

/* One of AppIcons. The lines of a Linear one are as thick as the window asks for; a Bold one is the same everywhere. */
class AppIcon internal constructor(val name: String, internal val linear: Boolean, internal val mirrored: Boolean, private val scale: Float, internal val parts: List<IconPart>) {
    private val drawn = ConcurrentHashMap<Float, ImageVector>()

    val image: ImageVector
        @Composable @ReadOnlyComposable get() = image(LocalIconStroke.current)

    fun image(stroke: Float): ImageVector = (if (linear) stroke else DRAWN_STROKE).let { width -> drawn.getOrPut(width) { draw(width) } }

    /* Of a Bold one, whose parts are all filled. */
    internal val fills: List<Path> by lazy {
        parts.map { part -> addPathNodes(part.data).toPath().apply { fillType = if (part.evenOdd) PathFillType.EvenOdd else PathFillType.NonZero } }
    }

    private fun draw(stroke: Float): ImageVector = parts
        .fold(ImageVector.Builder(name, ICON_GRID.dp, ICON_GRID.dp, ICON_GRID, ICON_GRID, autoMirror = mirrored).addGroup(scaleX = scale, scaleY = scale, pivotX = ICON_GRID / 2, pivotY = ICON_GRID / 2)) { icon, part -> icon.add(part, stroke) }
        .clearGroup()
        .build()
}

internal class IconPart(val data: String, val line: Float?, val roundCap: Boolean, val roundJoin: Boolean, val evenOdd: Boolean)

/* Some parts of the Linear drawings are lines turned into outlines, and dots. A line along the outline's edge makes them
   as much thicker as the others. */
private fun ImageVector.Builder.add(part: IconPart, stroke: Float): ImageVector.Builder {
    val ink = SolidColor(Color.Black)
    val extra = stroke - DRAWN_STROKE
    return addPath(
        pathData = addPathNodes(part.data),
        pathFillType = if (part.evenOdd) PathFillType.EvenOdd else PathFillType.NonZero,
        fill = ink.takeIf { part.line == null },
        stroke = ink.takeIf { part.line != null || extra > 0f },
        strokeLineWidth = part.line?.let { it * stroke / DRAWN_STROKE } ?: extra,
        strokeLineCap = if (part.roundCap) StrokeCap.Round else StrokeCap.Butt,
        strokeLineJoin = if (part.roundJoin || part.line == null) StrokeJoin.Round else StrokeJoin.Miter,
        strokeLineMiter = 4f,
    )
}

internal fun linear(name: String, vararg parts: IconPart, mirrored: Boolean = false) = AppIcon(name, linear = true, mirrored, scale = 1f, parts.asList())

/* `scale` is for a drawing that fills its grid more than the others do. */
internal fun bold(name: String, vararg parts: IconPart, mirrored: Boolean = false, scale: Float = 1f) =
    AppIcon(name, linear = false, mirrored, scale, parts.asList())

internal fun line(data: String, thin: Boolean = false, roundCap: Boolean = false, roundJoin: Boolean = false) =
    IconPart(data, if (thin) THIN_STROKE else DRAWN_STROKE, roundCap, roundJoin, evenOdd = false)

internal fun fill(data: String, evenOdd: Boolean = false) = IconPart(data, line = null, roundCap = false, roundJoin = false, evenOdd = evenOdd)
