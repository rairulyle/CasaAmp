package com.skullpluggery.casaamp.ui.common.theme

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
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
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceBorder
import androidx.tv.material3.ClickableSurfaceColors
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ClickableSurfaceScale
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.ui.common.byTouch
import com.skullpluggery.casaamp.theme.overArtFocused
import kotlinx.coroutines.flow.first

/* Whether what has the focus says so. It does not where OK would go elsewhere: while the player's controls rest. */
val LocalFocusShows = compositionLocalOf { true }

object CasaFocus {
    const val FOCUSED_SCALE = 1.05f
    const val FOCUSED_SCALE_WIDE = 1.02f
    const val FOCUSED_SCALE_AVATAR = 1.15f

    /* `aroundPicture` leaves a gap that shows the dark background: the ring takes its colour from the artwork, so
       touching a picture it could look like part of it. Every other focused surface is dark itself.
       `outside` keeps the ring off text that fills the surface's height. */
    @Composable
    fun border(shape: Shape, resting: Border = Border.None, aroundPicture: Boolean = false, outside: Boolean = false): ClickableSurfaceBorder {
        val stroke = BorderStroke(CasaSpace.focusRingWidth, CasaTheme.colors.focus)
        val inset = when {
            aroundPicture -> CasaSpace.focusRingGap + CasaSpace.focusRingWidth / 2
            outside -> CasaSpace.focusRingWidth / 2
            else -> 0.dp
        }
        val ring = if (LocalFocusShows.current) Border(stroke, inset = inset, shape = shape) else resting
        return ClickableSurfaceDefaults.border(
            border = resting,
            focusedBorder = ring,
            pressedBorder = pressedBorder(byTouch(), resting, ring),
            disabledBorder = Border.None,
            focusedDisabledBorder = ring,
        )
    }

    @Composable
    fun edge(shape: Shape) = Border(BorderStroke(CasaSpace.hairline, CasaTheme.colors.outline), shape = shape)

    val scale: ClickableSurfaceScale @Composable get() = scaleOf(if (LocalFocusShows.current) FOCUSED_SCALE else 1f)

    val wideScale: ClickableSurfaceScale = scaleOf(FOCUSED_SCALE_WIDE)

    /* For what stands so near an edge that clips it that growing would cut its ring. */
    val still: ClickableSurfaceScale = scaleOf(1f)

    /* A picture hides the fill that shows a press elsewhere, so under a finger it goes in a little instead. */
    @Composable
    fun pictureScale(focused: Float = FOCUSED_SCALE): ClickableSurfaceScale = scaleOf(focused, pressed = picturePressedScale(byTouch()))

    private fun scaleOf(focused: Float, pressed: Float = 1f) = ClickableSurfaceDefaults.scale(
        scale = 1f,
        focusedScale = focused,
        pressedScale = pressed,
        disabledScale = 1f,
        focusedDisabledScale = focused,
    )

    /* For the top bar's items, which sit over the hero: their own dark backing keeps their text readable
       over any artwork. */
    @Composable
    fun overArt(resting: Color = CasaTheme.colors.overArt): ClickableSurfaceColors {
        val colors = CasaTheme.colors
        return ClickableSurfaceDefaults.colors(
            containerColor = resting,
            contentColor = colors.text,
            focusedContainerColor = colors.overArtFocused,
            focusedContentColor = colors.text,
            pressedContainerColor = colors.overArtFocused,
            pressedContentColor = colors.text,
            disabledContainerColor = resting,
            disabledContentColor = colors.textTertiary,
        )
    }

    /* For a stop that lies over what it stands for: only its ring shows. */
    @Composable
    fun clear(): ClickableSurfaceColors = Color.Transparent.let { none ->
        ClickableSurfaceDefaults.colors(containerColor = none, focusedContainerColor = none, pressedContainerColor = none, disabledContainerColor = none)
    }

    @Composable
    fun colors(container: Color = CasaTheme.colors.fill, content: Color = CasaTheme.colors.text): ClickableSurfaceColors {
        val colors = CasaTheme.colors
        val shows = LocalFocusShows.current
        return ClickableSurfaceDefaults.colors(
            containerColor = container,
            contentColor = content,
            focusedContainerColor = if (shows) colors.fillFocused else container,
            focusedContentColor = if (shows) colors.text else content,
            pressedContainerColor = colors.fillFocused,
            pressedContentColor = colors.text,
            disabledContainerColor = container,
            disabledContentColor = colors.textTertiary,
        )
    }
}

/* The ring says where a remote or a keyboard is; a finger needs no telling. */
internal fun pressedBorder(touch: Boolean, resting: Border, ring: Border): Border = if (touch) resting else ring

internal fun picturePressedScale(touch: Boolean): Float = if (touch) PICTURE_PRESSED_SCALE else 1f

private const val PICTURE_PRESSED_SCALE = 0.96f

fun Modifier.focusRing(shape: Shape, focusedScale: Float = CasaFocus.FOCUSED_SCALE): Modifier = composed {
    var hasFocus by remember { mutableStateOf(false) }
    val focused = hasFocus && LocalFocusShows.current
    val scale by animateFloatAsState(if (focused) focusedScale else 1f, label = "focusScale")
    this
        .onFocusChanged { hasFocus = it.hasFocus }
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .border(CasaSpace.focusRingWidth, if (focused) CasaTheme.colors.focus else Color.Transparent, shape)
}

/* A requester whose node has scrolled out of a lazy list, or has not been composed yet, throws on requestFocus. */
fun FocusRequester.tryRequestFocus(): Boolean = runCatching { requestFocus() }.getOrDefault(false)

@Composable
fun InitialFocusEffect(request: () -> Unit) {
    val window = LocalWindowInfo.current
    val touch by rememberUpdatedState(byTouch())
    LaunchedEffect(Unit) {
        // Focus given before the window has focus is replaced by the default focus when it gets it.
        snapshotFlow { window.isWindowFocused }.first { it }
        if (!touch) request()
    }
}
