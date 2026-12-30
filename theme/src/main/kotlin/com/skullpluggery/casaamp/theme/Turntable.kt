/*
 * Contains parts adapted from Mochy Music (https://github.com/realidkroo/Mochy-Music),
 * licensed under the GNU General Public License, version 3. Changed for CasaAmp, 2026.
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
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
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
import androidx.compose.ui.util.lerp
import com.skullpluggery.casaamp.core.image.Placeholder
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

/* Where the plinth's section ends beside the text, right past the arm's base. */
internal const val PLINTH_RIGHT = 8f / 9f

/* Towards the text the plinth, and what of the platter and the record is there, go over into the backdrop: between these,
   from the turntable's left and from its top. */
internal val fadeBeside = PLINTH_RIGHT - 0.1f..PLINTH_RIGHT + 0.07f
internal val fadeAbove = 0.86f..PLATTER_ENDS
private const val PLATTER_ENDS = 1.12f

/* Over the text the plinth goes on for as long as there is room, and is gone where the text begins, at `text`. */
internal fun fadeTo(text: Float): ClosedFloatingPointRange<Float> {
    val length = fadeAbove.endInclusive - fadeAbove.start
    val end = maxOf(text, fadeAbove.endInclusive)
    return (end - length).coerceIn(fadeAbove.start, fadeAbove.endInclusive)..end
}
private const val FADE_STOPS = 16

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

/* How the turntable fills a section, one with the text under it or at its end. What the arm stays clear of at the section's
   edges is `top` to `bottom`. Text that stands on the section itself begins at `text`. One that may be `larger` than what fills
   the section's width goes on past its left edge. */
@Immutable
data class TurntableFit(val textBelow: Boolean, val top: Dp = 0.dp, val end: Dp = 0.dp, val bottom: Dp = 0.dp, val text: Dp = 0.dp, val larger: Float = 1f)

/* Where the turntable stands in its section, in the section's pixels. */
@Immutable
class TurntablePlace internal constructor(internal val corner: Offset, internal val height: Float) {
    val label: Rect get() = circle(LABEL_RADIUS * RECORD_RADIUS)
    val record: Rect get() = circle(RECORD_RADIUS)

    /* The arm wherever it is, its base, its rest and its lever. */
    val arm: Rect get() = Rect(corner + armReach.topLeft * height, armReach.size * height)

    private fun circle(radius: Float) = Rect(corner + spindle * height, radius * height)
}

/* On the way from one place to another, still as one object. */
fun lerp(from: TurntablePlace, to: TurntablePlace, t: Float): TurntablePlace =
    TurntablePlace(lerp(from.corner, to.corner, t), lerp(from.height, to.height, t))

/* As large as leaves the arm whole: with the section's width from the platter's cut to the arm, or, in a low section, with
   its height for the arm. The record is larger than either and runs off, away from the arm. A section higher than that has
   the turntable at its top over the text, and in its middle beside it; in a much wider one the spindle is in the middle. */
fun TurntableFit.placeIn(area: Size, density: Density): TurntablePlace = with(density) {
    val right = area.width - end.toPx()
    val room = area.height - top.toPx() - bottom.toPx()
    val height = minOf(right / PLINTH_RIGHT * larger, room).coerceAtLeast(0f)
    TurntablePlace(Offset(minOf(right - PLINTH_RIGHT * height, area.width / 2 - spindle.x * height), top.toPx() + if (textBelow) 0f else (room - height) / 2), height)
}

/* How far down the arm reaches, in parts of the turntable's height: what stands lower is clear of it wherever it is. */
val ArmEnds: Float get() = armReach.bottom

/* The least height in which a section of this width has the largest turntable. */
fun TurntableFit.heightFor(width: Dp): Dp = top + bottom + (width - end) / PLINTH_RIGHT

/* The least width in which a section of this height has the largest turntable. */
fun TurntableFit.widthFor(height: Dp): Dp = end + (height - top - bottom) * PLINTH_RIGHT

/* It is laid out and drawn into its images once, as `fit` says. While it has another size, `drawn` is its place then, one
   between those of `reaches`, and only its layer changes. With a `drag` the arm can be taken and laid on another place in
   the track. The record's label is empty, without the spindle through it, while `labelShows` says so, for a cover on its way
   there, and `turned` tells how far the record has turned. `missing` stands on the label of a track without artwork; without
   a track it is null. */
@Composable
fun Turntable(
    artUrl: String?,
    names: List<String>,
    playing: Boolean,
    arm: ArmPlace,
    progress: () -> Float,
    fit: TurntableFit,
    modifier: Modifier = Modifier,
    drawn: (() -> TurntablePlace)? = null,
    reaches: List<TurntablePlace> = emptyList(),
    drag: ArmDrag? = null,
    turned: MutableFloatState = remember { mutableFloatStateOf(0f) },
    labelShows: () -> Boolean = { true },
    missing: Placeholder? = null,
) = BoxWithConstraints(modifier) {
    val density = LocalDensity.current
    val area = Size(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat())
    val place = remember(area, fit, density) { fit.placeIn(area, density) }
    val colors = CasaTheme.colors
    val look = remember(colors) { TurntableLook(colors) }
    val fade = remember(place, fit, density) { if (fit.textBelow) fadeTo((with(density) { fit.text.toPx() } - place.corner.y) / place.height.coerceAtLeast(1f)) else fadeBeside }
    val surface = remember(area, place, fit, fade, reaches) { surfaceOf(area, place, reaches, fit.textBelow, fade) }
    val region = remember(surface) { { _: Size -> surface } }
    val moved = if (drawn == null) Modifier else Modifier.graphicsLayer {
        val from = drawn()
        val scale = if (place.height > 0f) from.height / place.height else 1f
        transformOrigin = TransformOrigin(0f, 0f)
        scaleX = scale
        scaleY = scale
        translationX = from.corner.x - place.corner.x
        translationY = from.corner.y - place.corner.y
    }
    Box(modifier = Modifier.at(place).then(moved)) {
        Box(modifier = Modifier.fillMaxSize().baked(key = look to fade, region = region) { drawTurntable(look, surface, fade, fit.textBelow) })
        VinylRecord(artUrl = artUrl, missing = missing, names = names, spinning = LocalEffects.current.turnsRecord(playing), angle = turned, labelShows = labelShows, modifier = Modifier.atCircle(spindle, RECORD_RADIUS))
        Box(modifier = Modifier.atCircle(spindle, SPINDLE_RADIUS).drawBehind { if (labelShows()) drawSpindle() })
        Tonearm(arm = arm, progress = progress, look = look, drag = drag)
    }
}

/* All that is drawn of the plinth, from the turntable's own corner: the section, wherever in it the turntable is drawn, and
   past its end as far as the fade goes. */
internal fun surfaceOf(area: Size, place: TurntablePlace, reaches: List<TurntablePlace>, textBelow: Boolean, fade: ClosedFloatingPointRange<Float>): Rect {
    val h = place.height
    val sections = (reaches + place).filter { it.height > 0f }.map { from -> Rect(-from.corner / from.height * h, area * (h / from.height)) }.ifEmpty { listOf(Rect(-place.corner, area)) }
    return Rect(
        left = sections.minOf { it.left },
        top = sections.minOf { it.top },
        right = if (textBelow) sections.maxOf { it.right } else fade.endInclusive * h,
        bottom = if (textBelow) fade.endInclusive * h else sections.maxOf { it.bottom },
    )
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

private fun DrawScope.drawTurntable(look: TurntableLook, surface: Rect, fade: ClosedFloatingPointRange<Float>, textBelow: Boolean) {
    val h = size.height
    val canvas = drawContext.canvas
    canvas.saveLayer(surface, Paint())
    drawRect(Brush.linearGradient(listOf(look.plinthLit, look.plinth, look.plinthShade), start = surface.topLeft, end = surface.bottomRight), surface.topLeft, surface.size)
    drawGrain(surface)
    drawPlatter(look)
    drawVinyl(spindle * h, RECORD_RADIUS * h)
    val stops = Array(FADE_STOPS + 1) { i ->
        val t = i / FADE_STOPS.toFloat()
        t to Color.Black.copy(alpha = 1f - t * t * (3 - 2 * t))
    }
    drawRect(
        brush = if (textBelow) Brush.verticalGradient(*stops, startY = fade.start * h, endY = fade.endInclusive * h) else Brush.horizontalGradient(*stops, startX = fade.start * h, endX = fade.endInclusive * h),
        topLeft = surface.topLeft,
        size = surface.size,
        blendMode = BlendMode.DstIn,
    )
    canvas.restore()
    drawArmMount(look)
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

internal fun DrawScope.drawSpindle() {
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

private val beside = TurntableFit(textBelow = false)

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
    TurntablePreview(cover, playing = true, TurntableFit(textBelow = true, top = 32.dp), Modifier.fillMaxWidth().aspectRatio(1.1f))
