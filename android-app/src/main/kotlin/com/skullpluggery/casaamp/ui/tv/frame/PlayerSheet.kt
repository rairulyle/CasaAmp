package com.skullpluggery.casaamp.ui.tv.frame

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import com.skullpluggery.casaamp.theme.CarriedBackdrop
import com.skullpluggery.casaamp.theme.LocalEffects
import com.skullpluggery.casaamp.ui.common.DISMISS_FRACTION
import com.skullpluggery.casaamp.ui.common.LocalWindowLayout
import com.skullpluggery.casaamp.ui.common.dismissSpeed
import kotlinx.coroutines.launch

/* Settles in about half a second, without a bounce. */
private const val STIFFNESS = 187f
private const val SETTLED = 0.0005f

/* Now playing on a device used by touch: a sheet over the page it was opened from. That page stays as it is under it, so
   it is there from the first moment the sheet is pulled down. */
@Stable
class PlayerSheet(open: Boolean) {
    var open by mutableStateOf(open)
        private set

    /* How far down it is, as a part of its height. */
    private val down = Animatable(if (open) 0f else 1f).apply { updateBounds(0f, 1f) }
    private var letGoAt = 0f

    val covers by derivedStateOf { down.value <= 0f }
    val gone by derivedStateOf { !this.open && down.value >= 1f }
    internal val offset: Float get() = down.value

    suspend fun settle(open: Boolean, motion: Boolean) {
        this.open = open
        val speed = letGoAt
        letGoAt = 0f
        glide(speed, motion)
    }

    internal suspend fun pull(by: Float) {
        if (open) down.snapTo(down.value + by)
    }

    /* `speed` is in heights a second. */
    internal suspend fun letGo(speed: Float, fast: Float, motion: Boolean, onAway: () -> Unit) {
        if (!open) return
        if (pulledAway(down.value, speed, fast)) {
            letGoAt = speed
            onAway()
        } else {
            glide(speed, motion)
        }
    }

    private suspend fun glide(speed: Float, motion: Boolean) {
        val target = if (open) 0f else 1f
        if (motion) down.animateTo(target, spring(stiffness = STIFFNESS, visibilityThreshold = SETTLED), initialVelocity = speed) else down.snapTo(target)
    }
}

/* Both speeds are in heights a second. */
internal fun pulledAway(offset: Float, speed: Float, fast: Float): Boolean = offset > DISMISS_FRACTION || offset > 0f && speed > fast

private val LocalPlayerSheet = staticCompositionLocalOf<PlayerSheet?> { null }

@Composable
fun rememberPlayerSheet(open: Boolean): PlayerSheet {
    val sheet = remember { PlayerSheet(open) }
    val motion = LocalEffects.current.motion
    LaunchedEffect(open) { sheet.settle(open, motion) }
    return sheet
}

/* The page under the sheet: not drawn where nothing of it shows, and out of reach while the sheet is open. */
fun Modifier.underPlayer(sheet: PlayerSheet): Modifier = this
    .drawWithContent { if (!sheet.covers) drawContent() }
    .then(if (sheet.open) Modifier.clearAndSetSemantics { } else Modifier)

@Composable
fun PlayerSheetHost(sheet: PlayerSheet, player: @Composable () -> Unit) {
    if (sheet.gone) return
    CompositionLocalProvider(LocalPlayerSheet provides sheet) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { translationY = sheet.offset * size.height }
                .focusProperties { onExit = { if (sheet.open) cancelFocusChange() } }
                .focusGroup(),
        ) { CarriedBackdrop(player) }
    }
}

/* Where a finger pulls the sheet down, to leave now playing as Back does. */
@Composable
fun Modifier.pulledDown(onAway: () -> Unit): Modifier {
    val sheet = LocalPlayerSheet.current ?: return this
    val height = with(LocalDensity.current) { LocalWindowLayout.current.height.toPx() }
    val fast = with(LocalDensity.current) { dismissSpeed.toPx() } / height
    val scope = rememberCoroutineScope()
    val motion = LocalEffects.current.motion
    return draggable(
        orientation = Orientation.Vertical,
        state = rememberDraggableState { by -> scope.launch { sheet.pull(by / height) } },
        onDragStopped = { speed -> sheet.letGo(speed / height, fast, motion, onAway) },
    )
}
