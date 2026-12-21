package com.skullpluggery.casaamp.theme

import android.graphics.Bitmap
import android.graphics.ComposeShader
import android.graphics.Matrix
import android.graphics.PorterDuff
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animate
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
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
import com.skullpluggery.casaamp.core.theme.Themes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.roundToInt

internal const val ART_PX = 80

/* How dark the backdrop is behind now playing; browsing dims it more. */
internal const val NOW_PLAYING_DIM = 0.35f
internal const val BROWSE_DIM = 0.7f
private const val SOFT_PX = 320
private const val BLUR_PASSES = 3
private const val BLUR_RADIUS_FRACTION = 0.08f
private const val SMOOTH_RADIUS = 4
private const val CHANNELS = 4
internal const val CROSSFADE_MILLIS = 600
private const val DIM_MILLIS = 500
/* The artwork is enlarged past the screen's edges and set a little right of centre: a cover's own border
   never shows. */
private const val IMAGE_SCALE = 1.12f
private const val IMAGE_SHIFT = 0.03f
private const val SCREEN_ASPECT = 16f / 9f

/* The mockup's left-to-right shade combined with the screen's dim level. At now playing's dim it keeps the
   right half (lyrics, side buttons, the vinyl layout's details) at least 60% black. */
private val shadeStops = floatArrayOf(0f, 0.55f, 1f)
private val shadeAlphas = floatArrayOf(0.05f, 0.42f, 0.5f)

/* What sits behind every signed-in screen; there is one. `browsing` darkens it (an artwork backdrop eases to
   the other level). An artwork backdrop is one opaque image per dim level, baked off the main thread once per
   track, so a frame draws it once and nothing over it. It never moves: on the TV box every frame of a moving
   backdrop took longer than a frame lasts. At rest nothing here redraws. */
@Composable
fun ThemedBackdrop(browsing: Boolean, modifier: Modifier = Modifier) {
    val state = LocalBackdrop.current
    val artwork = LocalArtwork.current
    val style = CasaTheme.spec.backdrop
    val colors = CasaTheme.colors
    val window = LocalWindowInfo.current.containerSize
    val aspect = if (window.height > 0) window.width.toFloat() / window.height else SCREEN_ASPECT
    val tones = tonalTones(colors)
    val motion by rememberUpdatedState(LocalEffects.current.motion)
    /* Only the backdrop the theme draws is kept, and the other is dropped: a switch back to it must show the
       current track, never the one that played when it was last drawn. */
    LaunchedEffect(style, artwork.backdrop, colors.backdropShade, colors.neutralTop, colors.background, aspect) {
        if (style != BackdropStyle.ARTWORK) return@LaunchedEffect state.art.clear()
        val baked = withContext(Dispatchers.Default) { bake(artwork.backdrop, aspect, colors) }
        state.art.showInTurn(baked) { shown -> motion && isNewArtwork(baked.source, shown?.source) }
    }
    LaunchedEffect(style, tones) { if (style == BackdropStyle.TONAL) state.tonal.show(tones, crossfade = motion) else state.tonal.clear() }
    LaunchedEffect(browsing) { state.dimFor(browsing) }
    Box(
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned {
                state.origin = it.positionInRoot()
                state.size = it.size.toSize()
            }
            .graphicsLayer()
            .drawBehind {
                if (!paintBackdrop(state, style, Offset.Zero)) drawRect(colors.background)
            },
    )
}

/* What the backdrop shows, shared with whatever paints the backdrop again over itself: a glass panel, or a
   list's edge fading into it. `origin` and `size` are the backdrop's own, in the root's pixels. */
@Stable
internal class BackdropState {
    val art = Crossfade<BakedBackdrop>()
    val tonal = Crossfade<TonalTones>()
    val browse = Animatable(1f)
    var origin = Offset.Zero
    var size = Size.Zero
    private var dimmed = false

    suspend fun dimFor(browsing: Boolean) {
        val level = if (browsing) 1f else 0f
        if (dimmed) browse.animateTo(level, tween(DIM_MILLIS)) else browse.snapTo(level)
        dimmed = true
    }
}

private const val MAX_SET_ASIDE = 3
private const val FAINTEST_SET_ASIDE = 0.02f

internal val LocalBackdrop = staticCompositionLocalOf { BackdropState() }

/* At most two values are alive: the one fading in and the one under it, and with `fadeOut` those that changes
   mid-fade set aside, each fading out from where it was. A change during a fade keeps whichever of the two
   shows more. `begin` puts the next value on top at once, still invisible, so a caller can
   time it with other changes of the same frame; `run` then fades it in. An opaque value stays whole under the
   one fading in; with `fadeOut` (values with transparent parts, of different shapes) it fades out meanwhile, or
   wherever the next one does not cover it, it would stay whole and then vanish in one frame. */
@Stable
internal class Crossfade<T : Any>(private val fadeOut: Boolean = false) {
    var below by mutableStateOf<T?>(null)
        private set
    var above by mutableStateOf<T?>(null)
        private set
    var fade by mutableFloatStateOf(1f)
        private set
    private var belowStrength by mutableFloatStateOf(1f)
    private var setAside by mutableStateOf<List<Pair<T, Float>>>(emptyList())

    /* Returns whether `run` has a fade to do. The first value shows at once, unless `fromNothing`. */
    fun begin(next: T, crossfade: Boolean, fromNothing: Boolean = false): Boolean {
        if (next == above) return false
        if (!crossfade || (above == null && !fromNothing)) {
            below = null
            above = next
            fade = 1f
            belowStrength = 1f
            setAside = emptyList()
            return false
        }
        if (fade >= 0.5f) {
            putAside(below, belowAlpha())
            belowStrength = aboveStrength()
            below = above
        } else {
            putAside(above, aboveStrength())
            belowStrength = belowAlpha()
        }
        above = next
        fade = 0f
        return true
    }

    suspend fun run(next: T) {
        if (fade >= 1f) return
        try {
            animate(fade, 1f, animationSpec = tween(CROSSFADE_MILLIS)) { value, _ -> if (above === next) fade = value }
        } finally {
            /* Also when cut short (the caller's effect was cancelled): one value at full strength, the one that
               showed more, unless a later value has already taken over. */
            if (above === next) {
                below?.takeIf { fade < 0.5f }?.let { above = it }
                below = null
                fade = 1f
                belowStrength = 1f
                setAside = emptyList()
            }
        }
    }

    /* Each value set aside before goes on from the strength it shows now. One too faint to see is let go; past
       the cap (changes faster than a fade, which the callers do not make) the faintest is. */
    private fun putAside(value: T?, strength: Float) {
        if (!fadeOut) return
        val carried = setAside.map { (old, oldStrength) -> old to oldStrength * (1 - fade) }
        val kept = (carried + listOfNotNull(value?.let { it to strength })).filter { it.second >= FAINTEST_SET_ASIDE }
        val faintest = kept.sortedBy { it.second }.take((kept.size - MAX_SET_ASIDE).coerceAtLeast(0))
        setAside = kept - faintest.toSet()
    }

    suspend fun show(next: T, crossfade: Boolean) {
        if (begin(next, crossfade)) run(next)
    }

    private val turns = Mutex()

    /* Lets the fade in flight finish, even when its caller has gone (the next value is being made), then fades
       the next value in: cut short, the fade would jump to one value while the next one is still being made. */
    suspend fun showInTurn(next: T, crossfade: (shown: T?) -> Boolean) = turns.withLock {
        withContext(NonCancellable) { show(next, crossfade(above)) }
    }

    fun clear() {
        below = null
        above = null
        fade = 1f
        belowStrength = 1f
        setAside = emptyList()
    }

    /* With `fadeOut` the value under fades from the strength it had when the next one began, so a change mid-fade
       does not make it jump back to full. */
    private fun belowAlpha() = if (fadeOut) belowStrength * (1 - fade) else 1f

    private fun aboveStrength() = if (below != null || fade < 1f) fade else 1f

    inline fun forEachShown(draw: (T, Float) -> Unit) {
        setAside.forEach { (value, strength) -> draw(value, strength * (1 - fade)) }
        below?.let { draw(it, belowAlpha()) }
        above?.let { draw(it, aboveStrength()) }
    }
}

/* The backdrop at both dim levels, from `source`, the softened artwork, or the neutral gradient when it is null. */
@Immutable
internal class BakedBackdrop(val source: ImageBitmap?, val nowPlaying: ImageBitmap, val browsing: ImageBitmap) {
    val nowPlayingShader = BackdropShader(nowPlaying)
    val browsingShader = BackdropShader(browsing)
}

/* A new bake of the artwork already shown (another palette or screen shape) replaces it at once. */
internal fun isNewArtwork(next: ImageBitmap?, shown: ImageBitmap?): Boolean = next !== shown

internal fun tonalTones(colors: CasaColors) = TonalTones(top = colors.tonalTop, bottom = colors.background)

/* A tonal backdrop is a quiet gradient of the palette that never moves, from the accent's hue at a dark tone
   down to the background. */
@Immutable
internal data class TonalTones(val top: Color, val bottom: Color) {
    fun at(fraction: Float) = mix(top, bottom, fraction)

    /* Built when first drawn and then only moved, like a baked image's shader. */
    val shader by lazy { TonalShader(this) }
}

/* The gradient from 0 to 1 down, stretched over the backdrop's height for each painter. */
internal class TonalShader(tones: TonalTones) {
    private val shader = LinearGradientShader(Offset.Zero, Offset(0f, 1f), listOf(tones.top, tones.bottom))
    private val brush = ShaderBrush(shader)
    private val matrix = Matrix()

    fun placedFor(screen: Size, origin: Offset): ShaderBrush {
        matrix.setScale(1f, screen.height)
        matrix.postTranslate(0f, -origin.y)
        shader.setLocalMatrix(matrix)
        return brush
    }
}

/* Paints the backdrop as it shows at `origin` (the painter's position on the backdrop) into `outline`, in the
   painter's own coordinates, faded by the alpha of `mask` and under `tint`. False when there is nothing to
   paint yet. */
internal fun DrawScope.paintBackdrop(
    state: BackdropState,
    style: BackdropStyle,
    origin: Offset,
    outline: Outline? = null,
    mask: Shader? = null,
    filter: ColorFilter? = null,
): Boolean {
    val screen = state.size.takeUnless { it.isEmpty() } ?: size
    var painted = false
    when (style) {
        BackdropStyle.ARTWORK -> state.art.forEachShown { baked, alpha ->
            val browse = state.browse.value
            if (browse < 1f) paintLayer(baked.nowPlayingShader.placedFor(screen, origin), alpha, outline, mask, filter)
            if (browse > 0f) paintLayer(baked.browsingShader.placedFor(screen, origin), alpha * if (browse < 1f) browse else 1f, outline, mask, filter)
            painted = true
        }
        BackdropStyle.TONAL -> state.tonal.forEachShown { tones, alpha ->
            paintLayer(tones.shader.placedFor(screen, origin), alpha, outline, mask, filter)
            painted = true
        }
    }
    return painted
}

/* With no mask nothing is allocated: the backdrop and a frosted panel redraw with the same brush. */
private fun DrawScope.paintLayer(brush: ShaderBrush, alpha: Float, outline: Outline?, mask: Shader?, filter: ColorFilter?) {
    val painted = if (mask == null) brush else ShaderBrush(ComposeShader(brush.createShader(size), mask, PorterDuff.Mode.DST_IN))
    if (outline == null) drawRect(painted, alpha = alpha, colorFilter = filter) else drawOutline(outline, painted, alpha, colorFilter = filter)
}

/* One baked image as a brush whose shader is moved, not rebuilt, for each painter. A display list keeps the
   matrix it was recorded with, so moving it for the next painter changes nothing already recorded. */
internal class BackdropShader(image: ImageBitmap) {
    private val shader = ImageShader(image)
    private val brush = ShaderBrush(shader)
    private val matrix = Matrix()
    private val width = image.width.toFloat()
    private val height = image.height.toFloat()

    fun placedFor(screen: Size, origin: Offset): ShaderBrush {
        matrix.setScale(placedScale(screen.width, width), placedScale(screen.height, height))
        matrix.postTranslate(placedLeft(screen.width, origin.x), placedTop(screen.height, origin.y))
        shader.setLocalMatrix(matrix)
        return brush
    }
}

/* Where an image of `image` pixels lies, in the coordinates of a painter at `origin` on a backdrop of
   `screen`: stretched over the backdrop, then enlarged about its middle and shifted. */
internal class Placement(val scaleX: Float, val scaleY: Float, val left: Float, val top: Float) {
    /* The part of the image under a painter of `size`, in image pixels. */
    fun shownRegion(size: Size) = Rect(-left / scaleX, -top / scaleY, (size.width - left) / scaleX, (size.height - top) / scaleY)
}

internal fun backdropPlacement(image: Size, screen: Size, origin: Offset): Placement = Placement(
    scaleX = placedScale(screen.width, image.width),
    scaleY = placedScale(screen.height, image.height),
    left = placedLeft(screen.width, origin.x),
    top = placedTop(screen.height, origin.y),
)

private fun placedScale(screen: Float, image: Float) = screen / image * IMAGE_SCALE

private fun placedLeft(screenWidth: Float, originX: Float) = screenWidth * ((1 - IMAGE_SCALE) / 2 + IMAGE_SHIFT) - originX

private fun placedTop(screenHeight: Float, originY: Float) = screenHeight * (1 - IMAGE_SCALE) / 2 - originY

/* Where a column at `u` (a fraction of the baked image's width) shows on screen, as a fraction of the
   screen's width. The shade is baked for that place. */
internal fun screenX(u: Float): Float = 0.5f + (u - 0.5f) * IMAGE_SCALE + IMAGE_SHIFT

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
    val alphas = FloatArray(art.width) { backdropShadeAlpha(screenX((it + 0.5f) / art.width), dim) }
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
private fun ArtBackgroundNowPlayingPreview() = CasaThemePreview(Themes.glass) { ThemedBackdrop(browsing = false) }

@Preview(device = "id:tv_1080p")
@Composable
private fun ArtBackgroundBrowsePreview() = CasaThemePreview(Themes.glass) { ThemedBackdrop(browsing = true) }
