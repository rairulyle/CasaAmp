/*
 * Contains code adapted from Mochy Music (https://github.com/realidkroo/Mochy-Music), commit
 * 7d1e6b389e4b89066a95dec6e2b887aba79a8320 (the same in 7fdce1d79c68f3be92aa0673cb66480d93a27218), file
 * app/src/main/kotlin/com/mochyy/mochymusic/ui/player/customize/TurntableArt.kt (drawArmBase: the soft shadow
 * of widening, fading copies, the diagonal body gradient and the edge that catches the light; and hash, the noise
 * function here named grain), file app/src/main/kotlin/com/mochyy/mochymusic/ui/player/customize/DiscCover.kt
 * (discGeometryFor: a record larger than its box, its centre left of the middle, running off the edges; and the
 * shadow it casts on what it lies on), file
 * app/src/main/kotlin/com/mochyy/mochymusic/ui/player/customize/TurntableArm.kt (where the arm's pivot stands beside
 * the record) and file app/src/main/kotlin/com/mochyy/mochymusic/ui/player/customize/DiscCoverStack.kt
 * (turntableStageWidth and turntableLeftOffset: how the turntable is sized and placed in a narrow and in a wide
 * window), licensed under the GNU General Public License, version 3. Changed for CasaAmp: used for the plinth and its
 * brushed grain, drawn in the theme's colours, laid out for the left half of a landscape TV screen, elsewhere sized by
 * the room it is given so that only the record runs off, and to the left, and baked into one image.
 */
package com.skullpluggery.casaamp.theme

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.layout
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.round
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

/* Where the parts that differ between turntables stand, in fractions of the turntable's height; the record and the arm are
   the same size in both. At `restDegrees` (0 = right, 90 = down) the arm hangs clear of the record. */
@Immutable
internal class DeckPlan(val centre: Offset, val pivot: Offset, val restDegrees: Float)

internal val plinthDeck = DeckPlan(centre = Offset(0.16f, 0.49f), pivot = Offset(0.786f, 0.1f), restDegrees = 86f)

/* Without a plinth or a platter, straight on the backdrop: the record's top is the turntable's, and from its centre to the
   arm it is as in Mochy. */
internal val bareDeck = DeckPlan(centre = Offset(0.138f, 0.6f), pivot = Offset(0.764f, 0.107f), restDegrees = 90f)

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
    Deck(artUrl, names, playing, progress, plinthDeck, ::plinthAlone, modifier.aspectRatio(TURNTABLE_ASPECT, matchHeightConstraintsFirst = true).clipToBounds())
}

/* The bare turntable from its record's edge to the slab's, and down to the record's lower edge. */
private val bareLeft = bareDeck.centre.x - RECORD_RADIUS
private val bareRight = bareDeck.pivot.x + 0.1f * ARM_UNIT
internal const val BARE_BOTTOM = 2 * RECORD_RADIUS

/* How wide it is for its height with the record running off as far as it may. */
val BARE_TURNTABLE_ASPECT = bareRight / BARE_BOTTOM
private const val BARE_SHADOW = 1.09f
private const val BARE_SHADOW_SHIFT = 0.035f

/* The turntable straight on the backdrop, in an area of any shape, with nothing around it that ends in a line. It is as
   large as the area is high, the arm and its slab always in sight. The record alone may run off, over the area's left
   edge, where the area is narrow or where the text stands at the right; `centred` it is whole, its spindle in the middle. */
@Composable
internal fun BareTurntable(artUrl: String?, playing: Boolean, progress: () -> Float, centred: Boolean, modifier: Modifier = Modifier) {
    Deck(artUrl, names = emptyList(), playing, progress, bareDeck, plinth = null, modifier.placedBare(centred))
}

/* The box whose fractions the bare turntable is measured in, in pixels of the area. The record reaches out of it. */
internal fun bareDeckPlaceIn(area: IntSize, centred: Boolean): Rect {
    val widest = if (centred) area.width / 2 / max(RECORD_RADIUS, bareRight - bareDeck.centre.x) else area.width / bareRight
    val height = min(area.height / BARE_BOTTOM, widest)
    val besideRight = area.width - bareRight * height
    val inMiddle = (area.width - (bareLeft + bareRight) * height) / 2
    val left = if (centred) area.width / 2f - bareDeck.centre.x * height else min(besideRight, inMiddle)
    return Rect(Offset(left, (area.height - BARE_BOTTOM * height) / 2), Size(height * TURNTABLE_ASPECT, height))
}

/* Where the bare turntable's label is in its area: what moves to or from it starts there. */
fun bareLabelIn(area: IntSize, centred: Boolean): Rect {
    val deck = bareDeckPlaceIn(area, centred)
    return Rect(deck.topLeft + bareDeck.centre * deck.height, LABEL_RADIUS * RECORD_RADIUS * deck.height)
}

private fun Modifier.placedBare(centred: Boolean) = layout { measurable, constraints ->
    val place = bareDeckPlaceIn(IntSize(constraints.maxWidth, constraints.maxHeight), centred)
    val placeable = measurable.measure(Constraints.fixed(place.width.roundToInt(), place.height.roundToInt()))
    layout(constraints.maxWidth, constraints.maxHeight) { placeable.place(place.topLeft.round()) }
}

/* What the bare turntable's still image covers, its shadows with it. */
private fun bareRegion(deck: Size): Rect {
    val reach = RECORD_RADIUS * BARE_SHADOW
    val middle = bareDeck.centre.y + RECORD_RADIUS * BARE_SHADOW_SHIFT
    return Rect(bareDeck.centre.x - reach, bareDeck.centre.y - reach, bareRight + 0.05f, middle + reach).let { Rect(it.topLeft * deck.height, it.size * deck.height) }
}

private fun wholeBox(deck: Size) = Rect(Offset.Zero, deck)

private fun plinthAlone(deck: Size) = Rect(Offset.Zero, Size(PLINTH_RIGHT * deck.height, deck.height))

@Composable
private fun Deck(artUrl: String?, names: List<String>, playing: Boolean, progress: () -> Float, plan: DeckPlan, plinth: ((Size) -> Rect)?, modifier: Modifier) {
    val colors = CasaTheme.colors
    val look = remember(colors) { TurntableLook(colors) }
    val region: (Size) -> Rect = if (plinth == null) ::bareRegion else ::wholeBox
    Box(modifier = modifier) {
        Box(modifier = Modifier.fillMaxSize().baked(key = look, region = region) { if (plinth == null) drawBareBase(look) else drawTurntableBase(look, plinth(size)) })
        VinylRecord(artUrl = artUrl, names = names, spinning = LocalEffects.current.turnsRecord(playing), modifier = Modifier.atCircle(plan.centre, RECORD_RADIUS))
        Box(modifier = Modifier.atCircle(plan.centre, SPINDLE_RADIUS).drawBehind { drawSpindle() })
        Tonearm(playing = playing, progress = progress, look = look, deck = plan)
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
    drawVinyl(plinthDeck.centre * size.height, RECORD_RADIUS * size.height)
}

private fun DrawScope.drawBareBase(look: TurntableLook) {
    drawArmSlab(look, bareDeck)
    val centre = bareDeck.centre * size.height
    val radius = RECORD_RADIUS * size.height
    val below = centre + Offset(0f, radius * BARE_SHADOW_SHIFT)
    drawCircle(
        brush = Brush.radialGradient(0.86f to look.shadow.copy(alpha = 0.55f), 1f to Color.Transparent, center = below, radius = radius * BARE_SHADOW),
        radius = radius * BARE_SHADOW,
        center = below,
    )
    drawVinyl(centre, radius)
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
    val c = plinthDeck.centre * h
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

@Preview(device = "id:pixel_9")
@Composable
private fun VinylBareTurntablePreview(@PreviewParameter(PreviewCovers::class) cover: PreviewCover) = CasaThemePreview(Themes.dynamic, cover) {
    ThemedBackdrop()
    BareTurntable(artUrl = cover.previewUrl, playing = true, progress = { 0.3f }, centred = false, modifier = Modifier.fillMaxWidth().aspectRatio(0.8f))
}
