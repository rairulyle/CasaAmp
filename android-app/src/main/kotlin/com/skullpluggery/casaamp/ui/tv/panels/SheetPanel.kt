package com.skullpluggery.casaamp.ui.tv.panels

import android.view.KeyEvent
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import com.skullpluggery.casaamp.core.diagnostics.SheetFacts
import com.skullpluggery.casaamp.mediaSessionKeys
import com.skullpluggery.casaamp.theme.CasaMotion
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.LocalEffects
import com.skullpluggery.casaamp.theme.sheetEdge
import com.skullpluggery.casaamp.ui.common.HandleBentBy
import com.skullpluggery.casaamp.ui.common.HandsOnKeys
import com.skullpluggery.casaamp.ui.common.KeyboardRoom
import com.skullpluggery.casaamp.ui.common.LocalWindowLayout
import com.skullpluggery.casaamp.ui.common.PlaybackMessage
import com.skullpluggery.casaamp.ui.common.byTouch
import com.skullpluggery.casaamp.ui.common.drawHandle
import com.skullpluggery.casaamp.ui.common.handleBend
import com.skullpluggery.casaamp.ui.tv.frame.LocalFrame
import com.skullpluggery.casaamp.ui.tv.frame.LocalVolumeTravel
import com.skullpluggery.casaamp.ui.tv.frame.MessageChip
import com.skullpluggery.casaamp.ui.tv.frame.recordsTouches
import com.skullpluggery.casaamp.volumeKeyOf
import kotlin.math.abs
import kotlinx.coroutines.flow.collectLatest

/* The pills that lie over an open sheet: it is a window of its own and covers those of the page. */
internal val LocalSheetPills = compositionLocalOf<@Composable () -> Unit> { {} }

private val handleLength = 32.dp
private val handleThickness = 4.dp
private const val FRAMES_AT_REST = 5
private val activityKeys = volumeKeyOf.keys + mediaSessionKeys + KeyEvent.KEYCODE_SEARCH

/* The platform's modal bottom sheet, there until it has gone down again. */
@Composable
internal fun SheetPanel(visible: Boolean, whole: Boolean, message: PlaybackMessage?, onClose: () -> Unit, body: @Composable (comes: Boolean, modifier: Modifier) -> Unit) {
    var there by remember { mutableStateOf(false) }
    if (visible || there) Sheet(visible, whole, message, onClose, onThere = { there = it }, body)
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun Sheet(visible: Boolean, whole: Boolean, message: PlaybackMessage?, onClose: () -> Unit, onThere: (Boolean) -> Unit, body: @Composable (comes: Boolean, modifier: Modifier) -> Unit) {
    val layout = LocalWindowLayout.current
    /* A sheet that is halfway up does not rise for the focus, which would go on below the window. And what the focus scrolls
       would count as a finger's drag, and leave the sheet where that put it. */
    val byKeys = !byTouch()
    val skipsHalf = remember { whole || byKeys || layout.panelRisesWhole }
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = skipsHalf)
    var opened by remember { mutableStateOf(false) }
    LaunchedEffect(visible) {
        if (visible) {
            onThere(true)
            if (opened) state.show()
            opened = true
        } else {
            state.hide()
            onThere(false)
        }
    }
    val frame = LocalFrame.current
    DisposableEffect(frame, state) {
        val facts = { SheetFacts(placeOf(state.currentValue), moves = state.isAnimationRunning) }
        frame.sheets += facts
        onDispose { frame.sheets -= facts }
    }
    var height by remember { mutableIntStateOf(0) }
    val bend = rememberBend(state) { height }
    val dragsEnd = rememberDragsEnd(state) { height }
    ModalBottomSheet(
        onDismissRequest = onClose,
        modifier = Modifier.onSizeChanged { height = it.height },
        sheetState = state,
        sheetMaxWidth = layout.panelWidth,
        sheetGesturesEnabled = !byKeys,
        shape = CasaTheme.shapes.sheet,
        containerColor = CasaTheme.colors.surface,
        contentColor = CasaTheme.colors.text,
        scrimColor = CasaTheme.colors.scrim,
        dragHandle = {
            val color = CasaTheme.colors.textSecondary
            BottomSheetDefaults.DragHandle(dragsEnd.drawWithContent { drawHandle(color, handleLength, handleThickness, bend.value) }, handleLength, handleThickness)
        },
        contentWindowInsets = { BottomSheetDefaults.modalWindowInsets.union(WindowInsets(bottom = layout.edges.bottom)) },
    ) {
        HandsOnKeys(activityKeys)
        /* What is typed in would stay behind the keyboard: the platform's sheet does not rise for it. */
        val typing = WindowInsets.isImeVisible
        LaunchedEffect(typing) { if (typing) state.expand() }
        SheetPills(message.takeIf { visible })
        Box(modifier = Modifier.weight(1f, fill = false).recordsTouches { "a sheet" }.then(dragsEnd).sheetEdge(top = state::requireOffset)) {
            body(visible && state.currentValue == SheetValue.Hidden, Modifier.fillMaxWidth().padding(start = layout.sheetSides.start, end = layout.sheetSides.end))
        }
        KeyboardRoom()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
private fun placeOf(value: SheetValue) = when (value) {
    SheetValue.Hidden -> "hidden"
    SheetValue.PartiallyExpanded -> "half up"
    SheetValue.Expanded -> "up"
}

/* Works around the platform (foundation 1.13): a sheet whose height changes while a finger moves it or has just let go, as by its
   own room for the status bar, counts as animated from then on, and an animated sheet takes every touch for itself. It can also
   come to rest beside its place. Only an animation to a place ends that, so a sheet that rests so, with no finger on it, goes
   to the nearest. What this returns goes on what a finger can move the sheet by. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun rememberDragsEnd(state: SheetState, height: () -> Int): Modifier {
    val window = with(LocalDensity.current) { LocalWindowLayout.current.height.toPx() }
    var held by remember { mutableStateOf(false) }
    LaunchedEffect(state, window) {
        snapshotFlow { if (!held && state.isAnimationRunning && state.currentValue != SheetValue.Hidden) state.requireOffset() else null }.collectLatest { offset ->
            if (offset == null) return@collectLatest
            repeat(FRAMES_AT_REST) { withFrameNanos {} }
            val away = { place: SheetValue -> abs(offset - sheetRest(place, window, height())) }
            if (state.hasPartiallyExpandedState && away(SheetValue.PartiallyExpanded) < away(SheetValue.Expanded)) state.partialExpand() else state.expand()
        }
    }
    return Modifier.pointerInput(Unit) {
        awaitEachGesture {
            try {
                do {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    held = event.changes.any { it.pressed }
                } while (held)
            } finally {
                held = false
            }
        }
    }
}

/* The platform's handle does not change. Where the sheet belongs is the place it was last in, or the one it is on its way to, so
   that the handle is an arrow only on the way down. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun rememberBend(state: SheetState, height: () -> Int): State<Float> {
    val motion = LocalEffects.current.motion
    val window = with(LocalDensity.current) { LocalWindowLayout.current.height.toPx() }
    val bentBy = with(LocalDensity.current) { HandleBentBy.toPx() }
    val bend = remember(state) { Animatable(0f) }
    LaunchedEffect(state, window, bentBy, motion) {
        snapshotFlow {
            val place = state.targetValue.takeIf { state.isAnimationRunning && it != SheetValue.Hidden } ?: state.currentValue
            if (!motion || state.currentValue == SheetValue.Hidden) 0f else handleBend(state.requireOffset(), sheetRest(place, window, height()), bentBy)
        }.collectLatest { bend.animateTo(it, CasaMotion.handleBends) }
    }
    return bend.asState()
}

@OptIn(ExperimentalMaterial3Api::class)
internal fun sheetRest(place: SheetValue, window: Float, height: Int): Float = window - if (place == SheetValue.PartiallyExpanded) minOf(height.toFloat(), window / 2) else height.toFloat()

/* At the bottom of the window however far the sheet is up, and like every message without a place of its own in what it covers. */
@Composable
private fun SheetPills(message: PlaybackMessage?) {
    val layout = LocalWindowLayout.current
    val bottom = with(LocalDensity.current) { (layout.height - layout.edges.bottom).roundToPx() }
    Popup(popupPositionProvider = remember(bottom) { AtBottom(bottom) }) {
        CompositionLocalProvider(LocalVolumeTravel provides null) {
            Column(Modifier.widthIn(max = layout.width - layout.edges.start - layout.edges.end), horizontalAlignment = Alignment.CenterHorizontally) {
                MessageChip(message)
                LocalSheetPills.current()
            }
        }
    }
}

/* A popup is told of a window without the system's bars, under which the sheet's reaches. */
private class AtBottom(private val bottom: Int) : PopupPositionProvider {
    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize) =
        IntOffset((windowSize.width - popupContentSize.width) / 2, bottom - popupContentSize.height)
}
