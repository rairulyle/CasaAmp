package com.skullpluggery.casaamp.ui.common.theme

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ClickableSurfaceScale
import kotlinx.coroutines.flow.first

object CasaFocus {
    const val FOCUSED_SCALE = 1.05f
    const val FOCUSED_SCALE_WIDE = 1.02f

    private val ring = BorderStroke(CasaSpace.focusRingWidth, CasaColors.focusRing)

    @Composable
    fun border(shape: Shape, resting: Border = Border.None) = ClickableSurfaceDefaults.border(
        border = resting,
        focusedBorder = Border(ring, shape = shape),
        pressedBorder = Border(ring, shape = shape),
        disabledBorder = Border.None,
        focusedDisabledBorder = Border(ring, shape = shape),
    )

    fun glassEdge(shape: Shape) = Border(BorderStroke(CasaSpace.hairline, CasaColors.glassEdge), shape = shape)

    val scale: ClickableSurfaceScale = scaleOf(FOCUSED_SCALE)

    val wideScale: ClickableSurfaceScale = scaleOf(FOCUSED_SCALE_WIDE)

    private fun scaleOf(focused: Float) = ClickableSurfaceDefaults.scale(
        scale = 1f,
        focusedScale = focused,
        pressedScale = 1f,
        disabledScale = 1f,
        focusedDisabledScale = focused,
    )

    @Composable
    fun colors(container: Color = CasaColors.glass, content: Color = CasaColors.text) = ClickableSurfaceDefaults.colors(
        containerColor = container,
        contentColor = content,
        focusedContainerColor = CasaColors.glassFocused,
        focusedContentColor = CasaColors.text,
        pressedContainerColor = CasaColors.glassFocused,
        pressedContentColor = CasaColors.text,
        disabledContainerColor = container,
        disabledContentColor = CasaColors.textTertiary,
    )
}

fun Modifier.focusRing(shape: Shape, focusedScale: Float = CasaFocus.FOCUSED_SCALE): Modifier = composed {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) focusedScale else 1f, label = "focusScale")
    this
        .onFocusChanged { focused = it.hasFocus }
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .border(CasaSpace.focusRingWidth, if (focused) CasaColors.focusRing else Color.Transparent, shape)
}

/* A requester whose node has scrolled out of a lazy list, or has not been composed yet, throws on requestFocus. */
fun FocusRequester.tryRequestFocus(): Boolean = runCatching { requestFocus() }.getOrDefault(false)

@Composable
fun InitialFocusEffect(request: () -> Unit) {
    val window = LocalWindowInfo.current
    LaunchedEffect(Unit) {
        // Focus given before the window has focus is replaced by the default focus when it gets it.
        snapshotFlow { window.isWindowFocused }.first { it }
        request()
    }
}
