package com.skullpluggery.casaamp.ui.common.effects

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.ui.common.theme.CasaAmpTheme
import com.skullpluggery.casaamp.ui.common.theme.CasaColors
import com.skullpluggery.casaamp.ui.common.theme.CasaSpace
import com.skullpluggery.casaamp.ui.common.theme.CasaType
import dev.chrisbanes.haze.ExperimentalHazeApi
import dev.chrisbanes.haze.HazeInputScale
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState

private val blurRadius = 24.dp
private const val BLUR_INPUT_SCALE = 0.5f

/* The one thing glass blurs: the art background, painted once behind every signed-in screen. */
val LocalGlassSource = staticCompositionLocalOf<HazeState?> { null }

/* Live blur of the background where effects allow it, under a dark tint that keeps text on the glass
   readable over bright artwork; otherwise the opaque panel fill, so nothing behind shows through. The blur
   samples the background at half resolution. */
@OptIn(ExperimentalHazeApi::class)
@Composable
fun GlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RectangleShape,
    content: @Composable BoxScope.() -> Unit,
) {
    val source = LocalGlassSource.current
    val style = remember { HazeStyle(tint = HazeTint(CasaColors.glassTint), blurRadius = blurRadius) }
    val surface = if (LocalEffects.current.blur && source != null) {
        Modifier.clip(shape).hazeEffect(source, style) { inputScale = HazeInputScale.Fixed(BLUR_INPUT_SCALE) }
    } else {
        Modifier.background(CasaColors.glassFallback, shape)
    }
    Box(modifier = modifier) {
        // A sibling, not a clip on the content: a focused control scales past the glass and its ring must not be cut.
        Box(modifier = Modifier.matchParentSize().then(surface).border(CasaSpace.hairline, CasaColors.glassEdge, shape))
        content()
    }
}

@Composable
fun rememberGlassSource(): HazeState = rememberHazeState(blurEnabled = LocalEffects.current.blur)

fun Modifier.glassSource(source: HazeState, enabled: Boolean): Modifier = if (enabled) hazeSource(source) else this

@Composable
private fun GlassPreview(blur: Boolean) {
    CompositionLocalProvider(LocalEffects provides Effects(blur = blur, motion = false)) {
        CasaAmpTheme {
            val source = rememberGlassSource()
            Box(modifier = Modifier.fillMaxSize()) {
                ArtBackdrop(art = previewArt(0xF97316, 0x1E1B4B), dim = 0.35f, modifier = Modifier.glassSource(source, blur))
                CompositionLocalProvider(LocalGlassSource provides source) {
                    Row(modifier = Modifier.fillMaxSize()) {
                        Spacer(modifier = Modifier.weight(1f))
                        GlassSurface(modifier = Modifier.weight(0.7f).padding(vertical = CasaSpace.edgeVertical), shape = CasaSpace.panelShape) {
                            Text(
                                text = if (blur) "Glass (blur)" else "Glass (scrim)",
                                style = CasaType.screenTitle,
                                color = CasaColors.text,
                                modifier = Modifier.align(Alignment.TopStart).padding(CasaSpace.large),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Preview(device = "id:tv_1080p")
@Composable
private fun GlassBlurPreview() = GlassPreview(blur = true)

@Preview(device = "id:tv_1080p")
@Composable
private fun GlassScrimPreview() = GlassPreview(blur = false)
