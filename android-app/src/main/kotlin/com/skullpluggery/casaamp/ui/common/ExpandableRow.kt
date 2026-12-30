package com.skullpluggery.casaamp.ui.common

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.HourglassEmpty
import androidx.compose.material.icons.rounded.MoreVert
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
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.ui.common.theme.CasaFocus

val ExpandableRowHeight = 64.dp
private val actionSize = 40.dp
private val actionIconSize = 20.dp
private val openerIconSize = 24.dp

class RowAction(
    val icon: ImageVector,
    @StringRes val label: Int,
    val onClick: () -> Unit = {},
    val enabled: Boolean = true,
    val menu: MenuContent? = null,
    val staysOpen: Boolean = false,
)

/* A list row whose actions open below it on Right. Focus going back to the row, leaving the row, or
   Back closes them; focus starts on `firstActionFocus` when they open. By touch the row's chevron, or holding the row,
   opens and closes them, or opens `menu` where the row has one: the same actions with their names. */
@Composable
fun ExpandableRow(
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    canExpand: Boolean,
    onClick: () -> Unit,
    rowFocus: FocusRequester,
    firstActionFocus: FocusRequester,
    modifier: Modifier = Modifier,
    container: Color = Color.Transparent,
    menu: MenuContent? = null,
    actions: @Composable () -> Unit,
    content: @Composable (rowFocused: Boolean) -> Unit,
) {
    var rowFocused by remember { mutableStateOf(false) }
    val touch = byTouch()
    LaunchedEffect(expanded) { if (expanded) firstActionFocus.requestFocus() }
    if (expanded) BackHandler { if (touch) onExpandedChange(false) else rowFocus.requestFocus() }
    var menuOpen by remember { mutableStateOf(false) }
    LaunchedEffect(expanded, menuOpen, canExpand) {
        if (actionsMustClose(menuOpen, canExpand)) menuOpen = false
        if (actionsMustClose(expanded, canExpand)) {
            rowFocus.requestFocus()
            onExpandedChange(false)
        }
    }
    val more = { if (menu == null) onExpandedChange(!expanded) else menuOpen = true }
    val opener = RowOpener(expanded, inPlace = menu == null, open = more).takeIf { showsPointerControls() && canExpand }
    Column(
        modifier = modifier
            .background(if (expanded) CasaTheme.colors.fill else Color.Transparent, CasaTheme.shapes.card)
            .onFocusChanged { if (!it.hasFocus) onExpandedChange(false) }
            .focusGroup(),
    ) {
        CasaSurface(
            onClick = onClick,
            onHold = opener?.open,
            modifier = Modifier
                .fillMaxWidth()
                .height(ExpandableRowHeight)
                .focusRequester(rowFocus)
                .onFocusChanged {
                    rowFocused = it.isFocused
                    if (it.isFocused) onExpandedChange(false)
                }
                .onPreviewKeyEvent { event ->
                    val opens = canExpand && event.key == Key.DirectionRight
                    if (opens && event.type == KeyEventType.KeyDown) onExpandedChange(true)
                    opens
                },
            shape = ClickableSurfaceDefaults.shape(CasaTheme.shapes.card),
            colors = CasaFocus.colors(container = container),
            border = CasaFocus.border(CasaTheme.shapes.card),
            scale = CasaFocus.wideScale,
        ) {
            CompositionLocalProvider(LocalRowOpener provides opener) { content(rowFocused) }
            if (menuOpen && menu != null) AnchoredMenu(onClose = { menuOpen = false }) { menu { menuOpen = false } }
        }
        if (expanded) actions()
    }
}

internal fun actionsMustClose(open: Boolean, canExpand: Boolean) = open && !canExpand

private class RowOpener(val expanded: Boolean, val inPlace: Boolean, val open: () -> Unit)

/* What a finger opens the row's actions with; null after a key, and on a row without any. */
private val LocalRowOpener = compositionLocalOf<RowOpener?> { null }

/* Says under focus that Right opens the row's actions. Its room is kept either way, so nothing beside it moves. By touch
   it is the button that opens them. */
@Composable
fun RowChevron(visible: Boolean) {
    val opener = LocalRowOpener.current
    if (opener == null) {
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = CasaTheme.colors.textSecondary,
            modifier = Modifier.size(actionIconSize).alpha(if (visible) 1f else 0f),
        )
    } else {
        Box(modifier = Modifier.size(TouchTarget).clickable(role = Role.Button, onClick = opener.open), contentAlignment = Alignment.Center) {
            Icon(
                imageVector = when {
                    opener.expanded -> Icons.Rounded.ExpandLess
                    opener.inPlace -> Icons.Rounded.ExpandMore
                    else -> Icons.Rounded.MoreVert
                },
                contentDescription = stringResource(R.string.action_more),
                tint = CasaTheme.colors.textSecondary,
                modifier = Modifier.size(openerIconSize),
            )
        }
    }
}

/* Whether the track that lists mark was named but takes long to be heard. */
val LocalTrackStarts = compositionLocalOf { false }

/* What marks the playing track in a list. */
@Composable
fun PlayingMark() = Icon(
    imageVector = if (LocalTrackStarts.current) Icons.Rounded.HourglassEmpty else Icons.Rounded.GraphicEq,
    contentDescription = stringResource(if (LocalTrackStarts.current) R.string.playback_starting else R.string.queue_now_playing),
    tint = CasaTheme.colors.accent,
    modifier = Modifier.size(actionIconSize),
)

/* A row of icon actions with the focused one's name beside them, or under them (`labelBelow`) where they fill the row.
   Left from the first goes back to the row. */
@Composable
fun RowActions(actions: List<RowAction>, firstFocus: FocusRequester, rowFocus: FocusRequester, labelBelow: Boolean = false) {
    var focused by remember { mutableStateOf<Int?>(null) }
    val firstEnabled = actions.indexOfFirst { it.enabled }
    val label: @Composable () -> Unit = {
        Text(
            text = focused?.let(actions::getOrNull)?.let { stringResource(it.label) }.orEmpty(),
            style = CasaType.caption,
            color = CasaTheme.colors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = CasaSpace.small),
        )
    }
    Column(
        modifier = Modifier
            .padding(start = CasaSpace.small, top = CasaSpace.small, bottom = CasaSpace.small)
            .onFocusChanged { if (!it.hasFocus) focused = null },
        verticalArrangement = Arrangement.spacedBy(CasaSpace.small / 2),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(CasaSpace.small), verticalAlignment = Alignment.CenterVertically) {
            actions.forEachIndexed { index, action ->
                val entry = if (index == 0) Modifier.focusProperties { left = rowFocus } else Modifier
                val button: @Composable (() -> Unit) -> Unit = { onClick ->
                    CasaIconButton(
                        icon = action.icon,
                        contentDescription = stringResource(action.label),
                        onClick = onClick,
                        size = actionSize,
                        iconSize = actionIconSize,
                        enabled = action.enabled,
                        modifier = entry
                            .then(if (index == firstEnabled) Modifier.focusRequester(firstFocus) else Modifier)
                            .onFocusChanged { if (it.isFocused) focused = index },
                    )
                }
                if (action.menu == null) button(action.onClick) else MenuAnchor(action.menu, control = button)
            }
            if (!labelBelow) label()
        }
        if (labelBelow) label()
    }
}
