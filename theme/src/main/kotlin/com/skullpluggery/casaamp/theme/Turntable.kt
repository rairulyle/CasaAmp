/*
 * Contains code adapted from Mochy Music (https://github.com/realidkroo/Mochy-Music), commit
 * 7d1e6b389e4b89066a95dec6e2b887aba79a8320 (the same in 7fdce1d79c68f3be92aa0673cb66480d93a27218), file
 * app/src/main/kotlin/com/mochyy/mochymusic/ui/player/customize/TurntableArt.kt (drawArmBase: the soft shadow
 * of widening, fading copies, the diagonal body gradient and the edge that catches the light; and hash, the noise
 * function here named grain), file app/src/main/kotlin/com/mochyy/mochymusic/ui/player/customize/DiscCover.kt
 * (discGeometryFor: a record larger than its box, its centre left of the middle, running off the edges), licensed under
 * the GNU General Public License, version 3. Changed for CasaAmp: used for the plinth and its brushed grain, drawn in the
 * theme's colours, fitted into the room each window gives it, and baked into an image.
 */
package com.skullpluggery.casaamp.theme

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.round
import com.skullpluggery.casaamp.core.playback.ArmPlace
import com.skullpluggery.casaamp.core.theme.Themes
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

/* The turntable seen from above, in fractions of the height its arm takes at rest, from the counterweight to the cartridge. */
internal val spindle = Offset(0.16f, 0.49f)

internal const val PLATTER_RADIUS = 0.63f
internal const val RECORD_RADIUS = 0.6f
internal const val SPINDLE_RADIUS = 0.014f
private const val STROBE_DOTS = 180

/* The platter's own shadow, over its radius, and how far down it falls. */
private const val PLATTER_SHADOW = 1.07f
private const val PLATTER_SHADOW_SHIFT = 0.03f

/* The plinth ends as far past the platter as the platter's shadow falls, and at the right past the arm's base. */
private const val PAST_PLATTER = PLATTER_RADIUS * (PLATTER_SHADOW + PLATTER_SHADOW_SHIFT)
internal val plinthShape = Rect(spindle.x - PAST_PLATTER, spindle.y - PAST_PLATTER, 8f / 9f, spindle.y + PAST_PLATTER)
private const val PLINTH_CORNER = 0.03f
private const val PLINTH_SHADOW_STEPS = 8
private const val PLINTH_SHADOW_GROW = 0.003f
private const val PLINTH_SHADOW_ALPHA = 0.06f
private val plinthShadowShift = Offset(0.003f, 0.008f)

/* How much of the plinth is drawn past the window's edge, for a turntable that is drawn smaller on its way to its size. */
private const val SPARE_PAST_WINDOW = 0.1f

private const val GRAIN_ROW_HEIGHT = 0.003f

internal val metalLit = Color(0xFFD6D8DB)
internal val metalMid = Color(0xFF8B8E93)
internal val metalShade = Color(0xFF55585C)

@Immutable
internal class TurntableLook(colors: CasaColors) {
    private val light = colors.text.copy(alpha = 1f)
    val plinth = mix(colors.surface, light, 0.05f)
    val plinthLit = mix(colors.surface, light, 0.11f)
    val plinthShade = mix(colors.surface, colors.shade, 0.5f)
    val edge = light
    val shadow = colors.shade
    val platter = mix(colors.surfaceFocused, colors.shade, 0.35f)
    val platterLit = mix(colors.surfaceFocused, light, 0.3f)
    val stripe = colors.accent
}

/* The one side of the window over which a turntable may run off. */
enum class RunsOff { TOP, START }

/* How the turntable stands in an area that begins at the window's edge on the side where it runs off. Its plinth and all that
   is on it end inside the area on every other side, `start` to `bottom` away from it. On the side where it runs off, that is
   what the arm stays clear of (at the top), or the label with its lettering (at the start): these are always whole. */
@Immutable
data class TurntableFit(
    val runsOff: RunsOff,
    val start: Dp = 0.dp,
    val top: Dp = 0.dp,
    val end: Dp = 0.dp,
    val bottom: Dp = 0.dp,
)

/* Where the turntable stands in its area, in the area's pixels. */
class TurntablePlace internal constructor(internal val corner: Offset, internal val height: Float, runsOff: RunsOff) {
    val label: Rect get() = circle(LABEL_RADIUS * RECORD_RADIUS)
    val record: Rect get() = circle(RECORD_RADIUS)
    val platter: Rect get() = circle(PLATTER_RADIUS)

    /* The arm wherever it is, its base, its rest and its lever. */
    val arm: Rect get() = onArea(armReach)

    /* Longer than it has to be where it runs off: no end of it shows there. */
    val plinth: Rect = onArea(plinthShape).let {
        when (runsOff) {
            RunsOff.TOP -> it.copy(top = minOf(it.top, 0f) - SPARE_PAST_WINDOW * height)
            RunsOff.START -> it.copy(left = minOf(it.left, 0f) - SPARE_PAST_WINDOW * height)
        }
    }

    private fun circle(radius: Float) = Rect(corner + spindle * height, radius * height)

    private fun onArea(part: Rect) = Rect(corner + part.topLeft * height, part.size * height)
}

/* The label with the lettering around it, from the spindle. */
internal const val RING_ROOM = (LETTERING_OUTER + 0.02f) * RECORD_RADIUS

fun TurntableFit.placeIn(area: Size, density: Density): TurntablePlace {
    val clear = with(density) { Rect(start.toPx(), top.toPx(), area.width - end.toPx(), area.height - bottom.toPx()) }
    return when (runsOff) {
        RunsOff.TOP -> {
            val height = minOf(clear.width / plinthShape.width, clear.height / (plinthShape.bottom - armReach.top)).coerceAtLeast(0f)
            TurntablePlace(Offset(clear.center.x - plinthShape.center.x * height, clear.top - armReach.top * height), height, runsOff)
        }
        RunsOff.START -> {
            val height = minOf(clear.width / (plinthShape.right - spindle.x + RING_ROOM), clear.height / plinthShape.height).coerceAtLeast(0f)
            TurntablePlace(Offset(clear.right - plinthShape.right * height, clear.center.y - plinthShape.center.y * height), height, runsOff)
        }
    }
}

/* How high an area of this width is that a turntable which runs off at the top fills. */
fun TurntableFit.heightFor(width: Dp): Dp = top + bottom + (width - start - end) * ((plinthShape.bottom - armReach.top) / plinthShape.width)

/* While the area's height changes, `drawnHeight` is the height it is drawn for on the way, in pixels. */
@Composable
internal fun Turntable(
    artUrl: String?,
    names: List<String>,
    playing: Boolean,
    arm: ArmPlace,
    progress: () -> Float,
    fit: TurntableFit,
    modifier: Modifier = Modifier,
    drawnHeight: (() -> Float)? = null,
) = BoxWithConstraints(modifier) {
    val density = LocalDensity.current
    val area = Size(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat())
    val place = remember(area, fit, density) { fit.placeIn(area, density) }
    val colors = CasaTheme.colors
    val look = remember(colors) { TurntableLook(colors) }
    val body = remember(place) { place.plinth.translate(-place.corner) }
    val region = remember(body) { { size: Size -> body.inflate(PLINTH_SHADOW_STEPS * PLINTH_SHADOW_GROW * size.height).let { it.copy(right = it.right + plinthShadowShift.x * size.height, bottom = it.bottom + plinthShadowShift.y * size.height) } } }
    val moved = if (drawnHeight == null) Modifier else Modifier.graphicsLayer {
        val from = fit.placeIn(area.copy(height = drawnHeight()), density)
        val scale = if (place.height > 0f) from.height / place.height else 1f
        transformOrigin = TransformOrigin(0f, 0f)
        scaleX = scale
        scaleY = scale
        translationX = from.corner.x - place.corner.x
        translationY = from.corner.y - place.corner.y
    }
    Box(modifier = Modifier.at(place).then(moved)) {
        Box(modifier = Modifier.fillMaxSize().baked(key = look, region = region) { drawTurntable(look, body) })
        VinylRecord(artUrl = artUrl, names = names, spinning = LocalEffects.current.turnsRecord(playing), modifier = Modifier.atCircle(spindle, RECORD_RADIUS))
        Box(modifier = Modifier.atCircle(spindle, SPINDLE_RADIUS).drawBehind { drawSpindle() })
        Tonearm(arm = arm, progress = progress, look = look)
    }
}

/* The box whose fractions everything on the turntable is measured in. What is drawn reaches out of it. */
private fun Modifier.at(place: TurntablePlace) = layout { measurable, constraints ->
    val side = place.height.roundToInt()
    val placeable = measurable.measure(Constraints.fixed(side, side))
    layout(constraints.maxWidth, constraints.maxHeight) { placeable.place(place.corner.round()) }
}

/* Sizes and places the content as the circle at `centre` with `radius`, in fractions of the turntable's height. */
private fun Modifier.atCircle(centre: Offset, radius: Float) = layout { measurable, constraints ->
    val height = constraints.maxHeight
    val side = (2 * radius * height).roundToInt()
    val placeable = measurable.measure(Constraints.fixed(side, side))
    layout(constraints.maxWidth, height) {
        placeable.place(IntOffset((centre.x * height - side / 2f).roundToInt(), (centre.y * height - side / 2f).roundToInt()))
    }
}

private fun DrawScope.drawTurntable(look: TurntableLook, body: Rect) {
    drawPlinth(look, body)
    drawArmMount(look)
    drawPlatter(look)
    drawVinyl(spindle * size.height, RECORD_RADIUS * size.height)
}

private fun DrawScope.drawPlinth(look: TurntableLook, body: Rect) {
    val h = size.height
    val corner = PLINTH_CORNER * h
    (1..PLINTH_SHADOW_STEPS).forEach { step ->
        val grow = PLINTH_SHADOW_GROW * h * step
        val shadow = body.inflate(grow).translate(plinthShadowShift * h)
        drawRoundRect(look.shadow.copy(alpha = PLINTH_SHADOW_ALPHA), shadow.topLeft, shadow.size, CornerRadius(corner + grow))
    }
    drawRoundRect(
        brush = Brush.linearGradient(listOf(look.plinthLit, look.plinth, look.plinthShade), start = body.topLeft, end = body.bottomRight),
        topLeft = body.topLeft,
        size = body.size,
        cornerRadius = CornerRadius(corner),
    )
    clipPath(Path().apply { addRoundRect(RoundRect(body, CornerRadius(corner))) }) { drawGrain(body) }
    val hair = max(1f, h * 0.0024f)
    drawRoundRect(
        brush = Brush.linearGradient(listOf(look.edge.copy(alpha = 0.22f), look.edge.copy(alpha = 0.08f)), start = body.topLeft, end = body.bottomRight),
        topLeft = body.topLeft + Offset(hair / 2, hair / 2),
        size = Size(body.width - hair, body.height - hair),
        cornerRadius = CornerRadius(corner - hair / 2),
        style = Stroke(hair),
    )
}

private fun DrawScope.drawGrain(body: Rect) {
    val row = max(2f, size.height * GRAIN_ROW_HEIGHT)
    (0..(body.height / row).toInt()).forEach { i ->
        val shade = grain(i)
        val color = if (shade > 0.5f) Color.White.copy(alpha = (shade - 0.5f) * 0.05f) else Color.Black.copy(alpha = (0.5f - shade) * 0.12f)
        val y = body.top + i * row + row / 2
        drawLine(color, Offset(body.left, y), Offset(body.right, y), strokeWidth = row)
    }
}

internal fun grain(i: Int): Float {
    val s = sin(i * 12.9898f + 78.233f) * 43758.547f
    return s - floor(s)
}

private fun DrawScope.drawPlatter(look: TurntableLook) {
    val h = size.height
    val c = spindle * h
    val r = PLATTER_RADIUS * h
    drawCircle(
        brush = Brush.radialGradient(0.9f to look.shadow.copy(alpha = 0.6f), 1f to Color.Transparent, center = c + Offset(0f, r * PLATTER_SHADOW_SHIFT), radius = r * PLATTER_SHADOW),
        radius = r * PLATTER_SHADOW,
        center = c + Offset(0f, r * PLATTER_SHADOW_SHIFT),
    )
    drawCircle(Brush.linearGradient(listOf(look.platterLit, look.platter), start = c - Offset(r, r), end = c + Offset(r, r)), r, c)
    val hair = max(1f, h * 0.0014f)
    val dot = max(1f, r * 0.007f)
    val dotsAt = r * (1f + RECORD_RADIUS / PLATTER_RADIUS) / 2
    (0 until STROBE_DOTS).forEach { i ->
        val a = 2 * PI.toFloat() * i / STROBE_DOTS
        drawCircle(look.shadow.copy(alpha = 0.55f), dot, c + Offset(cos(a), sin(a)) * dotsAt)
    }
    drawCircle(look.edge.copy(alpha = 0.18f), r - hair, c, style = Stroke(hair))
    drawCircle(look.shadow.copy(alpha = 0.7f), r, c, style = Stroke(hair))
}

private fun DrawScope.drawSpindle() {
    val r = size.minDimension / 2
    drawCircle(Color.Black.copy(alpha = 0.45f), r * 1.25f, center + Offset(r * 0.15f, r * 0.3f))
    drawCircle(Brush.radialGradient(listOf(metalLit, metalMid, metalShade), center = center - Offset(r * 0.35f, r * 0.35f), radius = r * 1.3f), r, center)
}

private val previewNames = listOf("Paper Moons", "Hollin Vey")

@Composable
private fun TurntablePreview(cover: PreviewCover, playing: Boolean, fit: TurntableFit, modifier: Modifier) = CasaThemePreview(Themes.dynamic, cover) {
    ThemedBackdrop()
    Turntable(cover.previewUrl, previewNames, playing, if (playing) ArmPlace.ON_RECORD else ArmPlace.AT_REST, progress = { 0.3f }, fit = fit, modifier = modifier)
}

private val beside = TurntableFit(RunsOff.START, top = 12.dp, bottom = 12.dp)

@Preview(device = "id:tv_1080p")
@Composable
private fun VinylTurntablePlayingPreview(@PreviewParameter(PreviewCovers::class) cover: PreviewCover) =
    TurntablePreview(cover, playing = true, beside, Modifier.fillMaxHeight().fillMaxWidth(0.5f))

@Preview(device = "id:tv_1080p")
@Composable
private fun VinylTurntablePausedPreview(@PreviewParameter(PreviewCovers::class) cover: PreviewCover) =
    TurntablePreview(cover, playing = false, beside, Modifier.fillMaxHeight().fillMaxWidth(0.5f))

@Preview(device = "id:pixel_9")
@Composable
private fun VinylTurntableAboveTheTextPreview(@PreviewParameter(PreviewCovers::class) cover: PreviewCover) =
    TurntablePreview(cover, playing = true, TurntableFit(RunsOff.TOP, start = 12.dp, top = 32.dp, end = 12.dp), Modifier.fillMaxWidth().aspectRatio(1.1f))
