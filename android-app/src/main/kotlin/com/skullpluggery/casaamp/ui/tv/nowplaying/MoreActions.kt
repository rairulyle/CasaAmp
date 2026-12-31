/*
 * Contains parts adapted from Mochy Music (https://github.com/realidkroo/Mochy-Music),
 * licensed under the GNU General Public License, version 3. Changed for CasaAmp, 2026.
 */
package com.skullpluggery.casaamp.ui.tv.nowplaying

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Transition
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.playback.MoreAction
import com.skullpluggery.casaamp.core.playback.SleepTimer
import com.skullpluggery.casaamp.core.playback.StopReach
import com.skullpluggery.casaamp.theme.AppIcons
import com.skullpluggery.casaamp.theme.CasaMotion
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.off
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.theme.LocalEffects
import com.skullpluggery.casaamp.ui.common.CasaIcon
import com.skullpluggery.casaamp.ui.common.CasaSurface
import com.skullpluggery.casaamp.ui.common.LocalWindowLayout
import com.skullpluggery.casaamp.ui.common.MenuAnchor
import com.skullpluggery.casaamp.ui.common.MenuContent
import com.skullpluggery.casaamp.ui.common.PlaylistChoice
import com.skullpluggery.casaamp.ui.common.TouchTarget
import com.skullpluggery.casaamp.ui.common.byTouch
import com.skullpluggery.casaamp.ui.common.stopLabel
import com.skullpluggery.casaamp.ui.common.theme.CasaFocus
import com.skullpluggery.casaamp.ui.common.theme.InitialFocusEffect
import com.skullpluggery.casaamp.ui.common.theme.tryRequestFocus

private const val DIM = 0.98f
private val riseBy = 24.dp
private val circleSize = 40.dp
private val circleIconSize = 22.dp
private val circleRoom = (TouchTarget - circleSize) / 2

/* These show their new state in place, so the menu stays for the next press. */
internal val MoreAction.keepsMenu: Boolean
    get() = when (this) {
        MoreAction.SHUFFLE, MoreAction.REPEAT, MoreAction.SPEED, MoreAction.SLEEP_TIMER, MoreAction.LYRICS -> true
        MoreAction.SPEAKER, MoreAction.QUEUE, MoreAction.STOP, MoreAction.ADD_TO_PLAYLIST, MoreAction.AUDIO_PATH, MoreAction.PARTY, MoreAction.LOOK -> false
    }

internal class MoreState(
    val speakerName: String,
    val stops: StopReach?,
    val modes: PlaybackModes?,
    val speed: Double,
    val chooseSpeed: (Double) -> Unit,
    val lyrics: LyricsShown,
    val sleepTimer: SleepTimer,
    val canStopAtEnd: Boolean,
    val setSleepTimer: (SleepTimer) -> Unit,
    val playingItem: MediaItem?,
    val playlists: PlaylistChoice,
)

@Composable
internal fun MoreActions(menu: MoreMenu, actions: List<MoreAction>, state: MoreState, onAction: (MoreAction) -> Unit) {
    var opened by remember { mutableStateOf(false) }
    LaunchedEffect(menu.open) {
        if (opened && !menu.open) menu.focus.tryRequestFocus()
        opened = menu.open
    }
    AnimatedVisibility(
        visible = menu.open,
        enter = EnterTransition.None,
        exit = ExitTransition.None,
        /* Around the list as well, whose empty part beside the names would keep a touch from what lies behind it. */
        modifier = Modifier.fillMaxSize().pulledClosed(PlayerLayer.More, LocalPlayerLayers.current).pointerInput(menu) { detectTapGestures { menu.close() } },
    ) {
        /* One whose last press made it useless stays until the menu is opened again: nothing moves under the finger. */
        val listed = remember(state.playingItem?.uri) { actions }
        val motion = LocalEffects.current.motion
        val dim by transition.animateFloat(transitionSpec = { if (motion) CasaMotion.moreDims else snap() }, label = "moreDim") { if (it == EnterExitState.Visible) DIM else 0f }
        val background = CasaTheme.colors.background
        Box(modifier = Modifier.fillMaxSize().drawBehind { drawRect(background, alpha = dim) })
        Placed(menu, listed) { index, action ->
            val risen = Modifier.risen(transition, listed.size - 1 - index, motion)
            if (index == 0) InitialFocusEffect { menu.firstFocus.tryRequestFocus() }
            val modifier = risen.then(if (index == 0) Modifier.focusRequester(menu.firstFocus) else Modifier)
            val choices = choicesOf(action, state, menu)
            if (choices != null) {
                MenuAnchor(choices, staysVisible = true) { open -> MoreRow(faceOf(action, state), open, modifier) }
            } else {
                MoreRow(
                    face = faceOf(action, state),
                    onClick = {
                        if (!action.keepsMenu) menu.close()
                        onAction(action)
                    },
                    modifier = modifier,
                )
            }
        }
    }
}

/* What an action asks in a menu of its own, or null for one that acts at once. */
private fun choicesOf(action: MoreAction, state: MoreState, menu: MoreMenu): MenuContent? = when (action) {
    MoreAction.SPEED -> speedMenu(state.speed, state.chooseSpeed)
    MoreAction.ADD_TO_PLAYLIST -> state.playingItem?.let { addToPlaylist(it, state.playlists, returnTo = menu.focus) { menu.close() } }
    MoreAction.SLEEP_TIMER -> sleepTimerMenu(state.sleepTimer, state.canStopAtEnd, state.setSleepTimer)
    else -> null
}

@Composable
private fun faceOf(action: MoreAction, state: MoreState): ActionFace = when (action) {
    MoreAction.SPEAKER -> ActionFace(AppIcons.Speaker, state.speakerName)
    MoreAction.QUEUE -> ActionFace(AppIcons.Queue, stringResource(R.string.action_queue))
    MoreAction.SHUFFLE -> shuffleFace(state.modes?.shuffle == true)
    MoreAction.REPEAT -> faceOf(state.modes?.repeat)
    MoreAction.SPEED -> speedFace(state.speed)
    MoreAction.STOP -> ActionFace(AppIcons.Stop, stringResource(stopLabel(state.stops)))
    MoreAction.SLEEP_TIMER -> faceOf(state.sleepTimer)
    MoreAction.ADD_TO_PLAYLIST -> ActionFace(AppIcons.AddToPlaylist, stringResource(R.string.action_add_to_playlist))
    MoreAction.LYRICS -> faceOf(state.lyrics)
    MoreAction.AUDIO_PATH -> ActionFace(AppIcons.Sound, stringResource(R.string.audio_path_title))
    MoreAction.PARTY -> ActionFace(AppIcons.Party, stringResource(R.string.party_title))
    MoreAction.LOOK -> ActionFace(AppIcons.Colors, stringResource(R.string.action_change_look), short = stringResource(if (byTouch()) R.string.look_by_touch else R.string.look_by_ok))
}

@Composable
private fun Modifier.risen(transition: Transition<EnterExitState>, order: Int, motion: Boolean): Modifier {
    val come = moreRowCome(order)
    val stays by transition.animateFloat(
        transitionSpec = { if (!motion || targetState == EnterExitState.Visible) snap() else CasaMotion.moreLeaves },
        label = "moreRow",
    ) { if (it == EnterExitState.PostExit) 0f else 1f }
    return graphicsLayer {
        val shown = come.value * stays
        alpha = shown.coerceIn(0f, 1f)
        translationY = (1f - shown) * riseBy.toPx()
        scaleX = CasaMotion.MORE_FROM + (1f - CasaMotion.MORE_FROM) * shown
        scaleY = scaleX
    }
}

@Composable
private fun Placed(menu: MoreMenu, actions: List<MoreAction>, row: @Composable (index: Int, action: MoreAction) -> Unit) {
    val place = morePlace(LocalWindowLayout.current, menu.anchor, actions.size)
    val atStart = place.atLeft == (LocalLayoutDirection.current == LayoutDirection.Ltr)
    Box(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .align(AbsoluteAlignment.TopLeft)
                .absoluteOffset(place.list.left, place.list.top)
                .size(place.list.width, place.list.height)
                .focusProperties { onExit = { if (menu.open) cancelFocusChange() } }
                .focusGroup()
                .then(if (place.scrolls) Modifier.verticalScroll(rememberScrollState()) else Modifier),
        ) {
            actions.withIndex().chunked(place.rows).forEach { column ->
                Box(modifier = Modifier.width(place.cell), contentAlignment = if (atStart) Alignment.TopStart else Alignment.TopEnd) {
                    Column { column.forEach { (index, action) -> row(index, action) } }
                }
            }
        }
        /* Leaving, it gives way at once to the player's own where that has moved. */
        if (menu.open || menu.closesInPlace) {
            TouchButton(
                icon = AppIcons.Collapse,
                label = stringResource(R.string.panel_close),
                onClick = menu::close,
                size = DpSize(place.close.width, place.close.height),
                iconSize = circleIconSize,
                modifier = Modifier.align(AbsoluteAlignment.TopLeft).absoluteOffset(place.close.left, place.close.top).focusProperties { canFocus = false },
                iconModifier = Modifier.rotate(180f),
            )
        }
    }
}

@Composable
private fun MoreRow(face: ActionFace, onClick: () -> Unit, modifier: Modifier = Modifier) = CasaSurface(
    onClick = onClick,
    modifier = modifier,
    shape = ClickableSurfaceDefaults.shape(CasaTheme.shapes.pill),
    colors = CasaFocus.colors(container = Color.Transparent),
    border = CasaFocus.border(CasaTheme.shapes.pill),
    scale = CasaFocus.still,
) {
    Row(
        modifier = Modifier.height(TouchTarget).padding(start = circleRoom, end = CasaSpace.medium),
        horizontalArrangement = Arrangement.spacedBy(CasaSpace.control),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(modifier = Modifier.size(circleSize).background(buttonFill(), CasaTheme.shapes.pill), contentAlignment = Alignment.Center) {
            CasaIcon(
                icon = face.icon,
                contentDescription = null,
                tint = when (face.active) {
                    true -> CasaTheme.colors.accent
                    false -> CasaTheme.colors.off
                    null -> LocalContentColor.current
                },
                modifier = Modifier.size(circleIconSize),
            )
        }
        /* What does not fit beside the name goes under it, or is left out where the row is too low for two lines. */
        val lines = with(LocalWindowLayout.current) { if (lineOf(CasaType.body) + lineOf(CasaType.caption) <= TouchTarget) 2 else 1 }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(CasaSpace.small), itemVerticalAlignment = Alignment.CenterVertically, maxLines = lines) {
            Text(text = face.label, style = CasaType.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (face.short != null) Text(text = face.short, style = CasaType.caption, color = CasaTheme.colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
