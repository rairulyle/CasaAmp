/*
 * Contains code adapted from Mochy Music (https://github.com/realidkroo/Mochy-Music), commit
 * 7d1e6b389e4b89066a95dec6e2b887aba79a8320, file
 * app/src/main/kotlin/com/mochyy/mochymusic/ui/player/customize/TurntableArt.kt (drawArmBase: the soft shadow
 * of widening, fading copies, the diagonal body gradient and the edge that catches the light), licensed under
 * the GNU General Public License, version 3. Changed for CasaAmp: used for the plinth, drawn in the theme's
 * colours, laid out for a landscape TV screen and baked into one image.
 */
package com.skullpluggery.casaamp.theme

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.layout.layout
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.skullpluggery.casaamp.core.theme.Themes
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

/* The turntable seen from above, in fractions of its height. The plinth leaves room right and below for its shadow. */
internal const val TURNTABLE_ASPECT = 1.24f
internal val plinthBounds = Rect(left = 0.02f, top = 0.012f, right = TURNTABLE_ASPECT - 0.03f, bottom = 0.965f)
private const val PLINTH_CORNER = 0.045f
private const val PLINTH_SHADOW_STEPS = 5
private const val PLINTH_SHADOW_GROW = 0.004f
private val plinthShadowOffset = Offset(0.004f, 0.01f)
internal val plinthShadowBounds = plinthBounds.translate(plinthShadowOffset).inflate(PLINTH_SHADOW_STEPS * PLINTH_SHADOW_GROW)

internal val platterCentre = Offset(0.47f, 0.485f)
internal const val PLATTER_RADIUS = 0.425f
internal const val RECORD_RADIUS = 0.405f
internal const val SPINDLE_RADIUS = 0.011f
private const val STROBE_DOTS = 120

internal val knobCentre = Offset(1.115f, 0.86f)
internal const val KNOB_RADIUS = 0.042f
internal val pilotCentre = Offset(1.115f, 0.755f)
internal const val PILOT_RADIUS = 0.009f

private const val GRAIN_ROW_HEIGHT = 0.003f

/* Metal of the spindle and the knob: it is metal in every theme. */
internal val metalLit = Color(0xFFD6D8DB)
internal val metalMid = Color(0xFF8B8E93)
internal val metalShade = Color(0xFF55585C)

/* The turntable's colours, from the theme's surfaces, so it belongs to every theme. */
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
    val pilot = colors.accent
}

@Composable
internal fun Turntable(artUrl: String?, playing: Boolean, progress: () -> Float, modifier: Modifier = Modifier) {
    val colors = CasaTheme.colors
    val look = remember(colors) { TurntableLook(colors) }
    Box(modifier = modifier.aspectRatio(TURNTABLE_ASPECT, matchHeightConstraintsFirst = true)) {
        Box(modifier = Modifier.fillMaxSize().baked { drawTurntableBase(look) })
        VinylRecord(artUrl = artUrl, spinning = playing, modifier = Modifier.atCircle(platterCentre, RECORD_RADIUS))
        Box(modifier = Modifier.atCircle(platterCentre, SPINDLE_RADIUS).drawBehind { drawSpindle() })
        Tonearm(playing = playing, progress = progress, look = look)
    }
}

/* Draws once into an image of `region` (the whole size unless given), redrawn only when the size or the drawing
   changes, so a frame draws one image however much went into it. The drawing sees the whole size, as unbaked. */
internal fun Modifier.baked(alpha: Float = 1f, region: (Size) -> Rect = { Rect(Offset.Zero, it) }, draw: DrawScope.() -> Unit) =
    drawWithCache {
        val area = region(size)
        val width = area.width.roundToInt()
        val height = area.height.roundToInt()
        if (width <= 0 || height <= 0) return@drawWithCache onDrawBehind {}
        val image = ImageBitmap(width, height)
        CanvasDrawScope().draw(this, layoutDirection, Canvas(image), size) {
            translate(-area.left, -area.top) { draw() }
        }
        onDrawBehind { drawImage(image, topLeft = area.topLeft, alpha = alpha) }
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

internal fun Rect.inHeights(height: Float) = Rect(left * height, top * height, right * height, bottom * height)

private fun DrawScope.drawTurntableBase(look: TurntableLook) {
    drawPlinth(look)
    drawPlatter(look)
    drawControls(look)
    drawArmMount(look)
}

private fun DrawScope.drawPlinth(look: TurntableLook) {
    val h = size.height
    val body = plinthBounds.inHeights(h)
    val corner = PLINTH_CORNER * h
    val shift = plinthShadowOffset * h
    (1..PLINTH_SHADOW_STEPS).forEach { step ->
        val grow = PLINTH_SHADOW_GROW * h * step
        drawRoundRect(
            color = look.shadow.copy(alpha = 0.09f),
            topLeft = body.topLeft + shift - Offset(grow, grow),
            size = Size(body.width + grow * 2, body.height + grow * 2),
            cornerRadius = CornerRadius(corner + grow),
        )
    }
    drawRoundRect(
        brush = Brush.linearGradient(listOf(look.plinthLit, look.plinth, look.plinthShade), start = body.topLeft, end = body.bottomRight),
        topLeft = body.topLeft,
        size = body.size,
        cornerRadius = CornerRadius(corner),
    )
    drawGrain(body, corner)
    val hair = max(1f, h * 0.0016f)
    drawRoundRect(
        brush = Brush.linearGradient(
            listOf(look.edge.copy(alpha = 0.14f), look.edge.copy(alpha = 0.03f), Color.Transparent),
            start = body.topLeft,
            end = Offset(body.right, body.top + body.height * 0.6f),
        ),
        topLeft = body.topLeft + Offset(hair / 2, hair / 2),
        size = Size(body.width - hair, body.height - hair),
        cornerRadius = CornerRadius(corner),
        style = Stroke(hair),
    )
}

/* A faint brushed finish: rows a little lighter or darker than the body, fixed by their index. */
private fun DrawScope.drawGrain(body: Rect, corner: Float) {
    val row = max(2f, size.height * GRAIN_ROW_HEIGHT)
    val outline = Path().apply { addRoundRect(RoundRect(body, CornerRadius(corner))) }
    clipPath(outline) {
        (0..(body.height / row).toInt()).forEach { i ->
            val shade = grain(i)
            val color = if (shade > 0.5f) Color.White.copy(alpha = (shade - 0.5f) * 0.05f) else Color.Black.copy(alpha = (0.5f - shade) * 0.12f)
            val y = body.top + i * row + row / 2
            drawLine(color, Offset(body.left, y), Offset(body.right, y), strokeWidth = row)
        }
    }
}

private fun grain(i: Int): Float {
    val s = sin(i * 12.9898f + 78.233f) * 43758.547f
    return s - floor(s)
}

private fun DrawScope.drawPlatter(look: TurntableLook) {
    val h = size.height
    val c = platterCentre * h
    val r = PLATTER_RADIUS * h
    drawCircle(
        brush = Brush.radialGradient(0.9f to look.shadow.copy(alpha = 0.6f), 1f to Color.Transparent, center = c + Offset(0f, r * 0.03f), radius = r * 1.07f),
        radius = r * 1.07f,
        center = c + Offset(0f, r * 0.03f),
    )
    drawCircle(Brush.linearGradient(listOf(look.platterLit, look.platter), start = c - Offset(r, r), end = c + Offset(r, r)), r, c)
    val hair = max(1f, h * 0.0014f)
    val dot = max(1f, r * 0.009f)
    val dotsAt = r * (1f + RECORD_RADIUS / PLATTER_RADIUS) / 2
    (0 until STROBE_DOTS).forEach { i ->
        val a = 2 * PI.toFloat() * i / STROBE_DOTS
        drawCircle(look.shadow.copy(alpha = 0.55f), dot, c + Offset(cos(a), sin(a)) * dotsAt)
    }
    drawCircle(look.edge.copy(alpha = 0.18f), r - hair, c, style = Stroke(hair))
    drawCircle(look.shadow.copy(alpha = 0.7f), r, c, style = Stroke(hair))
    drawCircle(look.shadow, RECORD_RADIUS * h, c)
}

private fun DrawScope.drawControls(look: TurntableLook) {
    val h = size.height
    val knob = knobCentre * h
    val r = KNOB_RADIUS * h
    drawCircle(look.shadow.copy(alpha = 0.5f), r * 1.08f, knob + Offset(r * 0.08f, r * 0.16f))
    drawCircle(Brush.linearGradient(listOf(metalLit, metalMid, metalShade), start = knob - Offset(r, r), end = knob + Offset(r, r)), r, knob)
    drawCircle(Brush.linearGradient(listOf(metalShade, metalLit), start = knob - Offset(r, r), end = knob + Offset(r, r)), r * 0.78f, knob)
    drawLine(look.shadow, knob - Offset(0f, r * 0.7f), knob - Offset(0f, r * 0.25f), strokeWidth = max(1.5f, r * 0.1f), cap = StrokeCap.Round)
    val pilot = pilotCentre * h
    val p = PILOT_RADIUS * h
    drawCircle(look.pilot.copy(alpha = 0.35f), p * 2.2f, pilot)
    drawCircle(look.pilot, p, pilot)
    drawCircle(Color.White.copy(alpha = 0.5f), p * 0.4f, pilot - Offset(p * 0.3f, p * 0.3f))
}

private fun DrawScope.drawSpindle() {
    val r = size.minDimension / 2
    drawCircle(Color.Black.copy(alpha = 0.45f), r * 1.25f, center + Offset(r * 0.15f, r * 0.3f))
    drawCircle(Brush.radialGradient(listOf(metalLit, metalMid, metalShade), center = center - Offset(r * 0.35f, r * 0.35f), radius = r * 1.3f), r, center)
}

@Preview(device = "id:tv_1080p")
@Composable
private fun VinylTurntablePlayingPreview(@PreviewParameter(PreviewCovers::class) cover: PreviewCover) = CasaThemePreview(Themes.vinyl, cover) {
    ThemedBackdrop(browsing = false)
    Turntable(artUrl = cover.previewUrl, playing = true, progress = { 0.3f }, modifier = Modifier.height(840.dp))
}

@Preview(device = "id:tv_1080p")
@Composable
private fun VinylTurntablePausedPreview(@PreviewParameter(PreviewCovers::class) cover: PreviewCover) = CasaThemePreview(Themes.vinyl, cover) {
    ThemedBackdrop(browsing = false)
    Turntable(artUrl = cover.previewUrl, playing = false, progress = { 0.3f }, modifier = Modifier.height(840.dp))
}

@Preview(device = "id:tv_1080p")
@Composable
private fun DynamicTurntablePlayingPreview(@PreviewParameter(PreviewCovers::class) cover: PreviewCover) = CasaThemePreview(Themes.dynamic, cover) {
    ThemedBackdrop(browsing = false)
    Turntable(artUrl = cover.previewUrl, playing = true, progress = { 0.3f }, modifier = Modifier.height(840.dp))
}

@Preview(device = "id:tv_1080p")
@Composable
private fun DynamicTurntablePausedPreview(@PreviewParameter(PreviewCovers::class) cover: PreviewCover) = CasaThemePreview(Themes.dynamic, cover) {
    ThemedBackdrop(browsing = false)
    Turntable(artUrl = cover.previewUrl, playing = false, progress = { 0.3f }, modifier = Modifier.height(840.dp))
}
