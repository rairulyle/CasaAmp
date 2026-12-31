package com.skullpluggery.casaamp.ui.tv.panels

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.gestures.AnchoredDraggableState
import androidx.compose.foundation.gestures.DraggableAnchors
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.anchoredDraggable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.snapTo
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.skullpluggery.casaamp.theme.CasaMotion
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.ThemedSurface
import com.skullpluggery.casaamp.ui.common.DISMISS_FRACTION
import com.skullpluggery.casaamp.ui.common.LocalWindowLayout
import com.skullpluggery.casaamp.ui.common.Settling
import com.skullpluggery.casaamp.ui.common.dismissSpeed
import kotlin.math.roundToInt

/* How far, as a part of its width, or how fast a panel is swiped away. */
internal fun swipedAway(offset: Float, speed: Float, width: Float, fastEnough: Float): Boolean = offset > width * DISMISS_FRACTION || speed > fastEnough

/* At the end side of a wide window. A finger closes it by touching beside it or swiping it back to its side. */
@Composable
internal fun SidePanel(visible: Boolean, onClose: () -> Unit, body: @Composable (comes: Boolean, modifier: Modifier) -> Unit) {
    val open by rememberUpdatedState(visible)
    val close by rememberUpdatedState(onClose)
    val layout = LocalWindowLayout.current
    val fastEnough = with(LocalDensity.current) { dismissSpeed.toPx() }
    val width = with(LocalDensity.current) { layout.panelWidth.toPx() }
    val swiped = remember(width) { AnchoredDraggableState(false, DraggableAnchors { false at 0f; true at width }) }
    val settling = remember(swiped, fastEnough) {
        Settling(swiped, CasaMotion.panelSettles) { offset, speed -> swipedAway(offset, speed, width, fastEnough).also { away -> if (away) close() } }
    }
    LaunchedEffect(visible) { if (visible) swiped.snapTo(false) }
    if (visible) BackHandler(onBack = onClose)
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(CasaMotion.panelSlides),
        exit = fadeOut(CasaMotion.panelSlides),
        modifier = Modifier.fillMaxSize(),
    ) {
        val slide by transition.animateFloat(transitionSpec = { CasaMotion.panelSlides }, label = "panelSlide") {
            if (it == EnterExitState.Visible) 0f else 1f
        }
        Box(modifier = Modifier.fillMaxSize()) {
            val away = { width * slide + swiped.requireOffset() }
            /* Only beside the panel, reaching under its rounded corners and following it while it slides: under the
               opaque panel it would be drawn for nothing. */
            val scrim = CasaTheme.colors.scrim
            val corner = CasaTheme.spec.shapes.panelDp.dp
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth()
                    .padding(end = layout.panelWidth)
                    .drawBehind { drawRect(scrim, size = size.copy(width = size.width + away() + corner.toPx())) }
                    .pointerInput(Unit) { detectTapGestures { if (open) close() } },
            )
            ThemedSurface(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .fillMaxHeight()
                    .width(layout.panelWidth)
                    .layout { measurable, constraints ->
                        val placeable = measurable.measure(constraints)
                        layout(placeable.width, placeable.height) { placeable.place(away().roundToInt(), 0) }
                    }
                    .anchoredDraggable(swiped, Orientation.Horizontal, enabled = visible && !layout.television, flingBehavior = settling),
            ) {
                body(
                    transition.currentState == EnterExitState.PreEnter,
                    Modifier
                        .fillMaxSize()
                        .padding(start = CasaSpace.large, end = layout.textEdges.end, top = layout.edges.top)
                        .windowInsetsPadding(panelFloor(layout.edges.bottom, WindowInsets.ime, layout.television)),
                )
            }
        }
    }
}
