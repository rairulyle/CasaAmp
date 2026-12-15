package com.skullpluggery.casaamp.theme

import android.graphics.Bitmap
import android.graphics.ComposeShader
import android.graphics.Matrix
import android.graphics.PorterDuff
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.LinearGradientShader
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.toSize
import com.skullpluggery.casaamp.core.theme.BackdropStyle
import dev.chrisbanes.haze.hazeSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

internal const val ART_PX = 80

/* How dark the backdrop is behind now playing; browsing dims it more. */
internal const val NOW_PLAYING_DIM = 0.35f
internal const val BROWSE_DIM = 0.7f
private const val SOFT_PX = 320
private const val BLUR_PASSES = 3
private const val BLUR_RADIUS_FRACTION = 0.08f
private const val SMOOTH_RADIUS = 4
private const val CHANNELS = 4
private const val CROSSFADE_MILLIS = 600
private const val DIM_MILLIS = 500
private const val DRIFT_PERIOD_NANOS = 40_000_000_000L
private const val DRIFT_PAUSE_MILLIS = 70L
private const val DRIFT_BASE_SCALE = 1.12f
private const val DRIFT_SCALE_SWING = 0.04f
private const val DRIFT_PAN = 0.03f
private const val TWO_PI = (2 * PI).toFloat()
private const val SCREEN_ASPECT = 16f / 9f

/* The mockup's left-to-right shade combined with the screen's dim level. At now playing's dim it keeps the
   right half (lyrics, side buttons, the vinyl layout's details) at least 60% black. */
private val shadeStops = floatArrayOf(0f, 0.55f, 1f)
private val shadeAlphas = floatArrayOf(0.05f, 0.42f, 0.5f)

/* What sits behind every signed-in screen; there is one. `browsing` darkens it (an artwork backdrop eases to
   the other level), and `drifting` asks an artwork backdrop to move slowly, which it does only with artwork
   and with motion allowed. An artwork backdrop is one opaque image per dim level, baked off the main thread
   once per track, so a frame draws it once and nothing over it. At rest nothing here redraws. */
@Composable
fun ThemedBackdrop(browsing: Boolean, drifting: Boolean, modifier: Modifier = Modifier) {
    val state = LocalBackdrop.current
    val artwork = LocalArtwork.current
    val style = CasaTheme.spec.backdrop
    val colors = CasaTheme.colors
    val window = LocalWindowInfo.current.containerSize
    val aspect = if (window.height > 0) window.width.toFloat() / window.height else SCREEN_ASPECT
    val tones = tonalTones(colors)
    // Baked whatever the style, so switching to an artwork theme shows the loaded image at once.
    LaunchedEffect(artwork.backdrop, colors.backdropShade, colors.neutralTop, colors.background, aspect) {
        val baked = withContext(Dispatchers.Default) { bake(artwork.backdrop, aspect, colors) }
        state.art.show(baked, crossfade = style == BackdropStyle.ARTWORK && baked.source !== state.art.above?.source)
    }
    LaunchedEffect(tones) { state.tonal.show(tones, crossfade = true) }
    LaunchedEffect(browsing) { state.dimFor(browsing) }
    Drift(state, backdropDrifts(drifting, artwork, LocalEffects.current.motion))
    val blurSource = LocalBackdropSource.current?.let { modifier.hazeSource(it) } ?: modifier
    Box(
        modifier = blurSource
            .fillMaxSize()
            .onGloballyPositioned {
                state.origin = it.positionInRoot()
                state.size = it.size.toSize()
            }
            .graphicsLayer()
            .drawBehind {
                if (!paintBackdrop(state, style, Offset.Zero, Outline.Rectangle(size.toRect()))) drawRect(colors.background)
            },
    )
}

internal fun backdropDrifts(wanted: Boolean, artwork: ArtworkStatus, motion: Boolean): Boolean =
    wanted && motion && artwork != ArtworkStatus.None

/* What the backdrop shows, shared with whatever paints the backdrop again over itself: a glass panel, or a
   list's edge fading into it. `origin` and `size` are the backdrop's own, in the root's pixels. */
@Stable
internal class BackdropState {
    val art = Crossfade<BakedBackdrop>()
    val tonal = Crossfade<TonalTones>()
    val browse = Animatable(1f)
    var drift by mutableFloatStateOf(0f)
    var origin = Offset.Zero
    var size = Size.Zero
    private var dimmed = false

    suspend fun dimFor(browsing: Boolean) {
        val level = if (browsing) 1f else 0f
        if (dimmed) browse.animateTo(level, tween(DIM_MILLIS)) else browse.snapTo(level)
        dimmed = true
    }
}

internal val LocalBackdrop = staticCompositionLocalOf { BackdropState() }

/* At most two values are alive: the one fading in and the one under it. A change during a fade keeps
   whichever of the two shows more. */
@Stable
internal class Crossfade<T : Any> {
    var below by mutableStateOf<T?>(null)
        private set
    var above by mutableStateOf<T?>(null)
        private set
    val fade = Animatable(1f)

    suspend fun show(next: T, crossfade: Boolean) {
        if (next == above) return
        if (!crossfade || above == null) {
            below = null
            above = next
            fade.snapTo(1f)
            return
        }
        if (fade.value >= 0.5f) below = above
        above = next
        fade.snapTo(0f)
        fade.animateTo(1f, tween(CROSSFADE_MILLIS))
        below = null
    }

    inline fun forEachShown(draw: (T, Float) -> Unit) {
        val under = below
        under?.let { draw(it, 1f) }
        above?.let { draw(it, if (under != null) fade.value else 1f) }
    }
}

/* The backdrop at both dim levels, from `source`, the softened artwork, or the neutral gradient when it is null. */
@Immutable
internal class BakedBackdrop(val source: ImageBitmap?, val nowPlaying: ImageBitmap, val browsing: ImageBitmap)

internal fun tonalTones(colors: CasaColors) = TonalTones(top = colors.tonalTop, bottom = colors.background)

/* A tonal backdrop is a quiet gradient of the palette that never moves, from the accent's hue at a dark tone
   down to the background. */
@Immutable
internal data class TonalTones(val top: Color, val bottom: Color) {
    fun at(fraction: Float) = mix(top, bottom, fraction)
}

/* Paints the backdrop as it shows at `origin` (the painter's position on the backdrop) into `outline`, in the
   painter's own coordinates, faded by the alpha of `mask` and under `tint`. False when there is nothing to
   paint yet. */
internal fun DrawScope.paintBackdrop(
    state: BackdropState,
    style: BackdropStyle,
    origin: Offset,
    outline: Outline,
    mask: Shader? = null,
    tint: Color? = null,
): Boolean {
    val screen = state.size.takeUnless { it.isEmpty() } ?: size
    val filter = tint?.let { ColorFilter.tint(it, BlendMode.SrcAtop) }
    var painted = false
    val paint = { shader: Shader, alpha: Float ->
        drawOutline(outline, ShaderBrush(mask?.let { ComposeShader(shader, it, PorterDuff.Mode.DST_IN) } ?: shader), alpha, colorFilter = filter)
        painted = true
    }
    when (style) {
        BackdropStyle.ARTWORK -> state.art.forEachShown { baked, alpha ->
            val placement = backdropPlacement(Size(baked.nowPlaying.width.toFloat(), baked.nowPlaying.height.toFloat()), screen, state.drift, origin)
            val browse = state.browse.value
            if (browse < 1f) paint(placement.shader(baked.nowPlaying), alpha)
            if (browse > 0f) paint(placement.shader(baked.browsing), alpha * if (browse < 1f) browse else 1f)
        }
        BackdropStyle.TONAL -> state.tonal.forEachShown { tones, alpha ->
            paint(LinearGradientShader(Offset(0f, -origin.y), Offset(0f, screen.height - origin.y), listOf(tones.top, tones.bottom)), alpha)
        }
    }
    return painted
}

/* Where an image of `image` pixels lies, in the coordinates of a painter at `origin` on a backdrop of
   `screen`: stretched over the backdrop, then scaled about its middle and moved by the drift at `phase`. */
internal class Placement(val scaleX: Float, val scaleY: Float, val left: Float, val top: Float) {
    /* The part of the image under a painter of `size`, in image pixels. */
    fun shownRegion(size: Size) = Rect(-left / scaleX, -top / scaleY, (size.width - left) / scaleX, (size.height - top) / scaleY)

    fun shader(image: ImageBitmap): Shader = ImageShader(image).apply {
        setLocalMatrix(Matrix().apply {
            setScale(scaleX, scaleY)
            postTranslate(left, top)
        })
    }
}

internal fun backdropPlacement(image: Size, screen: Size, phase: Float, origin: Offset): Placement {
    val move = driftAt(phase)
    return Placement(
        scaleX = screen.width / image.width * move.scale,
        scaleY = screen.height / image.height * move.scale,
        left = screen.width * ((1 - move.scale) / 2 + move.panX) - origin.x,
        top = screen.height * ((1 - move.scale) / 2 + move.panY) - origin.y,
    )
}

internal class DriftMove(val scale: Float, val panX: Float, val panY: Float)

internal fun driftAt(phase: Float): DriftMove {
    val angle = phase * TWO_PI
    return DriftMove(DRIFT_BASE_SCALE + DRIFT_SCALE_SWING * sin(angle), DRIFT_PAN * cos(angle), DRIFT_PAN * sin(angle))
}

/* Where a column at `u` (a fraction of the baked image's width) shows on screen while the drift rests at
   its start, as a fraction of the screen's width. The shade is baked for that place. */
internal fun screenXAtRest(u: Float): Float {
    val rest = driftAt(0f)
    return 0.5f + (u - 0.5f) * rest.scale + rest.panX
}

/* The shade the screen shows at `x` with the drift at `phase`: the shade baked into the column that is there. */
internal fun shownShadeAlpha(x: Float, phase: Float, dim: Float): Float {
    val move = driftAt(phase)
    return backdropShadeAlpha(screenXAtRest(0.5f + (x - 0.5f - move.panX) / move.scale), dim)
}

/* Steps about 12 times a second, sleeping between steps instead of waking every frame: a step moves the soft
   image by about a pixel, and every frame not drawn is GPU time the TV box keeps. */
@Composable
private fun Drift(state: BackdropState, moving: Boolean) {
    if (!moving) return
    LaunchedEffect(state) {
        var last = withFrameNanos { it }
        while (true) {
            delay(DRIFT_PAUSE_MILLIS)
            withFrameNanos { now ->
                state.drift = (state.drift + (now - last).toFloat() / DRIFT_PERIOD_NANOS) % 1f
                last = now
            }
        }
    }
}

/* The shade's opacity at a fraction of the screen's width. */
internal fun backdropShadeAlpha(x: Float, dim: Float): Float {
    val at = x.coerceIn(0f, 1f)
    val next = shadeStops.indexOfFirst { it >= at }.coerceAtLeast(1)
    val t = ((at - shadeStops[next - 1]) / (shadeStops[next] - shadeStops[next - 1])).coerceIn(0f, 1f)
    return dimmed(shadeAlphas[next - 1] + (shadeAlphas[next] - shadeAlphas[next - 1]) * t, dim)
}

private fun dimmed(alpha: Float, dim: Float) = 1 - (1 - dim) * (1 - alpha)

internal class Pixels(val argb: IntArray, val width: Int, val height: Int)

private fun bake(source: ImageBitmap?, aspect: Float, colors: CasaColors): BakedBackdrop {
    val pixels = source?.let {
        val argb = IntArray(it.width * it.height)
        it.readPixels(argb)
        cropToAspect(Pixels(argb, it.width, it.height), aspect)
    } ?: neutralPixels(SOFT_PX, aspect, colors.neutralTop, colors.background)
    val at = { dim: Float -> shaded(pixels, colors.backdropShade, dim).toImageBitmap() }
    return BakedBackdrop(source, at(NOW_PLAYING_DIM), at(BROWSE_DIM))
}

private fun Pixels.toImageBitmap(): ImageBitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply {
    setPixels(argb, 0, width, 0, 0, width, height)
    setHasAlpha(false)
}.asImageBitmap()

/* The middle of the image in the screen's shape, as the screen would show it scaled to fill. */
internal fun cropToAspect(source: Pixels, aspect: Float): Pixels {
    val scale = max(aspect / source.width, 1f / source.height)
    val width = (aspect / scale).roundToInt().coerceIn(1, source.width)
    val height = (1f / scale).roundToInt().coerceIn(1, source.height)
    val left = (source.width - width) / 2
    val top = (source.height - height) / 2
    return Pixels(IntArray(width * height) { i -> source.argb[(top + i / width) * source.width + left + i % width] }, width, height)
}

/* The backdrop with no artwork: from `top` in the top left corner to `bottom` in the bottom right. */
internal fun neutralPixels(width: Int, aspect: Float, top: Color, bottom: Color): Pixels {
    val height = (width / aspect).roundToInt().coerceAtLeast(1)
    val across = aspect * aspect
    val from = top.toArgb()
    val to = bottom.toArgb()
    return Pixels(
        IntArray(width * height) { i ->
            val t = ((i % width + 0.5f) / width * across + (i / width + 0.5f) / height) / (across + 1)
            opaque(blend(from, to, t, 16), blend(from, to, t, 8), blend(from, to, t, 0))
        },
        width,
        height,
    )
}

/* The image under the shade at `dim`, opaque. */
internal fun shaded(art: Pixels, shade: Color, dim: Float): Pixels {
    val over = shade.toArgb()
    val alphas = FloatArray(art.width) { backdropShadeAlpha(screenXAtRest((it + 0.5f) / art.width), dim) }
    return Pixels(
        IntArray(art.argb.size) { i ->
            val alpha = alphas[i % art.width]
            val argb = art.argb[i]
            opaque(blend(argb, over, alpha, 16), blend(argb, over, alpha, 8), blend(argb, over, alpha, 0))
        },
        art.width,
        art.height,
    )
}

/* One channel (at `shift`) of `from` moved `t` of the way to `to`. Per pixel, so no objects. */
private fun blend(from: Int, to: Int, t: Float, shift: Int): Int {
    val a = from shr shift and 0xFF
    return (a + ((to shr shift and 0xFF) - a) * t).roundToInt()
}

private fun opaque(red: Int, green: Int, blue: Int) = (0xFF shl 24) or (red shl 16) or (green shl 8) or blue

/* Blurred once on the CPU at 80 px, so the background needs no live blur to read as soft colour, then
   enlarged to 320 px and smoothed: stretched straight from 80 px, bilinear filtering shows stripes. */
internal fun softened(pixels: IntArray, width: Int, height: Int): Bitmap {
    val radius = (max(width, height) * BLUR_RADIUS_FRACTION).roundToInt().coerceAtLeast(1)
    val soft = Bitmap.createBitmap(blurred(pixels, width, height, radius), width, height, Bitmap.Config.ARGB_8888)
    val large = Bitmap.createScaledBitmap(soft, SOFT_PX, SOFT_PX * height / width, true)
    val largePixels = IntArray(large.width * large.height)
    large.getPixels(largePixels, 0, large.width, 0, 0, large.width, large.height)
    return Bitmap.createBitmap(blurred(largePixels, large.width, large.height, SMOOTH_RADIUS), large.width, large.height, Bitmap.Config.ARGB_8888)
}

private fun blurred(pixels: IntArray, width: Int, height: Int, radius: Int): IntArray =
    (1..BLUR_PASSES).fold(pixels) { acc, _ -> boxBlur(acc, width, height, radius) }

/* One horizontal and one vertical box pass with edge pixels repeated; three in a row approach a gaussian.
   Plain loops: this runs over every pixel of every pass, and a lambda or range iterator per pixel would
   allocate about a million objects per track change. */
internal fun boxBlur(pixels: IntArray, width: Int, height: Int, radius: Int): IntArray {
    val sums = IntArray(CHANNELS)
    val horizontal = IntArray(pixels.size)
    for (y in 0 until height) blurLine(pixels, horizontal, y * width, 1, width, radius, sums)
    val result = IntArray(pixels.size)
    for (x in 0 until width) blurLine(horizontal, result, x, width, height, radius, sums)
    return result
}

private fun blurLine(source: IntArray, target: IntArray, start: Int, step: Int, length: Int, radius: Int, sums: IntArray) {
    val window = 2 * radius + 1
    sums.fill(0)
    for (i in -radius..radius) addChannels(sums, source[start + i.coerceIn(0, length - 1) * step], 1)
    for (i in 0 until length) {
        var argb = 0
        for (c in 0 until CHANNELS) argb = argb or ((sums[c] + window / 2) / window shl (24 - 8 * c))
        target[start + i * step] = argb
        addChannels(sums, source[start + (i - radius).coerceIn(0, length - 1) * step], -1)
        addChannels(sums, source[start + (i + radius + 1).coerceIn(0, length - 1) * step], 1)
    }
}

private fun addChannels(sums: IntArray, argb: Int, sign: Int) {
    for (c in 0 until CHANNELS) sums[c] += sign * ((argb ushr (24 - 8 * c)) and 0xFF)
}

@Preview(device = "id:tv_1080p")
@Composable
private fun ArtBackgroundNowPlayingPreview() = CasaThemePreview { ThemedBackdrop(browsing = false, drifting = false) }

@Preview(device = "id:tv_1080p")
@Composable
private fun ArtBackgroundBrowsePreview() = CasaThemePreview { ThemedBackdrop(browsing = true, drifting = false) }
