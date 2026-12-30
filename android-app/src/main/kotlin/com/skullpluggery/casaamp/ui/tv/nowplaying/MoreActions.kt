/*
 * Contains an arrangement adapted from Mochy Music (https://github.com/realidkroo/Mochy-Music), commit
 * 7fdce1d79c68f3be92aa0673cb66480d93a27218, file
 * app/src/main/kotlin/com/mochyy/mochymusic/ui/player/PlayerExpandMenuOverlay.kt (a column of named round buttons that
 * rises from the chevron one after the other over the dimmed player, on the side of the screen the chevron is on),
 * licensed under the GNU General Public License, version 3. Changed for CasaAmp: written anew, with its own actions,
 * placed wherever the window has room for it, and worked by keys as well.
 */
package com.skullpluggery.casaamp.ui.tv.nowplaying

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Transition
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Celebration
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.LibraryAdd
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Speaker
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
import com.skullpluggery.casaamp.theme.LocalEffects
import com.skullpluggery.casaamp.ui.common.CasaSurface
import com.skullpluggery.casaamp.ui.common.LocalWindowLayout
import com.skullpluggery.casaamp.ui.common.MenuAnchor
import com.skullpluggery.casaamp.ui.common.MenuContent
import com.skullpluggery.casaamp.ui.common.PlaylistChoice
import com.skullpluggery.casaamp.ui.common.TouchTarget
import com.skullpluggery.casaamp.ui.common.theme.CasaFocus
import com.skullpluggery.casaamp.ui.common.theme.InitialFocusEffect
import com.skullpluggery.casaamp.ui.common.theme.tryRequestFocus

private const val DIM = 0.98f
private const val RISE_MILLIS = 260
private val riseBy = 24.dp
private val circleSize = 40.dp
private val circleIconSize = 22.dp
private val circleRoom = (TouchTarget - circleSize) / 2

/* These show their new state in place, so the menu stays for the next press. */
internal val MoreAction.keepsMenu: Boolean
    get() = when (this) {
        MoreAction.SHUFFLE, MoreAction.REPEAT, MoreAction.SPEED, MoreAction.SLEEP_TIMER, MoreAction.LYRICS -> true
        MoreAction.SPEAKER, MoreAction.QUEUE, MoreAction.ADD_TO_PLAYLIST, MoreAction.AUDIO_PATH, MoreAction.PARTY, MoreAction.LOOK -> false
    }

internal class MoreState(
    val speakerName: String,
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
        val dim by transition.animateFloat(transitionSpec = { if (motion) tween(RISE_MILLIS) else snap() }, label = "moreDim") { if (it == EnterExitState.Visible) DIM else 0f }
        val background = CasaTheme.colors.background
        Box(modifier = Modifier.fillMaxSize().drawBehind { drawRect(background, alpha = dim) })
        Placed(menu, listed) { index, action, atStart ->
            val risen = Modifier.risen(transition, listed.size - 1 - index, motion)
            if (index == 0) InitialFocusEffect { menu.firstFocus.tryRequestFocus() }
            val modifier = risen.then(if (index == 0) Modifier.focusRequester(menu.firstFocus) else Modifier)
            val choices = choicesOf(action, state, menu)
            if (choices != null) {
                MenuAnchor(choices, staysVisible = true) { open -> MoreRow(faceOf(action, state), atStart, open, modifier) }
            } else {
                MoreRow(
                    face = faceOf(action, state),
                    atStart = atStart,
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
    MoreAction.SPEAKER -> ActionFace(Icons.Rounded.Speaker, state.speakerName)
    MoreAction.QUEUE -> ActionFace(Icons.AutoMirrored.Rounded.QueueMusic, stringResource(R.string.action_queue))
    MoreAction.SHUFFLE -> shuffleFace(state.modes?.shuffle == true)
    MoreAction.REPEAT -> faceOf(state.modes?.repeat)
    MoreAction.SPEED -> speedFace(state.speed)
    MoreAction.SLEEP_TIMER -> faceOf(state.sleepTimer)
    MoreAction.ADD_TO_PLAYLIST -> ActionFace(Icons.Rounded.LibraryAdd, stringResource(R.string.action_add_to_playlist))
    MoreAction.LYRICS -> faceOf(state.lyrics)
    MoreAction.AUDIO_PATH -> ActionFace(Icons.Rounded.GraphicEq, stringResource(R.string.audio_path_title))
    MoreAction.PARTY -> ActionFace(Icons.Rounded.Celebration, stringResource(R.string.party_title))
    MoreAction.LOOK -> ActionFace(Icons.Rounded.Palette, stringResource(R.string.action_change_look))
}

@Composable
private fun Modifier.risen(transition: Transition<EnterExitState>, order: Int, motion: Boolean): Modifier {
    val come = moreRowCome(order)
    val stays by transition.animateFloat(
        transitionSpec = { if (!motion || targetState == EnterExitState.Visible) snap() else moreLeaves },
        label = "moreRow",
    ) { if (it == EnterExitState.PostExit) 0f else 1f }
    return graphicsLayer {
        val shown = come.value * stays
        alpha = shown.coerceIn(0f, 1f)
        translationY = (1f - shown) * riseBy.toPx()
        scaleX = MORE_START_SCALE + (1f - MORE_START_SCALE) * shown
        scaleY = scaleX
    }
}

@Composable
private fun Placed(menu: MoreMenu, actions: List<MoreAction>, row: @Composable (index: Int, action: MoreAction, atStart: Boolean) -> Unit) {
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
                Column(modifier = Modifier.width(place.cell), horizontalAlignment = if (atStart) Alignment.Start else Alignment.End) {
                    column.forEach { (index, action) -> row(index, action, atStart) }
                }
            }
        }
        /* Leaving, it gives way at once to the player's own where that has moved. */
        if (menu.open || menu.closesInPlace) {
            TouchButton(
                icon = Icons.Rounded.ExpandLess,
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
