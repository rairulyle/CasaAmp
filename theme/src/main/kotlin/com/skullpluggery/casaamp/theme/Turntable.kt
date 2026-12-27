/*
 * Contains code adapted from Mochy Music (https://github.com/realidkroo/Mochy-Music), commit
 * 7d1e6b389e4b89066a95dec6e2b887aba79a8320, file
 * app/src/main/kotlin/com/mochyy/mochymusic/ui/player/customize/TurntableArt.kt (drawArmBase: the soft shadow
 * of widening, fading copies, the diagonal body gradient and the edge that catches the light; and hash, the noise
 * function here named grain) and file app/src/main/kotlin/com/mochyy/mochymusic/ui/player/customize/DiscCover.kt
 * (discGeometryFor: a record larger than its box, its centre left of the middle, running off the edges), licensed
 * under the GNU General Public License, version 3. Changed for CasaAmp: used for the plinth and its brushed grain,
 * drawn in the theme's colours, laid out for the left half of a landscape TV screen and baked into one image.
 */
package com.skullpluggery.casaamp.theme

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.layout.layout
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.round
import androidx.compose.ui.unit.toOffset
import androidx.compose.ui.unit.toSize
import com.skullpluggery.casaamp.core.theme.Themes
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/* The turntable seen from above and close by, in fractions of its height, which is the screen's: the plinth fills the
   left half of a 16:9 screen, the record runs off it on three sides, and the plinth's shadow falls a little past the
   middle. */
const val TURNTABLE_ASPECT = 0.915f
internal const val PLINTH_RIGHT = 8f / 9f
private const val PLINTH_SHADOW_STEPS = 5
private const val PLINTH_SHADOW_GROW = 0.004f
private const val PLINTH_SHADOW_SHIFT = 0.004f
internal const val PLINTH_SHADOW_RIGHT = PLINTH_RIGHT + PLINTH_SHADOW_SHIFT + PLINTH_SHADOW_STEPS * PLINTH_SHADOW_GROW

internal val platterCentre = Offset(0.16f, 0.49f)
internal const val PLATTER_RADIUS = 0.63f
internal const val RECORD_RADIUS = 0.6f
internal const val SPINDLE_RADIUS = 0.014f
private const val STROBE_DOTS = 180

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

@Composable
internal fun Turntable(artUrl: String?, names: List<String>, playing: Boolean, progress: () -> Float, modifier: Modifier = Modifier) {
    Deck(artUrl, names, playing, progress, ::plinthAlone, modifier.aspectRatio(TURNTABLE_ASPECT, matchHeightConstraintsFirst = true).clipToBounds())
}

/* The same turntable in an area of any shape, filled from edge to edge: as large as fits with the arm whole, at the area's
   right, on a plinth that reaches on to the other edges. Only the plinth's shadow falls outside, to the right. */
@Composable
internal fun FillingTurntable(artUrl: String?, names: List<String>, playing: Boolean, progress: () -> Float, modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier = modifier.clipToHeight()) {
        val area = IntSize(constraints.maxWidth, constraints.maxHeight)
        val place = remember(area) { deckPlaceIn(area) }
        val plinth = remember(place) { { _: Size -> Rect(Offset(-place.left, -place.top), area.toSize()) } }
        Deck(artUrl, names, playing, progress, plinth, Modifier.at(place))
    }
}

/* The turntable's own box, in pixels of the area it stands in. */
internal fun deckPlaceIn(area: IntSize): Rect {
    val height = min(area.height.toFloat(), area.width / PLINTH_RIGHT)
    return Rect(Offset(area.width - PLINTH_RIGHT * height, (area.height - height) / 2).round().toOffset(), Size(height * TURNTABLE_ASPECT, height))
}

private fun Modifier.at(place: Rect) = layout { measurable, constraints ->
    val placeable = measurable.measure(Constraints.fixed(place.width.roundToInt(), place.height.roundToInt()))
    layout(constraints.maxWidth, constraints.maxHeight) { placeable.place(place.topLeft.round()) }
}

private fun Modifier.clipToHeight() = drawWithContent {
    clipRect(right = size.width + size.height * (TURNTABLE_ASPECT - PLINTH_RIGHT)) { this@drawWithContent.drawContent() }
}

private fun plinthAlone(deck: Size) = Rect(Offset.Zero, Size(PLINTH_RIGHT * deck.height, deck.height))

@Composable
private fun Deck(artUrl: String?, names: List<String>, playing: Boolean, progress: () -> Float, plinth: (Size) -> Rect, modifier: Modifier) {
    val colors = CasaTheme.colors
    val look = remember(colors) { TurntableLook(colors) }
    val region = remember(plinth) { { deck: Size -> plinth(deck).copy(right = deck.width) } }
    Box(modifier = modifier) {
        Box(modifier = Modifier.fillMaxSize().baked(key = look, region = region) { drawTurntableBase(look, plinth(size)) })
        VinylRecord(artUrl = artUrl, names = names, spinning = LocalEffects.current.turnsRecord(playing), modifier = Modifier.atCircle(platterCentre, RECORD_RADIUS))
        Box(modifier = Modifier.atCircle(platterCentre, SPINDLE_RADIUS).drawBehind { drawSpindle() })
        Tonearm(playing = playing, progress = progress, look = look)
    }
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

private fun DrawScope.drawTurntableBase(look: TurntableLook, plinth: Rect) {
    drawPlinth(look, plinth)
    drawArmMount(look)
    drawPlatter(look)
    drawVinyl(platterCentre * size.height, RECORD_RADIUS * size.height)
}

private fun DrawScope.drawPlinth(look: TurntableLook, body: Rect) {
    val h = size.height
    (1..PLINTH_SHADOW_STEPS).forEach { step ->
        drawRect(look.shadow.copy(alpha = 0.09f), topLeft = body.topLeft, size = Size(body.width + (PLINTH_SHADOW_SHIFT + PLINTH_SHADOW_GROW * step) * h, body.height))
    }
    drawRect(Brush.linearGradient(listOf(look.plinthLit, look.plinth, look.plinthShade), start = body.topLeft, end = body.bottomRight), topLeft = body.topLeft, size = body.size)
    drawGrain(body)
    val hair = max(1f, h * 0.0016f)
    drawLine(
        brush = Brush.verticalGradient(listOf(look.edge.copy(alpha = 0.2f), look.edge.copy(alpha = 0.05f)), startY = body.top, endY = body.bottom),
        start = Offset(body.right - hair / 2, body.top),
        end = Offset(body.right - hair / 2, body.bottom),
        strokeWidth = hair,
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
    val c = platterCentre * h
    val r = PLATTER_RADIUS * h
    drawCircle(
        brush = Brush.radialGradient(0.9f to look.shadow.copy(alpha = 0.6f), 1f to Color.Transparent, center = c + Offset(0f, r * 0.03f), radius = r * 1.07f),
        radius = r * 1.07f,
        center = c + Offset(0f, r * 0.03f),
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

@Preview(device = "id:tv_1080p")
@Composable
private fun VinylTurntablePlayingPreview(@PreviewParameter(PreviewCovers::class) cover: PreviewCover) = CasaThemePreview(Themes.dynamic, cover) {
    ThemedBackdrop()
    Turntable(artUrl = cover.previewUrl, names = previewNames, playing = true, progress = { 0.3f }, modifier = Modifier.fillMaxHeight())
}

@Preview(device = "id:tv_1080p")
@Composable
private fun VinylTurntablePausedPreview(@PreviewParameter(PreviewCovers::class) cover: PreviewCover) = CasaThemePreview(Themes.dynamic, cover) {
    ThemedBackdrop()
    Turntable(artUrl = cover.previewUrl, names = previewNames, playing = false, progress = { 0.3f }, modifier = Modifier.fillMaxHeight())
}
