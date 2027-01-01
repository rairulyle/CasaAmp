package com.skullpluggery.casaamp.ui.common

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.theme.AppIcon
import com.skullpluggery.casaamp.theme.AppIcons
import com.skullpluggery.casaamp.theme.CasaMotion
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.LocalEffects
import com.skullpluggery.casaamp.ui.common.theme.CasaFocus

val ExpandableRowHeight = 64.dp
private val playingMarkSize = 20.dp
private val moreIconSize = 24.dp

class RowAction(
    val icon: AppIcon,
    @StringRes val label: Int,
    val onClick: () -> Unit = {},
    val enabled: Boolean = true,
    val menu: MenuContent? = null,
    val staysOpen: Boolean = false,
    /* What the first press asks; only a second one then does it. */
    @StringRes val confirm: Int? = null,
)

internal fun opensRowMenu(key: Key, type: KeyEventType, hasActions: Boolean): Boolean = hasActions && key == Key.DirectionRight && type == KeyEventType.KeyDown

/* A list row whose actions open in a menu under it: on Right or a held OK, and by touch on its three dots (`RowMore`) or a
   held finger, unless holding does something else (`holdOpens` is false). The row keeps its focus under the menu, a window of its own. */
@Composable
fun MenuListRow(
    hasActions: Boolean,
    onClick: () -> Unit,
    menu: MenuContent,
    modifier: Modifier = Modifier,
    container: Color = Color.Transparent,
    holdOpens: Boolean = true,
    content: @Composable (rowFocused: Boolean) -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    LaunchedEffect(menuOpen, hasActions) { if (actionsMustClose(menuOpen, hasActions)) menuOpen = false }
    val open = { menuOpen = true }.takeIf { hasActions }
    ListRow(
        onClick = onClick,
        onHold = open.takeIf { holdOpens },
        modifier = modifier.onPreviewKeyEvent { event ->
            opensRowMenu(event.key, event.type, hasActions).also { if (it) menuOpen = true }
        },
        container = container,
    ) { focused ->
        CompositionLocalProvider(LocalOpenRowMenu provides open) { content(focused) }
        AnchoredMenu(menuOpen, onClose = { menuOpen = false }) { menu { menuOpen = false } }
    }
}

/* A list row that opens in place under a held OK or finger. Focus going back to the row, leaving it, or Back closes it;
   focus starts on `firstActionFocus` when it opens. On a page that is on its way out (`inFront` is false) it stays as it is. */
@Composable
fun ExpandableRow(
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    canExpand: Boolean,
    onClick: () -> Unit,
    rowFocus: FocusRequester,
    firstActionFocus: FocusRequester,
    inFront: Boolean,
    modifier: Modifier = Modifier,
    rowModifier: Modifier = Modifier,
    actions: @Composable () -> Unit,
    content: @Composable (rowFocused: Boolean) -> Unit,
) {
    val touch = byTouch()
    LaunchedEffect(expanded) { if (expanded) firstActionFocus.requestFocus() }
    if (expanded && inFront) BackHandler { if (touch) onExpandedChange(false) else rowFocus.requestFocus() }
    LaunchedEffect(expanded, canExpand) {
        if (actionsMustClose(expanded, canExpand)) {
            rowFocus.requestFocus()
            onExpandedChange(false)
        }
    }
    val fill = CasaTheme.colors.fill
    val ground by animateColorAsState(if (expanded) fill else fill.copy(alpha = 0f), if (LocalEffects.current.motion) CasaMotion.destinationLights() else snap(), label = "openRow")
    Column(
        modifier = modifier
            .background(ground, CasaTheme.shapes.card)
            .onFocusChanged { if (!it.hasFocus && inFront) onExpandedChange(false) }
            .focusGroup(),
    ) {
        ListRow(
            onClick = onClick,
            onHold = { onExpandedChange(!expanded) }.takeIf { canExpand },
            modifier = rowModifier.focusRequester(rowFocus).onFocusChanged { if (it.isFocused) onExpandedChange(false) },
            content = content,
        )
        /* A held OK that opened it still repeats on what takes the focus. */
        ComingRow(visible = expanded) { Box(modifier = Modifier.ignoresPressFromBefore()) { actions() } }
    }
}

/* `content` can hold buttons of its own: OK is the row's only while the row itself has focus. */
@Composable
private fun ListRow(
    onClick: () -> Unit,
    onHold: (() -> Unit)?,
    modifier: Modifier = Modifier,
    container: Color = Color.Transparent,
    content: @Composable (rowFocused: Boolean) -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    CasaSurface(
        onClick = onClick,
        onHold = onHold,
        modifier = modifier
            .fillMaxWidth()
            .height(ExpandableRowHeight)
            .onFocusChanged { focused = it.isFocused }
            .then(if (onHold != null && focused) Modifier.clickOrHold(onClick, onHold) else Modifier),
        shape = ClickableSurfaceDefaults.shape(CasaTheme.shapes.card),
        colors = CasaFocus.colors(container = container),
        border = CasaFocus.border(CasaTheme.shapes.card),
        scale = CasaFocus.wideScale,
    ) { content(focused) }
}

internal fun actionsMustClose(open: Boolean, canExpand: Boolean) = open && !canExpand

private val LocalOpenRowMenu = compositionLocalOf<(() -> Unit)?> { null }

/* The three dots of a row with a menu: a button for a finger, and with a remote, for which Right does the same, a sign that
   shows under focus. Its room is kept either way, so nothing beside it moves. */
@Composable
fun RowMore(focused: Boolean) {
    val open = LocalOpenRowMenu.current
    val pointer = showsPointerControls()
    val button = if (pointer && open != null) Modifier.clickable(role = Role.Button, onClick = open) else Modifier
    Box(modifier = Modifier.size(if (pointer) TouchTarget else moreIconSize).then(button), contentAlignment = Alignment.Center) {
        if (open != null) {
            CasaIcon(
                icon = AppIcons.More,
                contentDescription = stringResource(R.string.action_more),
                tint = CasaTheme.colors.textSecondary,
                modifier = Modifier.size(moreIconSize).alpha(if (pointer || focused) 1f else 0f),
            )
        }
    }
}

/* Whether the track that lists mark was named but takes long to be heard. */
val LocalTrackStarts = compositionLocalOf { false }

/* Whether that track is heard now. */
val LocalTrackSounds = compositionLocalOf { false }

/* What marks the playing track in a list. */
@Composable
fun PlayingMark() {
    val modifier = Modifier.size(playingMarkSize)
    val tint = CasaTheme.colors.accent
    if (LocalTrackStarts.current) {
        CasaIcon(icon = AppIcons.Starting, contentDescription = stringResource(R.string.playback_starting), tint = tint, modifier = modifier)
    } else {
        SoundBars(sounds = LocalTrackSounds.current, contentDescription = stringResource(R.string.queue_now_playing), tint = tint, modifier = modifier)
    }
}
