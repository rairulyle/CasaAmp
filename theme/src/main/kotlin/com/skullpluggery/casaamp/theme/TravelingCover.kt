package com.skullpluggery.casaamp.theme

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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

/* The pictures of the cover that travels between the compact player, now playing and the lyrics, at hand before it sets out:
   one that had to be loaded first would leave it empty for its first frames. */
@Stable
class CoverPictures internal constructor() {
    internal var url by mutableStateOf<String?>(null)
    internal var picture by mutableStateOf<ImageBitmap?>(null)

    /* As it melts away on now playing's cover stage, which hands it over. */
    internal var melted by mutableStateOf<Pair<String?, ImageBitmap?>?>(null)
}

/* `small` is what the compact player shows already; `large` takes its place when it is there. `url` is how the stage knows
   the same cover. */
@Composable
fun rememberCoverPictures(small: String?, large: String?, url: String?): CoverPictures {
    val context = LocalContext.current
    val pictures = remember { CoverPictures() }
    LaunchedEffect(small, large, url) {
        if (small == null || large == null) {
            pictures.picture = null
            pictures.url = url
            return@LaunchedEffect
        }
        listOf(small to SMALL_PX, large to LARGE_PX).forEach { (from, side) ->
            val image = load(context, from, IntSize(side, side), baking = null)?.image?.toBitmap()?.asImageBitmap() ?: return@forEach
            pictures.picture = image
            pictures.url = url
        }
    }
    return pictures
}

private const val SMALL_PX = 160
private const val LARGE_PX = 512

/* How the cover looks in one of its places. */
class CoverLook(
    internal val corner: Density.(Size) -> Float,
    internal val fromTop: Float = 0.5f,
    internal val melts: Boolean = false,
    internal val strength: Float = 1f,
    internal val turned: () -> Float = { 0f },
    internal val spindle: Boolean = false,
) {
    companion object {
        fun stage(place: CoverPlace) = CoverLook(corner = { 0f }, fromTop = cropFromTop(place.melt), melts = true)

        fun label(turned: () -> Float) = CoverLook(corner = { it.minDimension / 2 }, strength = LABEL_ALPHA, turned = turned, spindle = true)
    }
}

/* The one cover between two places, as it is `far` from the look of the first toward that of the second. At either end it is
   just what is drawn there at rest, so that nobody sees one take over from the other. */
@Composable
fun TravelingCover(pictures: CoverPictures, from: CoverLook, to: CoverLook, far: () -> Float, modifier: Modifier = Modifier) {
    val colors = CasaTheme.colors
    val metals = remember(colors) { Metals(colors) }
    Spacer(modifier.fillMaxSize().drawBehind { drawTraveling(pictures, from, to, far().coerceIn(0f, 1f), colors.fill, metals) })
}

private fun DrawScope.drawTraveling(pictures: CoverPictures, from: CoverLook, to: CoverLook, far: Float, plain: Color, metals: Metals) {
    if (size.minDimension <= 0f) return
    val corner = lerp(from.corner(this, size), to.corner(this, size), far)
    val melted = pictures.melted?.takeIf { it.first == pictures.url }?.second
    val melt = if (melted == null) 0f else lerp(if (from.melts) 1f else 0f, if (to.melts) 1f else 0f, far).let(::partThere)
    val outline = Path().apply { addRoundRect(RoundRect(size.toRect(), CornerRadius(corner))) }
    rotate(shortTurn(from.turned()) * partThere(1f - far) + shortTurn(to.turned()) * partThere(far)) {
        clipPath(outline) {
            if (melt >= 1f && melted != null) return@clipPath drawWhole(melted)
            /* The two weigh one together at every point, where one faded over the other would let the ground through. */
            val asOne = melt > 0f && melted != null
            if (asOne) drawContext.canvas.saveLayer(size.toRect(), Paint())
            val strength = lerp(from.strength, to.strength, far)
            val picture = pictures.picture
            if (strength < 1f || picture == null) drawRect(plain, alpha = 1f - melt)
            if (picture != null) drawFilling(picture, lerp(from.fromTop, to.fromTop, far), strength * (1f - melt))
            if (asOne && melted != null) {
                drawWhole(melted, melt, BlendMode.Plus)
                drawContext.canvas.restore()
            }
        }
    }
    val through = (if (from.spindle) partThere(1f - far) else 0f) + if (to.spindle) partThere(far) else 0f
    if (through > 0f) {
        val side = size.minDimension * (1f - SPINDLE_RADIUS / (LABEL_RADIUS * RECORD_RADIUS))
        asOne(through) { inset(side / 2) { drawSpindle(metals) } }
    }
}

/* What it has of its place only near that: it melts away there, or lies as the record has turned, which on a cover with
   corners would look like a tumble. */
internal fun partThere(near: Float): Float = ((near - NEAR) / (1f - NEAR)).coerceIn(0f, 1f)

private const val NEAR = 0.5f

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
