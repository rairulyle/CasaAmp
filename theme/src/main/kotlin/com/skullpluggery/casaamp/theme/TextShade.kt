package com.skullpluggery.casaamp.theme

import android.graphics.ComposeShader
import android.graphics.PorterDuff
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.LinearGradientShader
import androidx.compose.ui.graphics.ShaderBrush
import kotlin.math.pow

private const val MIN_CONTRAST = 4.5
private const val SEARCH_STEPS = 20
private val channelWeights = doubleArrayOf(0.2126, 0.7152, 0.0722)

/* Where now playing's title block sits, in fractions of the screen: the details column and the lower half.
   The shade is full over it, from higher up where the text itself starts higher, and fades out within SHADE_RISE above it and SHADE_FALLOFF beside it. The column is at the left, or
   centred when nothing stands beside it. */
private const val TEXT_RIGHT = 0.46f
private const val TEXT_HALF_WIDTH_CENTRED = 0.23f
internal const val TEXT_TOP = 0.54f
private const val SHADE_FALLOFF = 0.12f
private const val SHADE_RISE = 0.24f

/* The least shade that gives `text` (the dimmer of the title block's colours) at least 4.5:1 against
   artwork whose brightest part has this relative luminance. */
internal fun textShadeFor(artLuminance: Float, text: Color, shade: Color): Float {
    val behind = encoded(artLuminance.toDouble())
    val textChannels = channels(text)
    val shadeChannels = channels(shade)
    val enough = { strength: Double ->
        val shaded = DoubleArray(3) { behind * (1 - strength) + shadeChannels[it] * strength }
        val drawn = DoubleArray(3) { text.alpha * textChannels[it] + (1 - text.alpha) * shaded[it] }
        val (light, dark) = listOf(luminance(drawn), luminance(shaded)).sortedDescending()
        (light + 0.05) / (dark + 0.05) >= MIN_CONTRAST
    }
    if (enough(0.0)) return 0f
    val (_, high) = (1..SEARCH_STEPS).fold(0.0 to 1.0) { (low, high), _ ->
        val middle = (low + high) / 2
        if (enough(middle)) low to middle else middle to high
    }
    return high.toFloat()
}

/* No artwork needs no shade; artwork not read yet is shaded as if it were white. */
internal fun textShadeOf(artwork: ArtworkStatus, text: Color, shade: Color, centred: Boolean = false): Float = when (artwork) {
    ArtworkStatus.None -> 0f
    is ArtworkStatus.Loading -> textShadeFor(1f, text, shade)
    is ArtworkStatus.Loaded -> textShadeFor(if (centred) artwork.look.centredTextLuminance else artwork.look.textLuminance, text, shade)
}

/* The colour the shade's strength is worked out against: the backdrop's own gradient, whose lightest point under the
   text is at TEXT_TOP. */
internal fun textShadeColor(tones: TonalTones): Color = tones.at(TEXT_TOP)

private fun channels(color: Color) = doubleArrayOf(color.red.toDouble(), color.green.toDouble(), color.blue.toDouble())

private fun luminance(channels: DoubleArray) = channels.indices.sumOf { channelWeights[it] * linear(channels[it]) }

private fun linear(v: Double) = if (v <= 0.04045) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)

private fun encoded(luminance: Double) =
    if (luminance <= 0.0031308) luminance * 12.92 else 1.055 * luminance.pow(1 / 2.4) - 0.055

/* Over now playing's cover: a shade behind the title block, as strong as the current artwork needs for the
   theme's secondary text to read, falling off softly to the right and above so the cover still melts into
   the backdrop everywhere else. Its strength eases over a track change and is read only when drawing, as is `textTop`, where the
   text starts as a fraction of the height. */
@Composable
fun TextShade(modifier: Modifier = Modifier, centred: Boolean = false, textTop: () -> Float = { TEXT_TOP }) {
    val colors = CasaTheme.colors
    val tones = tonalTones(colors)
    val shade = textShadeColor(tones)
    val strength by animateFloatAsState(textShadeOf(LocalArtwork.current, colors.textSecondary, shade, centred), if (LocalEffects.current.motion) tween(CROSSFADE_MILLIS) else snap(), label = "textShade")
    Box(modifier = modifier.textShade(shade, tones, centred, textTop) { strength })
}

internal fun shadeStart(textTop: Float): Float = (minOf(textTop, TEXT_TOP) - SHADE_RISE).coerceAtLeast(0f)

/* The shade's opacity on its way in, as (position, alpha). */
private val rising = easedStops(solid = 1f, gone = 0f).reversed()

/* One fill: the two falloffs multiplied by the shader. The downward falloff also carries the backdrop's
   gradient, so the shade has the backdrop's colour at every height. */
private fun Modifier.textShade(shade: Color, tones: TonalTones, centred: Boolean, textTop: () -> Float, strength: () -> Float) = drawWithCache {
    val start = shadeStart(textTop())
    val top = size.height * start
    val left = if (centred) size.width * (0.5f - TEXT_HALF_WIDTH_CENTRED - SHADE_FALLOFF) else 0f
    val right = size.width * if (centred) 0.5f + TEXT_HALF_WIDTH_CENTRED + SHADE_FALLOFF else TEXT_RIGHT + SHADE_FALLOFF
    val down = LinearGradientShader(
        from = Offset(0f, top),
        to = Offset(0f, size.height),
        colors = rising.map { (at, alpha) -> tones.at(start + SHADE_RISE * at).copy(alpha = alpha) } + tones.bottom,
        colorStops = rising.map { (at, _) -> at * SHADE_RISE / (1 - start) } + 1f,
    )
    val across = if (centred) {
        LinearGradientShader(
            from = Offset(left, 0f),
            to = Offset(right, 0f),
            colors = (rising + rising.reversed()).map { (_, alpha) -> shade.copy(alpha = alpha) },
            colorStops = (SHADE_FALLOFF * size.width / (right - left)).let { side -> rising.map { it.first * side } + rising.reversed().map { 1 - it.first * side } },
        )
    } else {
        LinearGradientShader(
            from = Offset(size.width * TEXT_RIGHT, 0f),
            to = Offset(right, 0f),
            colors = rising.reversed().map { (_, alpha) -> shade.copy(alpha = alpha) },
        )
    }
    val brush = ShaderBrush(ComposeShader(down, across, PorterDuff.Mode.DST_IN))
    onDrawBehind { drawRect(brush, topLeft = Offset(left, top), size = Size(right - left, size.height - top), alpha = strength()) }
}
