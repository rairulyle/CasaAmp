/*
 * Contains an arrangement adapted from Mochy Music (https://github.com/realidkroo/Mochy-Music), commit
 * 7fdce1d79c68f3be92aa0673cb66480d93a27218, file
 * app/src/main/kotlin/com/mochyy/mochymusic/ui/player/PlayerExpandMenuOverlay.kt (a column of named round buttons that
 * rises from the chevron one after the other over the dimmed player, on the side of the screen the chevron is on),
 * licensed under the GNU General Public License, version 3. Changed for CasaAmp: written anew, with its own actions,
 * placed wherever the window has room for it, and worked by keys as well.
 */
package com.skullpluggery.casaamp.ui.tv.nowplaying

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Transition
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Celebration
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.LibraryAdd
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.playback.MoreAction
import com.skullpluggery.casaamp.core.playback.SleepTimer
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.ui.common.CasaSurface
import com.skullpluggery.casaamp.ui.common.LocalWindowLayout
import com.skullpluggery.casaamp.ui.common.MenuAnchor
import com.skullpluggery.casaamp.ui.common.PlaylistChoice
import com.skullpluggery.casaamp.ui.common.TouchTarget
import com.skullpluggery.casaamp.ui.common.theme.CasaFocus
import com.skullpluggery.casaamp.ui.common.theme.InitialFocusEffect
import com.skullpluggery.casaamp.ui.common.theme.tryRequestFocus
import kotlin.math.roundToInt

private const val DIM = 0.92f
private const val RISE_MILLIS = 260
private const val LEAVE_MILLIS = 160
private const val STEP_MILLIS = 30
private const val START_SCALE = 0.8f
private val riseBy = 24.dp
private val circleSize = 40.dp
private val circleIconSize = 22.dp
private val circleRoom = (TouchTarget - circleSize) / 2
private val menuGap = CasaSpace.small

@Stable
internal class MoreMenu {
    var open by mutableStateOf(false)
    var anchor by mutableStateOf(Rect.Zero)
    val focus = FocusRequester()
    val firstFocus = FocusRequester()
}

/* These show their new state in place, so the menu stays for the next press. */
internal val MoreAction.keepsMenu: Boolean
    get() = when (this) {
        MoreAction.SHUFFLE, MoreAction.REPEAT, MoreAction.SLEEP_TIMER, MoreAction.LYRICS -> true
        MoreAction.SPEAKER, MoreAction.QUEUE, MoreAction.ADD_TO_PLAYLIST, MoreAction.AUDIO_PATH, MoreAction.PARTY -> false
    }

/* Above what opened it, or under it, whichever holds it; else as near as the window allows, over what opened it. */
internal fun moreMenuTop(anchorTop: Int, anchorBottom: Int, height: Int, top: Int, bottom: Int, gap: Int): Int = when {
    anchorTop - gap - height >= top -> anchorTop - gap - height
    anchorBottom + gap + height <= bottom -> anchorBottom + gap
    else -> (anchorTop - gap - height).coerceIn(top, maxOf(top, bottom - height))
}

internal class MoreState(
    val speakerName: String,
    val modes: PlaybackModes?,
    val lyrics: LyricsShown,
    val sleepTimer: SleepTimer,
    val playingItem: MediaItem?,
    val playlists: PlaylistChoice,
)

@Composable
internal fun MoreActions(menu: MoreMenu, actions: List<MoreAction>, state: MoreState, onAction: (MoreAction) -> Unit) {
    if (menu.open) BackHandler { menu.open = false }
    var opened by remember { mutableStateOf(false) }
    LaunchedEffect(menu.open) {
        if (opened && !menu.open) menu.focus.tryRequestFocus()
        opened = menu.open
    }
    AnimatedVisibility(visible = menu.open, enter = EnterTransition.None, exit = ExitTransition.None, modifier = Modifier.fillMaxSize()) {
        /* One whose last press made it useless stays until the menu is opened again: nothing moves under the finger. */
        val listed = remember(state.playingItem?.uri) { actions }
        val dim by transition.animateFloat(transitionSpec = { tween(RISE_MILLIS) }, label = "moreDim") { if (it == EnterExitState.Visible) DIM else 0f }
        val background = CasaTheme.colors.background
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawBehind { drawRect(background, alpha = dim) }
                .pointerInput(menu) { detectTapGestures { menu.open = false } }
                .draggable(rememberDraggableState { }, Orientation.Vertical, onDragStopped = { menu.open = false }),
        )
        Placed(menu) { atStart ->
            listed.forEachIndexed { index, action ->
                val risen = Modifier.risen(transition, listed.size - 1 - index)
                if (index == 0) InitialFocusEffect { menu.firstFocus.tryRequestFocus() }
                val modifier = risen.then(if (index == 0) Modifier.focusRequester(menu.firstFocus) else Modifier)
                if (action == MoreAction.ADD_TO_PLAYLIST && state.playingItem != null) {
                    MenuAnchor(addToPlaylist(state.playingItem, state.playlists) { menu.open = false }, staysVisible = true) { open -> MoreRow(faceOf(action, state), atStart, open, modifier) }
                } else {
                    MoreRow(
                        face = faceOf(action, state),
                        atStart = atStart,
                        onClick = {
                            if (!action.keepsMenu) menu.open = false
                            onAction(action)
                        },
                        modifier = modifier,
                    )
                }
            }
        }
    }
}

@Composable
private fun faceOf(action: MoreAction, state: MoreState): ActionFace = when (action) {
    MoreAction.SPEAKER -> ActionFace(Icons.Rounded.Speaker, state.speakerName)
    MoreAction.QUEUE -> ActionFace(Icons.AutoMirrored.Rounded.QueueMusic, stringResource(R.string.action_queue))
    MoreAction.SHUFFLE -> shuffleFace(state.modes?.shuffle == true)
    MoreAction.REPEAT -> faceOf(state.modes?.repeat)
    MoreAction.SLEEP_TIMER -> faceOf(state.sleepTimer)
    MoreAction.ADD_TO_PLAYLIST -> ActionFace(Icons.Rounded.LibraryAdd, stringResource(R.string.action_add_to_playlist))
    MoreAction.LYRICS -> faceOf(state.lyrics)
    MoreAction.AUDIO_PATH -> ActionFace(Icons.Rounded.GraphicEq, stringResource(R.string.audio_path_title))
    MoreAction.PARTY -> ActionFace(Icons.Rounded.Celebration, stringResource(R.string.party_title))
}

@Composable
private fun Modifier.risen(transition: Transition<EnterExitState>, order: Int): Modifier {
    val shown by transition.animateFloat(
        transitionSpec = { if (targetState == EnterExitState.Visible) tween(RISE_MILLIS, order * STEP_MILLIS, FastOutSlowInEasing) else tween(LEAVE_MILLIS) },
        label = "moreRow",
    ) { if (it == EnterExitState.Visible) 1f else 0f }
    return graphicsLayer {
        alpha = shown
        translationY = (1f - shown) * riseBy.toPx()
        scaleX = START_SCALE + (1f - START_SCALE) * shown
        scaleY = scaleX
    }
}

@Composable
private fun Placed(menu: MoreMenu, rows: @Composable (atStart: Boolean) -> Unit) {
    val layout = LocalWindowLayout.current
    val edges = layout.edges
    /* Not the layout's own, which counts the lyrics' card as the system's. */
    val bars = WindowInsets.systemBars
    val leftToRight = LocalLayoutDirection.current == LayoutDirection.Ltr
    Layout(
        content = {
            val density = LocalDensity.current
            val atLeft = menu.anchor.center.x < with(density) { layout.width.toPx() } / 2
            val atStart = atLeft == leftToRight
            Column(
                modifier = Modifier
                    .focusProperties { onExit = { if (menu.open) cancelFocusChange() } }
                    .focusGroup()
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = if (atStart) Alignment.Start else Alignment.End,
            ) { rows(atStart) }
            TouchButton(
                icon = Icons.Rounded.ExpandLess,
                label = stringResource(R.string.panel_close),
                onClick = { menu.open = false },
                size = with(density) { DpSize(menu.anchor.width.toDp(), menu.anchor.height.toDp()) },
                iconSize = circleIconSize,
                modifier = Modifier.focusProperties { canFocus = false },
                iconModifier = Modifier.rotate(180f),
            )
        },
        modifier = Modifier.fillMaxSize(),
    ) { (column, close), constraints ->
        val top = layout.insets.top.roundToPx()
        val bottom = constraints.maxHeight - bars.getBottom(this)
        val side = maxOf(edges.start, edges.end).roundToPx()
        val placed = column.measure(Constraints(maxWidth = constraints.maxWidth - side * 2, maxHeight = bottom - top))
        val chevron = close.measure(Constraints())
        val anchor = menu.anchor
        val y = moreMenuTop(anchor.top.roundToInt(), anchor.bottom.roundToInt(), placed.height, top, bottom, menuGap.roundToPx())
        val covers = y < anchor.bottom && y + placed.height > anchor.top
        val toCircle = (circleRoom + circleSize / 2).roundToPx()
        val x = if (anchor.center.x < constraints.maxWidth / 2f) anchor.center.x.roundToInt() - toCircle else anchor.center.x.roundToInt() + toCircle - placed.width
        layout(constraints.maxWidth, constraints.maxHeight) {
            placed.place(x.coerceIn(0, constraints.maxWidth - placed.width), y)
            if (!covers) chevron.place(anchor.left.roundToInt(), anchor.top.roundToInt())
        }
    }
}

@Composable
private fun MoreRow(face: ActionFace, atStart: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) = CasaSurface(
    onClick = onClick,
    modifier = modifier,
    shape = ClickableSurfaceDefaults.shape(CasaTheme.shapes.pill),
    colors = CasaFocus.colors(container = Color.Transparent),
    border = CasaFocus.border(CasaTheme.shapes.pill),
    scale = CasaFocus.still,
) {
    val label: @Composable () -> Unit = {
        Text(text = face.label, style = CasaType.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    Row(
        modifier = Modifier.height(TouchTarget).padding(
            start = if (atStart) circleRoom else CasaSpace.medium,
            end = if (atStart) CasaSpace.medium else circleRoom,
        ),
        horizontalArrangement = Arrangement.spacedBy(CasaSpace.control),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (!atStart) Box(Modifier.weight(1f, fill = false)) { label() }
        Box(modifier = Modifier.size(circleSize).background(buttonFill(), CasaTheme.shapes.pill), contentAlignment = Alignment.Center) {
            Icon(
                imageVector = face.icon,
                contentDescription = null,
                tint = if (face.active == true) CasaTheme.colors.accent else LocalContentColor.current,
                modifier = Modifier.size(circleIconSize),
            )
        }
        if (atStart) label()
    }
}
