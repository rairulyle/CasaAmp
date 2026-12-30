/*
 * Contains code adapted from Mochy Music (https://github.com/realidkroo/Mochy-Music), commit
 * 7d1e6b389e4b89066a95dec6e2b887aba79a8320 (the same in 7fdce1d79c68f3be92aa0673cb66480d93a27218), directory
 * app/src/main/kotlin/com/mochyy/mochymusic/ui/player/customize/, files TurntableArt.kt (hash, the noise function here
 * named grain), DiscCover.kt (discGeometryFor: a record larger than its box, its centre left of the middle, running off
 * the edge; and the shadow it casts on what it lies on), TurntableArm.kt (where the arm's pivot stands beside the
 * record) and DiscCoverStack.kt (turntableStageWidth and turntableLeftOffset: how the turntable is sized and placed in a
 * narrow and in a wide window), and, from the second commit, file
 * app/src/main/kotlin/com/mochyy/mochymusic/ui/player/flagship/FlagshipLandscape.kt (LandscapeRecord and
 * RecordBoxPerHeight: in a wide window the record is as high as the window and runs in from its left edge), licensed
 * under the GNU General Public License, version 3. Changed for CasaAmp: sized by the room it is given so that only the
 * record runs off, and to the left, and baked into one image.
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.layout.layout
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.round
import com.skullpluggery.casaamp.core.theme.Themes
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/* The turntable seen from above, straight on the backdrop, in fractions of its height: where the record's middle and the
   arm's pivot stand, as far apart as in Mochy. The record's top is the turntable's. At `ARM_REST_DEGREES` (0 = right,
   90 = down) the arm hangs clear of the record. */
internal val recordCentre = Offset(0.138f, 0.6f)
internal val armPivot = Offset(0.764f, 0.107f)
internal const val ARM_REST_DEGREES = 90f

/* How wide it is for its height, with room for the backdrop between the arm and what stands at its right. */
const val TURNTABLE_ASPECT = 0.915f

internal const val RECORD_RADIUS = 0.6f
internal const val SPINDLE_RADIUS = 0.014f

internal val metalLit = Color(0xFFD6D8DB)
internal val metalMid = Color(0xFF8B8E93)
internal val metalShade = Color(0xFF55585C)

@Immutable
internal class TurntableLook(colors: CasaColors) {
    val shadow = colors.shade
    val stripe = colors.accent
}

/* From the record's edge to the slab's, and down to the record's lower edge. */
private val turntableLeft = recordCentre.x - RECORD_RADIUS
private val turntableRight = armPivot.x + 0.1f * ARM_UNIT
internal const val TURNTABLE_BOTTOM = 2 * RECORD_RADIUS

/* How wide it is for its height with the record running off as far as it may. */
val TURNTABLE_LEAST_ASPECT = turntableRight / TURNTABLE_BOTTOM
private const val RECORD_SHADOW = 1.09f
private const val RECORD_SHADOW_SHIFT = 0.035f

/* In an area of any shape, with nothing around it that ends in a line. It is as large as the area is high, the arm and its
   slab always in sight. The record alone may run off, over the area's left edge, where the area is narrow or where the
   text stands at the right; `centred` it is whole, its spindle in the middle. */
@Composable
internal fun Turntable(artUrl: String?, playing: Boolean, progress: () -> Float, centred: Boolean, modifier: Modifier = Modifier) {
    val colors = CasaTheme.colors
    val look = remember(colors) { TurntableLook(colors) }
    Box(modifier = modifier.placedIn(centred)) {
        Box(modifier = Modifier.fillMaxSize().baked(key = look, region = ::stillRegion) { drawTurntableBase(look) })
        VinylRecord(artUrl = artUrl, spinning = LocalEffects.current.turnsRecord(playing), modifier = Modifier.atCircle(recordCentre, RECORD_RADIUS))
        Box(modifier = Modifier.atCircle(recordCentre, SPINDLE_RADIUS).drawBehind { drawSpindle() })
        Tonearm(playing = playing, progress = progress, look = look)
    }
}

/* The box whose fractions the turntable is measured in, in pixels of the area. The record reaches out of it. */
internal fun turntablePlaceIn(area: IntSize, centred: Boolean): Rect {
    val widest = if (centred) area.width / 2 / max(RECORD_RADIUS, turntableRight - recordCentre.x) else area.width / turntableRight
    val height = min(area.height / TURNTABLE_BOTTOM, widest)
    val besideRight = area.width - turntableRight * height
    val inMiddle = (area.width - (turntableLeft + turntableRight) * height) / 2
    val left = if (centred) area.width / 2f - recordCentre.x * height else min(besideRight, inMiddle)
    return Rect(Offset(left, (area.height - TURNTABLE_BOTTOM * height) / 2), Size(height * TURNTABLE_ASPECT, height))
}

/* Where the turntable's label is in its area: what moves to or from it starts there. */
fun turntableLabelIn(area: IntSize, centred: Boolean): Rect {
    val deck = turntablePlaceIn(area, centred)
    return Rect(deck.topLeft + recordCentre * deck.height, LABEL_RADIUS * RECORD_RADIUS * deck.height)
}

private fun Modifier.placedIn(centred: Boolean) = layout { measurable, constraints ->
    val place = turntablePlaceIn(IntSize(constraints.maxWidth, constraints.maxHeight), centred)
    val placeable = measurable.measure(Constraints.fixed(place.width.roundToInt(), place.height.roundToInt()))
    layout(constraints.maxWidth, constraints.maxHeight) { placeable.place(place.topLeft.round()) }
}

/* What the turntable's still image covers, its shadows with it. */
private fun stillRegion(deck: Size): Rect {
    val reach = RECORD_RADIUS * RECORD_SHADOW
    val middle = recordCentre.y + RECORD_RADIUS * RECORD_SHADOW_SHIFT
    return Rect(recordCentre.x - reach, recordCentre.y - reach, turntableRight + 0.05f, middle + reach).let { Rect(it.topLeft * deck.height, it.size * deck.height) }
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

private fun DrawScope.drawTurntableBase(look: TurntableLook) {
    drawArmSlab(look)
    val centre = recordCentre * size.height
    val radius = RECORD_RADIUS * size.height
    val below = centre + Offset(0f, radius * RECORD_SHADOW_SHIFT)
    drawCircle(
        brush = Brush.radialGradient(0.86f to look.shadow.copy(alpha = 0.55f), 1f to Color.Transparent, center = below, radius = radius * RECORD_SHADOW),
        radius = radius * RECORD_SHADOW,
        center = below,
    )
    drawVinyl(centre, radius)
}

internal fun grain(i: Int): Float {
    val s = sin(i * 12.9898f + 78.233f) * 43758.547f
    return s - floor(s)
}

private fun DrawScope.drawSpindle() {
    val r = size.minDimension / 2
    drawCircle(Color.Black.copy(alpha = 0.45f), r * 1.25f, center + Offset(r * 0.15f, r * 0.3f))
    drawCircle(Brush.radialGradient(listOf(metalLit, metalMid, metalShade), center = center - Offset(r * 0.35f, r * 0.35f), radius = r * 1.3f), r, center)
}

@Preview(device = "id:tv_1080p")
@Composable
private fun VinylTurntablePlayingPreview(@PreviewParameter(PreviewCovers::class) cover: PreviewCover) = CasaThemePreview(Themes.dynamic, cover) {
    ThemedBackdrop()
    Turntable(artUrl = cover.previewUrl, playing = true, progress = { 0.3f }, centred = false, modifier = Modifier.fillMaxHeight().aspectRatio(TURNTABLE_ASPECT, matchHeightConstraintsFirst = true))
}

@Preview(device = "id:tv_1080p")
@Composable
private fun VinylTurntablePausedPreview(@PreviewParameter(PreviewCovers::class) cover: PreviewCover) = CasaThemePreview(Themes.dynamic, cover) {
    ThemedBackdrop()
    Turntable(artUrl = cover.previewUrl, playing = false, progress = { 0.3f }, centred = false, modifier = Modifier.fillMaxHeight().aspectRatio(TURNTABLE_ASPECT, matchHeightConstraintsFirst = true))
}

@Preview(device = "id:pixel_9")
@Composable
private fun VinylTurntableUprightPreview(@PreviewParameter(PreviewCovers::class) cover: PreviewCover) = CasaThemePreview(Themes.dynamic, cover) {
    ThemedBackdrop()
    Turntable(artUrl = cover.previewUrl, playing = true, progress = { 0.3f }, centred = false, modifier = Modifier.fillMaxWidth().aspectRatio(0.8f))
}
