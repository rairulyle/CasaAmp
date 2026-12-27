package com.skullpluggery.casaamp.theme

import android.graphics.ComposeShader
import android.graphics.Matrix
import android.graphics.PorterDuff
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.LinearGradientShader
import androidx.compose.ui.graphics.Shader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.toSize
import com.skullpluggery.casaamp.core.theme.Themes

internal const val CROSSFADE_MILLIS = 600

/* What sits behind every signed-in screen; there is one: a quiet gradient of the palette. It never moves: on the TV box
   every frame of a moving backdrop took longer than a frame lasts. At rest nothing here redraws. */
@Composable
fun ThemedBackdrop(modifier: Modifier = Modifier) {
    val state = LocalBackdrop.current
    val colors = CasaTheme.colors
    val tones = tonalTones(colors)
    val motion by rememberUpdatedState(LocalEffects.current.motion)
    LaunchedEffect(tones) { state.tones.show(tones, crossfade = motion) }
    Box(
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned {
                state.origin = it.positionInRoot()
                state.size = it.size.toSize()
            }
            .graphicsLayer()
            .drawBehind {
                if (!paintBackdrop(state, Offset.Zero)) drawRect(colors.background)
            },
    )
}

/* What the backdrop shows, shared with a list's edge fading into it. `origin` and `size` are the backdrop's own, in the
   root's pixels. */
@Stable
internal class BackdropState {
    val tones = Crossfade<TonalTones>()
    var origin = Offset.Zero
    var size = Size.Zero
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

internal fun tonalTones(colors: CasaColors) = TonalTones(top = colors.tonalTop, bottom = colors.background)

/* The backdrop goes the accent's hue at a dark tone down to the background. */
@Immutable
internal data class TonalTones(val top: Color, val bottom: Color) {
    fun at(fraction: Float) = mix(top, bottom, fraction)

    // Built when first drawn and then only moved.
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

/* Paints the backdrop as it shows at `origin` (the painter's position on the backdrop) into `area`, in the painter's own
   coordinates, faded by the alpha of `mask`. False when there is nothing to paint yet. */
internal fun DrawScope.paintBackdrop(state: BackdropState, origin: Offset, area: Rect = size.toRect(), mask: Shader? = null): Boolean {
    val screen = state.size.takeUnless { it.isEmpty() } ?: size
    var painted = false
    state.tones.forEachShown { tones, alpha ->
        val gradient = tones.shader.placedFor(screen, origin)
        val brush = if (mask == null) gradient else ShaderBrush(ComposeShader(gradient.createShader(size), mask, PorterDuff.Mode.DST_IN))
        drawRect(brush, topLeft = area.topLeft, size = area.size, alpha = alpha)
        painted = true
    }
    return painted
}

@Preview(device = "id:tv_1080p")
@Composable
private fun ThemedBackdropPreview() = CasaThemePreview(Themes.dynamic) { ThemedBackdrop() }
