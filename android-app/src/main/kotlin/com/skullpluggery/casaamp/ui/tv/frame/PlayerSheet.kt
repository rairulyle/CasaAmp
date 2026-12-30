/*
 * Contains code adapted from Mochy Music (https://github.com/realidkroo/Mochy-Music), commit
 * 7fdce1d79c68f3be92aa0673cb66480d93a27218, file app/src/main/kotlin/com/mochyy/mochymusic/ui/component/BottomSheet.kt
 * (the sheet's corner and the hairline around it, and how soon they go at the end of its way), licensed under the GNU
 * General Public License, version 3. Changed for CasaAmp: they come as the open player is pulled down, and the page under
 * it is dimmed.
 */
package com.skullpluggery.casaamp.ui.tv.frame

import androidx.activity.OnBackPressedCallback
import androidx.activity.OnBackPressedDispatcher
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import com.skullpluggery.casaamp.theme.CarriedBackdrop
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.LocalEffects
import com.skullpluggery.casaamp.ui.common.DISMISS_FRACTION
import com.skullpluggery.casaamp.ui.common.LocalWindowLayout
import com.skullpluggery.casaamp.ui.common.dismissSpeed
import kotlinx.coroutines.launch

/* Settles in about half a second, without a bounce. */
private const val STIFFNESS = 187f
private const val SETTLED = 0.0005f

private val corner = 20.dp

/* How far down the sheet has its whole edge, as a part of its height. */
private const val EDGE_BY = 0.08f
private const val PAGE_DIM = 0.4f

/* Now playing: a sheet over the page it was opened from. That page stays as it is under it, so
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

    /* `speed` is in heights a second. `leave` says whether it may go; else it springs back. */
    internal suspend fun letGo(speed: Float, fast: Float, motion: Boolean, leave: () -> Boolean) {
        if (!open) return
        letGoAt = speed
        if (pulledAway(down.value, speed, fast) && leave()) return
        letGoAt = 0f
        glide(speed, motion)
    }

    private suspend fun glide(speed: Float, motion: Boolean) {
        val target = if (open) 0f else 1f
        if (motion) down.animateTo(target, spring(stiffness = STIFFNESS, visibilityThreshold = SETTLED), initialVelocity = speed) else down.snapTo(target)
    }
}

/* How much of its edge, the corner and the hairline, the sheet has: none where it fills the window. */
internal fun sheetEdge(offset: Float): Float = (offset / EDGE_BY).coerceIn(0f, 1f)

/* The page under it, often on the same backdrop, is darker the more the sheet covers. */
internal fun pageDim(offset: Float): Float = PAGE_DIM * (1f - offset)

/* Takes Back from the moment the sheet is asked for. The player's own handler comes only with the sheet, some frames later,
   and until then Back would be the page's. */
internal class OpeningBack(private val dispatcher: OnBackPressedDispatcher, private val onBack: () -> Unit) {
    private val callback = object : OnBackPressedCallback(enabled = true) {
        override fun handleOnBackPressed() {
            leave()
            onBack()
        }
    }

    /* Added last it comes before the page's handlers, and the player's, added later, come before it. */
    fun take() {
        leave()
        dispatcher.addCallback(callback)
    }

    fun leave() {
        callback.remove()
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
    .drawWithContent {
        if (sheet.covers) return@drawWithContent
        drawContent()
        if (!sheet.gone) drawRect(Color.Black, alpha = pageDim(sheet.offset))
    }
    .then(if (sheet.open) Modifier.clearAndSetSemantics { } else Modifier)

/* Focus stays in it while it is open, and leaves only for a panel over it. */
@Composable
fun PlayerSheetHost(sheet: PlayerSheet, panelOpen: () -> Boolean, player: @Composable () -> Unit) {
    if (sheet.gone) return
    val outline = CasaTheme.colors.outline
    CompositionLocalProvider(LocalPlayerSheet provides sheet) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    translationY = sheet.offset * size.height
                    val edge = sheetEdge(sheet.offset)
                    if (edge > 0f) {
                        shape = RoundedCornerShape(topStart = corner * edge, topEnd = corner * edge)
                        clip = true
                    }
                }
                .drawWithContent {
                    drawContent()
                    val edge = sheetEdge(sheet.offset)
                    if (edge > 0f) hairline(outline, edge)
                }
                .focusProperties { onExit = { if (sheet.open && !panelOpen()) cancelFocusChange() } }
                .focusGroup(),
        ) { CarriedBackdrop(player) }
    }
}

/* Half of it is cut off with the corners. The sheet's bottom is below the window. */
private fun DrawScope.hairline(color: Color, edge: Float) = drawRoundRect(
    color = color,
    size = size.copy(height = size.height + corner.toPx()),
    cornerRadius = CornerRadius(corner.toPx() * edge),
    alpha = edge,
    style = Stroke(CasaSpace.hairline.toPx() * 2),
)

/* Where a finger pulls the sheet down, to leave now playing as Back does. */
@Composable
fun Modifier.pulledDown(leave: () -> Boolean): Modifier {
    val sheet = LocalPlayerSheet.current ?: return this
    val height = with(LocalDensity.current) { LocalWindowLayout.current.height.toPx() }
    val fast = with(LocalDensity.current) { dismissSpeed.toPx() } / height
    val scope = rememberCoroutineScope()
    val motion = LocalEffects.current.motion
    return draggable(
        orientation = Orientation.Vertical,
        state = rememberDraggableState { by -> scope.launch { sheet.pull(by / height) } },
        onDragStopped = { speed -> sheet.letGo(speed / height, fast, motion, leave) },
    )
}
