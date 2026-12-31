package com.skullpluggery.casaamp.theme

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.util.lerp
import coil3.toBitmap
import com.skullpluggery.casaamp.core.image.Placeholder

/* The pictures of the cover that travels between the compact player, now playing and the lyrics, at hand before it sets out:
   one that had to be loaded first would leave it empty for its first frames. The previous track's stays until the next one's
   is there, wherever the cover is, and they fade into each other as they do on now playing. */
@Stable
class CoverPictures internal constructor() {
    internal val shown = Crossfade<CoverPicture>(fadeOut = true)
    private var melted: Pair<String?, ImageBitmap?>? = null

    /* Null for both once it is known that there is none. */
    internal fun has(url: String?, missing: Placeholder, small: ImageBitmap?, large: ImageBitmap?, crossfade: Boolean) {
        val held = shown.above?.takeIf { it.url == url }
        if (held == null || held.bare && (small ?: large) != null) {
            shown.begin(CoverPicture(url, missing, small, large, melted?.takeIf { it.first == url }?.second), crossfade)
            return
        }
        held.missing = missing
        small?.let { held.small = it }
        large?.let { held.large = it }
    }

    /* As it melts away on now playing's cover stage, which hands it over. */
    internal fun melts(url: String?, image: ImageBitmap?) {
        melted = url to image
        shown.above?.takeIf { it.url == url }?.melted = image
    }
}

@Stable
internal class CoverPicture(val url: String?, missing: Placeholder, small: ImageBitmap?, large: ImageBitmap?, melted: ImageBitmap?) {
    var missing by mutableStateOf(missing)
    var small by mutableStateOf(small)
    var large by mutableStateOf(large)
    var melted by mutableStateOf(melted)
    val bare: Boolean get() = small == null && large == null

    /* The larger one, shrunk to the compact player's size, would lose its fine lines. */
    fun of(side: Float): ImageBitmap? = if (side <= SMALL_PX) small ?: large else large ?: small
}

/* `small` is what the compact player shows already; `large` takes its place when it is there. `url` is how the stage knows
   the same cover. */
@Composable
fun rememberCoverPictures(small: String?, large: String?, url: String?, missing: Placeholder): CoverPictures {
    val context = LocalContext.current
    val pictures = remember { CoverPictures() }
    val motion by rememberUpdatedState(LocalEffects.current.motion)
    val retry = rememberImageRetry(url)
    LaunchedEffect(small, large, url, missing, retry.askedOn) {
        suspend fun picture(from: String?, side: Int) = from?.let { load(context, it, IntSize(side, side), baking = null) }?.image?.toBitmap()?.asImageBitmap()
        val smaller = picture(small, SMALL_PX)
        if (smaller != null) pictures.has(url, missing, smaller, large = null, crossfade = motion)
        val larger = picture(large, LARGE_PX)
        retry.failed = url != null && smaller == null && larger == null
        pictures.has(url, missing, smaller, larger, crossfade = motion)
    }
    RunCrossfade(pictures.shown)
    return pictures
}

private const val SMALL_PX = 160
private const val LARGE_PX = 512

/* How the cover looks in one of its places. */
class CoverLook internal constructor(
    internal val corner: Density.(Size) -> Float,
    internal val fromTop: Float = 0.5f,
    internal val melts: FadeShape? = null,
    internal val strength: Float = 1f,
    internal val turned: () -> Float = { 0f },
    internal val spindle: Boolean = false,
    internal val icon: Float = PLACEHOLDER_ICON,
) {
    constructor(corner: Density.(Size) -> Float) : this(corner, melts = null)

    companion object {
        fun stage(place: CoverPlace) = CoverLook(corner = { 0f }, fromTop = cropFromTop(place.melt), melts = place.melt, icon = STAGE_ICON)

        fun label(turned: () -> Float) = CoverLook(corner = { it.minDimension / 2 }, strength = LABEL_ALPHA, turned = turned, spindle = true)
    }
}

/* The one cover between two places, as it is `far` from the look of the first toward that of the second. At either end it is
   just what is drawn there at rest, so that nobody sees one take over from the other. */
@Composable
fun TravelingCover(pictures: CoverPictures, from: CoverLook, to: CoverLook = from, modifier: Modifier = Modifier, far: () -> Float = { 0f }) {
    val colors = CasaTheme.colors
    val metals = remember(colors) { Metals(colors) }
    Spacer(modifier.fillMaxSize().drawBehind { drawTraveling(pictures, from, to, far().coerceIn(0f, 1f), colors, metals) })
}

internal fun DrawScope.drawTraveling(pictures: CoverPictures, from: CoverLook, to: CoverLook, far: Float, colors: CasaColors, metals: Metals) {
    if (size.minDimension <= 0f) return
    val corner = lerp(from.corner(this, size), to.corner(this, size), far)
    val outline = Path().apply { addRoundRect(RoundRect(size.toRect(), CornerRadius(corner))) }
    val shown = pictures.shown
    rotate(shortTurn(from.turned()) * partThere(1f - far) + shortTurn(to.turned()) * partThere(far)) {
        clipPath(outline) {
            when {
                shown.above == null -> drawRect(colors.fill)
                shown.below == null -> shown.forEachShown { picture, _ -> drawPicture(picture, from, to, far, colors) }
                /* They weigh one together at every point, where one faded over the other would let the ground through. */
                else -> layered { shown.forEachShown { picture, strength -> asOne(strength, BlendMode.Plus) { drawPicture(picture, from, to, far, colors) } } }
            }
        }
    }
    val through = partOf(far, from.spindle, to.spindle)
    if (through > 0f) {
        val side = size.minDimension * (1f - SPINDLE_RADIUS / (LABEL_RADIUS * RECORD_RADIUS))
        asOne(through) { inset(side / 2) { drawSpindle(metals) } }
    }
}

private inline fun DrawScope.layered(draw: DrawScope.() -> Unit) {
    drawContext.canvas.saveLayer(size.toRect(), Paint())
    draw()
    drawContext.canvas.restore()
}

private fun DrawScope.drawPicture(shown: CoverPicture, from: CoverLook, to: CoverLook, far: Float, colors: CasaColors) {
    val shape = from.melts ?: to.melts
    val melt = lerp(if (from.melts != null) 1f else 0f, if (to.melts != null) 1f else 0f, far).let(::partThere)
    val rings = partOf(far, from.spindle, to.spindle)
    val picture = shown.of(size.maxDimension)
    if (picture == null) {
        drawPlaceholder(shown.missing, shape, size.toRect(), colors, melt, lerp(from.icon, to.icon, far))
        return drawLabelRings(rings)
    }
    val melted = shown.melted
    if (melt >= 1f && melted != null) return drawWhole(melted)
    val strength = lerp(from.strength, to.strength, far)
    fun DrawScope.drawSharp(alpha: Float) {
        if (strength < 1f) {
            drawRect(colors.fill, alpha = alpha)
            drawLabelRings(rings * alpha)
        }
        drawFilling(picture, lerp(from.fromTop, to.fromTop, far), strength * alpha)
    }
    when {
        melt <= 0f || shape == null -> drawSharp(1f)
        /* The stage has not handed over its own yet. */
        melted == null -> layered {
            drawSharp(1f)
            drawRect(meltBrush(shape, size.toRect(), Color.Black, melt), blendMode = BlendMode.DstIn)
        }
        else -> layered {
            drawSharp(1f - melt)
            drawWhole(melted, melt, BlendMode.Plus)
        }
    }
}

/* What it has of its place only near that: it melts away there, or lies as the record has turned, which on a cover with
   corners would look like a tumble. */
internal fun partThere(near: Float): Float = ((near - NEAR) / (1f - NEAR)).coerceIn(0f, 1f)

private const val NEAR = 0.5f

/* How much there is of what only one of the places has, or both. */
private fun partOf(far: Float, atFrom: Boolean, atTo: Boolean): Float = (if (atFrom) partThere(1f - far) else 0f) + if (atTo) partThere(far) else 0f

/* The same turn, the short way round. */
internal fun shortTurn(degrees: Float): Float = degrees.mod(360f).let { if (it > 180f) it - 360f else it }

private fun DrawScope.drawWhole(image: ImageBitmap, alpha: Float = 1f, blend: BlendMode = BlendMode.SrcOver) = withTransform({
    scale(size.width / image.width, size.height / image.height, pivot = Offset.Zero)
}) { drawImage(image, alpha = alpha, blendMode = blend) }

/* Cropped to the place in fractions of a pixel: whole ones would make it tremble on its way. */
private fun DrawScope.drawFilling(image: ImageBitmap, fromTop: Float, alpha: Float) {
    val scale = maxOf(size.width / image.width, size.height / image.height)
    withTransform({
        translate((size.width - image.width * scale) / 2, (size.height - image.height * scale) * fromTop)
        scale(scale, scale, pivot = Offset.Zero)
    }) { drawImage(image, alpha = alpha) }
}
