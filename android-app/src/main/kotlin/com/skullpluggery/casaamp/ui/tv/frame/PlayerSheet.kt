/*
 * Contains parts adapted from Mochy Music (https://github.com/realidkroo/Mochy-Music),
 * licensed under the GNU General Public License, version 3. Changed for CasaAmp, 2026.
 */
package com.skullpluggery.casaamp.ui.tv.frame

import androidx.activity.OnBackPressedCallback
import androidx.activity.OnBackPressedDispatcher
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.AnchoredDraggableState
import androidx.compose.foundation.gestures.DraggableAnchors
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import com.skullpluggery.casaamp.theme.CarriedBackdrop
import com.skullpluggery.casaamp.core.diagnostics.PlayerLayerFacts
import com.skullpluggery.casaamp.theme.CasaMotion
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.LocalEffects
import com.skullpluggery.casaamp.theme.SoftOutline
import com.skullpluggery.casaamp.ui.common.HandleBentBy
import com.skullpluggery.casaamp.ui.common.LocalWindowLayout
import com.skullpluggery.casaamp.ui.common.handleBend
import com.skullpluggery.casaamp.ui.common.held
import com.skullpluggery.casaamp.ui.common.settleAt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch

private val corner = 20.dp

/* How far down the sheet has its whole edge, as a part of its height. */
private const val EDGE_BY = 0.08f
private const val PAGE_DIM = 0.4f
private const val FRAMES_TO_GET_READY = 3

/* Now playing: a sheet over the page it was opened from. That page stays as it is under it, so
   it is there from the first moment the sheet is pulled down. */
@Stable
class PlayerSheet(open: Boolean, private val scope: CoroutineScope) {
    var open by mutableStateOf(open)
        private set

    /* How far down it is, as a part of its height. */
    private val down = AnchoredDraggableState(open, DraggableAnchors { true at 0f; false at 1f })
    private var letGoAt = 0f
    private var held by mutableStateOf(false)

    /* The compact player, while the page in front shows it, and the place it had when the sheet began to move out of it or
       back into it. Without one the sheet comes up whole and goes down whole. */
    internal var compact by mutableStateOf<Rect?>(null)
    internal var from by mutableStateOf<Rect?>(null)
        private set

    val covers by derivedStateOf { offset <= 0f }
    /* Open, or all the way up under a finger; not once that has pulled it all the way down. */
    val inFront by derivedStateOf { offset < 1f && (this.open || covers) }
    val gone by derivedStateOf { !this.open && !held && offset >= 1f }
    internal val offset: Float get() = down.requireOffset()

    internal val layer: PlayerLayerFacts get() = PlayerLayerFacts(open, offset, held, moves = down.isAnimationRunning)

    /* Asked for or away, or taken by a finger, and still where it was. */
    internal val setsOut: Boolean get() = held || offset == if (this.open) 1f else 0f

    suspend fun settle(open: Boolean, motion: Boolean) {
        this.open = open
        if (atRest) from = compact.takeIf { motion }
        val speed = letGoAt
        letGoAt = 0f
        /* What it becomes is composed and laid out first: as part of the first frames of the motion it would make them late, and
           what is on its way would jump. */
        glide(speed, motion) { if (motion && setsOut) repeat(FRAMES_TO_GET_READY) { withFrameNanos { } } }
    }

    /* It goes on when what the finger was on is no longer there. */
    internal fun inTurn(move: suspend PlayerSheet.() -> Unit) {
        scope.launch(start = CoroutineStart.UNDISPATCHED) { move() }
    }

    /* The finger's place went from under it. */
    internal suspend fun dropped(motion: Boolean) {
        if (!held) return
        held = false
        glide(0f, motion)
    }

    private val atRest get() = offset == 0f || offset == 1f

    /* The way a finger moves it, in pixels: to the compact player where that is at the bottom, else down the window. */
    internal fun way(height: Float): Float = compactBelow(height)?.top ?: height

    private fun compactBelow(height: Float) = compact?.takeIf { it.top > height / 2 }

    /* `height` is the window's. Down into a compact player at the top a finger could not pull it. */
    internal fun taken(height: Float, motion: Boolean = true) {
        held = true
        down.held(scope)
        if (atRest) from = compactBelow(height).takeIf { motion }
    }

    internal fun pull(by: Float) {
        if (open) down.dispatchRawDelta(by)
    }

    /* `speed` is in ways a second. `leave` says whether it may go; else it springs back. A finger that caught it on its way down
       stopped it there, so it is sent on: left there it would lie over the bar and take every touch on that. */
    internal suspend fun letGo(speed: Float, fast: Float, far: Float, motion: Boolean, leave: () -> Boolean) {
        held = false
        if (!open) return glide(0f, motion)
        letGoAt = speed
        if (pulledAway(offset, speed, fast, far) && leave()) return
        letGoAt = 0f
        glide(speed, motion)
    }

    /* Out of the compact player, by a finger on that. */
    internal fun pullOut(by: Float) {
        if (!open) down.dispatchRawDelta(by)
    }

    internal suspend fun letGoOut(speed: Float, fast: Float, far: Float, motion: Boolean, enter: () -> Unit) {
        held = false
        if (open) return glide(0f, motion)
        if (pulledAway(1f - offset, -speed, fast, far)) {
            letGoAt = speed
            return enter()
        }
        glide(speed, motion)
    }

    private suspend fun glide(speed: Float, motion: Boolean, ready: suspend () -> Unit = {}) {
        val left = (if (open) 0f else 1f) - offset
        down.settleAt(open, CasaMotion.sheetSettles(sheetPace(left, speed)).takeIf { motion }, speed, ready)
    }
}

/* As quick as the finger that let it go toward its place, so it neither overshoots nor stalls. */
internal fun sheetPace(distance: Float, speed: Float): Float {
    val toward = if (distance == 0f) 0f else speed / distance
    return toward.coerceIn(CasaMotion.SHEET_PACE, CasaMotion.SHEET_FASTEST_PACE)
}

/* How much of its edge, the corner and the line around it, the sheet has: none where it fills the window. */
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

    /* Added last it comes before the page's handlers, and the player's, added later, come before it. A player that a finger
       pulled out, or that was still leaving, has added its own already: this one would close it with the lyrics or the looks
       open over it. */
    fun take(playerThere: Boolean = false) {
        leave()
        if (!playerThere) dispatcher.addCallback(callback)
    }

    fun leave() {
        callback.remove()
    }
}

/* Fast enough, the finger's direction decides, else how far it went. All in ways, and ways a second. */
internal fun pulledAway(offset: Float, speed: Float, fast: Float, far: Float): Boolean = offset > 0f && speed > -fast && (speed > fast || offset > far)

private val LocalPlayerSheet = staticCompositionLocalOf<PlayerSheet?> { null }

@Composable
fun rememberPlayerSheet(open: Boolean): PlayerSheet {
    val scope = rememberCoroutineScope()
    val sheet = remember { PlayerSheet(open, scope) }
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
    val growth = LocalPlayerGrowth.current ?: return
    val text = CasaTheme.colors.text
    CompositionLocalProvider(LocalPlayerSheet provides sheet) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    if (sheet.from != null) {
                        /* Asked for, and not yet on its way out of the bar. */
                        if (!growth.moving && growth.open == 0f) alpha = 0f
                        return@graphicsLayer
                    }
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
                    if (edge > 0f && sheet.from == null) outline(text, edge)
                }
                .focusProperties { onExit = { if (sheet.open && !panelOpen()) cancelFocusChange() } }
                .focusGroup(),
        ) {
            Box(modifier = with(growth) { Modifier.fillMaxSize().container(player = true) }.barColored(growth)) {
                Box(modifier = Modifier.fillMaxSize().holdsVolumeLine().graphicsLayer { alpha = if (growth.moving) playerCome(growth.open) else 1f }) { CarriedBackdrop(player) }
            }
        }
    }
}

/* Half of it is cut off with the corners. The sheet's bottom is below the window. */
private fun DrawScope.outline(text: Color, edge: Float) = drawRoundRect(
    color = SoftOutline.color(text, strength = edge),
    size = size.copy(height = size.height + corner.toPx()),
    cornerRadius = CornerRadius(corner.toPx() * edge),
    style = Stroke(SoftOutline.width.toPx() * 2),
)

/* How much of an arrow the player's handle is: a pill until the sheet has come up, and an arrow on its way down. */
@Composable
internal fun playerHandleBend(): () -> Float {
    val sheet = LocalPlayerSheet.current
    val height = with(LocalDensity.current) { LocalWindowLayout.current.height.toPx() }
    val bentBy = with(LocalDensity.current) { HandleBentBy.toPx() }
    var cameUp by remember(sheet) { mutableStateOf(false) }
    LaunchedEffect(sheet) { if (sheet != null) snapshotFlow { sheet.offset }.collect { cameUp = it <= 0f || cameUp && it < 1f } }
    if (sheet == null || !LocalEffects.current.motion) return { 0f }
    return { if (cameUp) handleBend(sheet.offset * sheet.way(height), rest = 0f, bentBy) else 0f }
}

/* Where a finger pulls the sheet down, to leave now playing as Back does. */
@Composable
fun Modifier.pulledDown(leave: () -> Boolean): Modifier {
    val sheet = LocalPlayerSheet.current ?: return this
    val height = with(LocalDensity.current) { LocalWindowLayout.current.height.toPx() }
    val fast = with(LocalDensity.current) { CasaMotion.sheetFling.toPx() }
    val far = with(LocalDensity.current) { CasaMotion.sheetTravel.toPx() }
    val motion = LocalEffects.current.motion
    DisposableEffect(sheet) { onDispose { sheet.inTurn { dropped(motion) } } }
    return draggable(
        orientation = Orientation.Vertical,
        state = rememberDraggableState { by -> sheet.pull(by / sheet.way(height)) },
        onDragStarted = { sheet.taken(height, motion) },
        onDragStopped = { speed -> sheet.way(height).let { way -> sheet.inTurn { letGo(speed / way, fast / way, far / way, motion, leave) } } },
    )
}

/* Where a finger pulls now playing up out of a compact player at the bottom. */
@Composable
internal fun Modifier.pulledOut(sheet: PlayerSheet?, enter: () -> Unit): Modifier {
    if (sheet == null || !LocalWindowLayout.current.sectionsBelow) return this
    val height = with(LocalDensity.current) { LocalWindowLayout.current.height.toPx() }
    val fast = with(LocalDensity.current) { CasaMotion.sheetFling.toPx() }
    val far = with(LocalDensity.current) { CasaMotion.sheetTravel.toPx() }
    val motion = LocalEffects.current.motion
    DisposableEffect(sheet) { onDispose { sheet.inTurn { dropped(motion) } } }
    return draggable(
        orientation = Orientation.Vertical,
        state = rememberDraggableState { by -> sheet.pullOut(by / sheet.way(height)) },
        onDragStarted = { sheet.taken(height, motion) },
        onDragStopped = { speed -> sheet.way(height).let { way -> sheet.inTurn { letGoOut(speed / way, fast / way, far / way, motion, enter) } } },
    )
}
