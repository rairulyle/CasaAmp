package com.skullpluggery.casaamp.theme

import android.graphics.Bitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.FloatState
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.skullpluggery.casaamp.core.theme.BackdropStyle
import dev.chrisbanes.haze.hazeSource
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

internal const val ART_PX = 80

/* How dark the backdrop is behind now playing; browsing dims it more. */
const val NOW_PLAYING_DIM = 0.35f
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

/* Over the softened art: the mockup's left-to-right shade combined with the screen's dim level in one fill.
   At now playing's dim it keeps the right half (lyrics, side buttons, the vinyl layout's details) at least
   60% black. */
private val shadeStops = floatArrayOf(0f, 0.55f, 1f)
private val shadeAlphas = floatArrayOf(0.05f, 0.42f, 0.5f)

/* What sits behind every signed-in screen; there is one. `dim` darkens it for browsing (an artwork backdrop
   eases to a new level), and `drifting` asks an artwork backdrop to move slowly, which it does only with
   artwork and with motion allowed. At rest nothing here redraws. */
@Composable
fun ThemedBackdrop(dim: Float, drifting: Boolean, modifier: Modifier = Modifier) {
    val effects = LocalEffects.current
    val blurSource = LocalBackdropSource.current?.let { modifier.hazeSource(it) } ?: modifier
    val artwork = LocalArtwork.current
    val backdrop = CasaTheme.spec.backdrop
    // Held whatever the style, so switching to an artwork theme shows the loaded image at once.
    val layers = rememberArtLayers(artwork.backdrop, crossfade = backdrop == BackdropStyle.ARTWORK)
    when (backdrop) {
        BackdropStyle.ARTWORK -> ArtBackdrop(
            layers = layers,
            dim = dim,
            drifting = backdropDrifts(drifting, artwork, effects.motion),
            modifier = blurSource,
        )
        BackdropStyle.TONAL -> TonalBackdrop(blurSource)
    }
}

internal fun backdropDrifts(wanted: Boolean, artwork: ArtworkStatus, motion: Boolean): Boolean =
    wanted && motion && artwork != ArtworkStatus.None

/* A quiet gradient of the palette that never moves, from the accent's hue at a dark tone down to the
   background. When a palette taken from the artwork changes with the track, the new gradient fades in over the
   old one as the artwork backdrop does; only this layer redraws. */
@Composable
private fun TonalBackdrop(modifier: Modifier) {
    val colors = CasaTheme.colors
    val target = remember(colors) { tonalTones(colors) }
    val layers = remember { TonalLayers(target) }
    LaunchedEffect(target) { layers.show(target) }
    Box(
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer()
            .drawWithCache {
                val below = layers.below.brush()
                val above = layers.above.brush()
                onDrawBehind {
                    val fade = layers.fade.value
                    if (fade < 1f) drawRect(below)
                    drawRect(above, alpha = fade)
                }
            },
    )
}

internal fun tonalTones(colors: CasaColors) = TonalTones(top = colors.tonalTop, bottom = colors.background)

@Immutable
internal data class TonalTones(val top: Color, val bottom: Color) {
    fun brush() = Brush.verticalGradient(listOf(top, bottom))

    fun at(fraction: Float) = mix(top, bottom, fraction)
}

@Stable
private class TonalLayers(initial: TonalTones) {
    var below by mutableStateOf(initial)
    var above by mutableStateOf(initial)
    val fade = Animatable(1f)

    suspend fun show(next: TonalTones) {
        if (next == above) return
        if (fade.value >= 0.5f) below = above
        above = next
        fade.snapTo(0f)
        fade.animateTo(1f, tween(CROSSFADE_MILLIS))
        below = next
    }
}

@Composable
internal fun rememberArtLayers(art: ImageBitmap?, crossfade: Boolean = true): ArtLayers {
    val layers = remember { ArtLayers() }
    LaunchedEffect(art) { layers.show(art, crossfade) }
    return layers
}

@Composable
internal fun ArtBackdrop(layers: ArtLayers, dim: Float, drifting: Boolean = false, modifier: Modifier = Modifier) {
    val colors = CasaTheme.colors
    val dimLevel by animateFloatAsState(dim, tween(DIM_MILLIS), label = "backgroundDim")
    val drift = rememberDriftPhase(drifting)
    Box(modifier = modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val angle = drift.floatValue * TWO_PI
                    val scale = DRIFT_BASE_SCALE + DRIFT_SCALE_SWING * sin(angle)
                    scaleX = scale
                    scaleY = scale
                    translationX = size.width * DRIFT_PAN * cos(angle)
                    translationY = size.height * DRIFT_PAN * sin(angle)
                }
                .drawWithCache {
                    val neutral = Brush.linearGradient(listOf(colors.neutralTop, colors.background), Offset.Zero, Offset(size.width, size.height))
                    onDrawBehind {
                        val below = layers.below
                        val above = layers.above
                        val fade = layers.fade.value
                        if (below == null && (above == null || fade < 1f)) drawRect(neutral)
                        below?.let { drawCropped(it, 1f) }
                        if (above != null) drawCropped(above, fade) else if (below != null) drawRect(neutral, alpha = fade)
                    }
                },
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawWithCache {
                    val shade = shadeOver(colors.backdropShade, dimLevel)
                    onDrawBehind { drawRect(shade) }
                },
        )
    }
}

/* Rebuilt only while the dim animates, between destinations. */
private fun shadeOver(shade: Color, dim: Float): Brush = Brush.horizontalGradient(
    *Array(shadeStops.size) { i -> shadeStops[i] to shade.copy(alpha = dimmed(shadeAlphas[i], dim)) },
)

private fun dimmed(alpha: Float, dim: Float) = 1 - (1 - dim) * (1 - alpha)

/* The shade's opacity at a fraction of the width, as the gradient above draws it. */
internal fun backdropShadeAlpha(x: Float, dim: Float): Float {
    val next = shadeStops.indexOfFirst { it >= x }.coerceAtLeast(1)
    val t = ((x - shadeStops[next - 1]) / (shadeStops[next] - shadeStops[next - 1])).coerceIn(0f, 1f)
    return dimmed(shadeAlphas[next - 1] + (shadeAlphas[next] - shadeAlphas[next - 1]) * t, dim)
}

/* At most two images are alive: the one fading in and the one under it. A change during a fade keeps
   whichever of the two shows more. */
@Stable
internal class ArtLayers {
    var below by mutableStateOf<ImageBitmap?>(null)
    var above by mutableStateOf<ImageBitmap?>(null)
    val fade = Animatable(1f)

    suspend fun show(next: ImageBitmap?, crossfade: Boolean) {
        if (next === above) return
        if (!crossfade) {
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
}

/* Drift steps about 12 times a second, sleeping between steps instead of waking every frame: a step moves
   the soft image by about a pixel, and every frame not drawn is GPU time the TV box keeps. */
@Composable
private fun rememberDriftPhase(motion: Boolean): FloatState {
    val phase = remember { mutableFloatStateOf(0f) }
    if (motion) {
        LaunchedEffect(Unit) {
            var last = withFrameNanos { it }
            while (true) {
                delay(DRIFT_PAUSE_MILLIS)
                withFrameNanos { now ->
                    phase.floatValue = (phase.floatValue + (now - last).toFloat() / DRIFT_PERIOD_NANOS) % 1f
                    last = now
                }
            }
        }
    }
    return phase
}

private fun DrawScope.drawCropped(image: ImageBitmap, alpha: Float) {
    val scale = max(size.width / image.width, size.height / image.height)
    val srcWidth = (size.width / scale).roundToInt().coerceIn(1, image.width)
    val srcHeight = (size.height / scale).roundToInt().coerceIn(1, image.height)
    drawImage(
        image = image,
        srcOffset = IntOffset((image.width - srcWidth) / 2, (image.height - srcHeight) / 2),
        srcSize = IntSize(srcWidth, srcHeight),
        dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
        alpha = alpha,
        filterQuality = FilterQuality.Low,
    )
}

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
private fun ArtBackgroundBrightPreview() = ArtBackdrop(rememberArtLayers(previewArt(0xFFF4C0, 0x7FD8FF)), dim = NOW_PLAYING_DIM)

@Preview(device = "id:tv_1080p")
@Composable
private fun ArtBackgroundDarkPreview() = ArtBackdrop(rememberArtLayers(previewArt(0x1A0B2E, 0x3B1020)), dim = NOW_PLAYING_DIM)

@Preview(device = "id:tv_1080p")
@Composable
private fun ArtBackgroundBrowsePreview() = ArtBackdrop(rememberArtLayers(previewArt(0xF97316, 0x312E81)), dim = 0.7f)

@Preview(device = "id:tv_1080p")
@Composable
private fun ArtBackgroundNoArtPreview() = ArtBackdrop(rememberArtLayers(null), dim = NOW_PLAYING_DIM)
