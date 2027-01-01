package com.skullpluggery.casaamp.ui.tv.panels

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.library.HomeRow
import com.skullpluggery.casaamp.core.library.HomeRowChoice
import com.skullpluggery.casaamp.core.model.detailsLine
import com.skullpluggery.casaamp.core.providers.ProviderNames
import com.skullpluggery.casaamp.theme.AppIcons
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.ui.common.ActionMenu
import com.skullpluggery.casaamp.ui.common.CasaIcon
import com.skullpluggery.casaamp.ui.common.CasaIconButton
import com.skullpluggery.casaamp.ui.common.CasaPill
import com.skullpluggery.casaamp.ui.common.CasaTextField
import com.skullpluggery.casaamp.ui.common.ComingBeside
import com.skullpluggery.casaamp.ui.common.FieldButtonIconSize
import com.skullpluggery.casaamp.ui.common.FieldButtonSize
import com.skullpluggery.casaamp.ui.common.HomeRowsUi
import com.skullpluggery.casaamp.ui.common.Loadable
import com.skullpluggery.casaamp.ui.common.LocalProviderNames
import com.skullpluggery.casaamp.ui.common.LocalWindowLayout
import com.skullpluggery.casaamp.ui.common.MenuListRow
import com.skullpluggery.casaamp.ui.common.PlaybackMessage
import com.skullpluggery.casaamp.ui.common.RowAction
import com.skullpluggery.casaamp.ui.common.RowMore
import com.skullpluggery.casaamp.ui.common.TouchTarget
import com.skullpluggery.casaamp.ui.common.byTouch
import com.skullpluggery.casaamp.ui.common.comesInto
import com.skullpluggery.casaamp.ui.common.lastOf
import com.skullpluggery.casaamp.ui.common.rememberConfirming
import com.skullpluggery.casaamp.ui.common.showsPointerControls
import com.skullpluggery.casaamp.ui.common.theme.CasaAmpTheme
import com.skullpluggery.casaamp.ui.common.theme.tryRequestFocus
import com.skullpluggery.casaamp.ui.tv.settings.SettingsHeading

private val rowIconSize = 24.dp
private const val ON_HOME_KEY = "onHome"
private const val NONE_KEY = "none"
private const val SOURCE_KEY = "source:"

class HomeRowsActions(
    val read: () -> Unit,
    val show: (id: String, shown: Boolean) -> Unit,
    val reorder: (List<String>) -> Unit,
    val rename: (id: String, title: String) -> Unit,
    val reset: () -> Unit,
)

private sealed interface HomeRowsPage {
    data object List : HomeRowsPage
    data class Rename(val id: String) : HomeRowsPage
}

private enum class RowsPhase { Loading, Failed, Rows }

/* The name of what a row comes from: null for the library, which the app has words of its own for. */
internal fun sourceNameOf(row: HomeRow, names: ProviderNames): String? =
    if (row.isOfLibrary) null else names.nameOf(row.provider) ?: row.provider.substringBefore("--")

/* The rows that are not on Home, by what they come from: the library first, and the services as the server first names them. */
internal fun offeredBySource(rows: List<HomeRowChoice>): Map<String, List<HomeRow>> =
    rows.filterNot { it.shown }.map { it.row }.sortedBy { !it.isOfLibrary }.groupBy { it.provider }

/* Which rows Home has, their order and their names. Whatever is done here shows on Home right away. With `rename`, the id of a
   row, it is only that row's name. */
@Composable
fun HomeRowsPanel(visible: Boolean, ui: HomeRowsUi, message: PlaybackMessage?, actions: HomeRowsActions, onClose: () -> Unit, rename: String? = null) {
    val first = if (rename == null) HomeRowsPage.List else HomeRowsPage.Rename(rename)
    var page by remember(first) { mutableStateOf(first) }
    val pages = rememberPanelPages(first = first, front = page)
    val rows = (ui.rows as? Loadable.Ready)?.value
    val renamed = lastOf((page as? HomeRowsPage.Rename)?.let { at -> rows?.firstOrNull { it.row.id == at.id }?.row })
    val title: @Composable (HomeRowsPage) -> String = { stringResource(if (it == HomeRowsPage.List) R.string.home_rows else R.string.home_rows_rename) }
    val toFirst = { page = first }
    LaunchedEffect(visible) { if (visible) actions.read() else toFirst() }
    AppPanel(
        visible = visible,
        title = title(page),
        words = { pages.Part { shown, _ -> PanelWords(title(shown), subtitle = renamed?.name?.takeIf { shown != HomeRowsPage.List }) } },
        message = message,
        typed = first != HomeRowsPage.List,
        onClose = onClose,
        action = {
            pages.Buttons { shown ->
                if (shown == HomeRowsPage.List) {
                    ComingBeside(visible = ui.arranged) { ResetButton(actions.reset) }
                } else if (shown != first && showsPointerControls()) {
                    CasaIconButton(AppIcons.Back, stringResource(R.string.action_back), toFirst, TouchTarget, rowIconSize)
                }
            }
        },
    ) {
        pages.Back(toFirst)
        var lastRenamed by remember { mutableStateOf<String?>(null) }
        LaunchedEffect(page) { (page as? HomeRowsPage.Rename)?.let { lastRenamed = it.id } }
        pages.Part(Modifier.weight(1f, fill = false)) { shown, inFront ->
            Column {
                if (shown == HomeRowsPage.List) {
                    HomeRowsList(ui.rows, inFront, startAt = lastRenamed, actions, onRename = { page = HomeRowsPage.Rename(it) })
                } else {
                    renamed?.let { row ->
                        RenameRow(row, inFront) { name ->
                            actions.rename(row.id, name)
                            if (shown == first) onClose() else toFirst()
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ResetButton(onReset: () -> Unit) {
    val confirming = rememberConfirming()
    CasaPill(
        text = stringResource(if (confirming.asking) R.string.home_rows_reset_confirm else R.string.home_rows_reset),
        changes = true,
        textColor = if (confirming.asking) CasaTheme.colors.error else null,
        onClick = { if (confirming.press()) onReset() },
        modifier = Modifier
            .heightIn(min = if (LocalWindowLayout.current.television) Dp.Unspecified else TouchTarget)
            .onFocusChanged { if (!it.isFocused) confirming.drop() },
    )
}

@Composable
private fun ColumnScope.HomeRowsList(loaded: Loadable<List<HomeRowChoice>>, inFront: Boolean, startAt: String?, actions: HomeRowsActions, onRename: (String) -> Unit) {
    val messageFocus = remember { FocusRequester() }
    val rows = lastOf((loaded as? Loadable.Ready)?.value).orEmpty()
    val phase = when (loaded) {
        Loadable.Loading -> RowsPhase.Loading
        Loadable.Failed -> RowsPhase.Failed
        is Loadable.Ready -> RowsPhase.Rows
    }
    LaunchedEffect(phase, inFront) { if (inFront && phase != RowsPhase.Rows) messageFocus.tryRequestFocus() }
    PanelState(phase) { shown, _ ->
        when (shown) {
            RowsPhase.Loading -> PanelLoading(messageFocus)
            RowsPhase.Failed -> {
                Text(
                    text = stringResource(R.string.home_rows_failed),
                    style = CasaType.body,
                    color = CasaTheme.colors.textSecondary,
                    modifier = Modifier.padding(horizontal = PanelIndent, vertical = CasaSpace.medium),
                )
                CasaPill(stringResource(R.string.action_retry), actions.read, Modifier.padding(CasaSpace.small).focusRequester(messageFocus))
            }
            RowsPhase.Rows -> Rows(rows, inFront, startAt, actions, onRename)
        }
    }
}

@Composable
private fun ColumnScope.Rows(rows: List<HomeRowChoice>, inFront: Boolean, startAt: String?, actions: HomeRowsActions, onRename: (String) -> Unit) {
    val names = LocalProviderNames.current
    val onHome = rows.filter { it.shown }.map { it.row }
    val list = rememberLazyListState(onHome.indexOfFirst { it.id == startAt }.coerceAtLeast(0))
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val drop by rememberUpdatedState(actions.reorder)
    val reordering = remember(list) { Reordering(list, scope, onDrop = { drop(it) }, onSwap = { haptics.performHapticFeedback(HapticFeedbackType.SegmentTick) }) }
    val offered = offeredBySource(rows)
    val ids = onHome.map { it.id }
    SideEffect { reordering.follow(ids) }
    val order = reordering.shown(ids)
    val arranged = onHome.sortedBy { order.indexOf(it.id) }
    val reachable = arranged.map { it.id } + offered.values.flatten().map { it.id }
    var focusTarget by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(inFront) { if (inFront) focusTarget = startAt?.takeIf { it in reachable } ?: reachable.firstOrNull() }
    /* A list keeps the row it showed first in view, wherever that one goes. */
    var sentOff by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    SideEffect {
        val (id, shown) = sentOff ?: return@SideEffect
        if ((id in ids) != shown) return@SideEffect
        sentOff = null
        list.requestScrollToItem(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset)
    }
    val show = { id: String, shown: Boolean ->
        val beside = if (shown) offered.values.flatten().map { it.id } else arranged.map { it.id }
        focusTarget = beside.neighborOf(beside.indexOf(id)) ?: reachable.neighborOf(reachable.indexOf(id))
        sentOff = (id to shown).takeIf { list.layoutInfo.visibleItemsInfo.firstOrNull { it.index == list.firstVisibleItemIndex }?.key == id }
        actions.show(id, shown)
    }
    val held = reordering.held != null && !reordering.byFinger
    BackHandler(enabled = held, onBack = reordering::cancel)
    val touch = byTouch()
    LaunchedEffect(touch) { if (touch && !reordering.byFinger) reordering.drop() }
    reordering.ScrollsAtEdges()
    LazyColumn(
        state = list,
        modifier = Modifier
            .weight(1f, fill = false)
            .fillMaxWidth()
            .fadingEdges(top = list.canScrollBackward, bottom = list.canScrollForward),
        contentPadding = PaddingValues(CasaSpace.small),
        verticalArrangement = Arrangement.spacedBy(CasaSpace.small),
    ) {
        item(key = ON_HOME_KEY) {
            Column(modifier = Modifier.comesInto(this), verticalArrangement = Arrangement.spacedBy(CasaSpace.medium)) {
                PanelHint(stringResource(if (touch) R.string.home_rows_tip else R.string.home_rows_tip_ok))
                SettingsHeading(stringResource(R.string.home_rows_on_home))
            }
        }
        if (arranged.isEmpty()) {
            item(key = NONE_KEY) {
                Text(
                    text = stringResource(R.string.home_rows_none),
                    style = CasaType.body,
                    color = CasaTheme.colors.textSecondary,
                    modifier = Modifier.comesInto(this).padding(CasaSpace.small),
                )
            }
        }
        items(arranged, key = { it.id }, contentType = { ON_HOME_KEY }) { row ->
            val place = order.indexOf(row.id)
            val move = { by: Int -> actions.reorder(order.movedTo(row.id, place + by)) }
            RowOnHome(
                row = row,
                source = sourceNameOf(row, names) ?: stringResource(R.string.source_library),
                reordering = reordering,
                moveUp = { move(-1) }.takeIf { place > 0 },
                moveDown = { move(1) }.takeIf { place in 0 until order.lastIndex },
                onRename = { onRename(row.id) },
                onHide = { show(row.id, false) },
                modifier = Modifier.reorders(reordering, row.id, this).takesFocus(focusTarget == row.id) { focusTarget = null }.staysShown(),
            )
        }
        offered.forEach { (provider, offeredRows) ->
            item(key = SOURCE_KEY + provider) {
                val source = sourceNameOf(offeredRows.first(), names)
                SettingsHeading(
                    text = if (source == null) stringResource(R.string.home_rows_more_library) else stringResource(R.string.home_rows_more, source),
                    modifier = Modifier.comesInto(this).padding(top = CasaSpace.medium),
                )
            }
            items(offeredRows, key = { it.id }, contentType = { SOURCE_KEY }) { row ->
                OfferedRow(
                    row = row,
                    onAdd = { show(row.id, true) },
                    modifier = Modifier.comesInto(this).takesFocus(focusTarget == row.id) { focusTarget = null },
                )
            }
        }
    }
}

@Composable
private fun Modifier.takesFocus(requested: Boolean, onHandled: () -> Unit): Modifier {
    val focus = remember { FocusRequester() }
    LaunchedEffect(requested) {
        if (!requested) return@LaunchedEffect
        focus.tryRequestFocus()
        onHandled()
    }
    return focusRequester(focus)
}

/* With keys OK picks it up and puts it down. A finger drags it by its handle, or by its words once it has rested there. */
@Composable
private fun RowOnHome(
    row: HomeRow,
    source: String,
    reordering: Reordering,
    moveUp: (() -> Unit)?,
    moveDown: (() -> Unit)?,
    onRename: () -> Unit,
    onHide: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val touch = byTouch()
    val lifted = reordering.held == row.id
    val byKeys = lifted && !reordering.byFinger
    val up = stringResource(R.string.queue_move_up)
    val down = stringResource(R.string.queue_move_down)
    val pickedUp = stringResource(R.string.home_rows_picked_up)
    val actions = listOfNotNull(
        RowAction(AppIcons.Rename, R.string.home_rows_rename, onRename),
        RowAction(AppIcons.Remove, R.string.home_rows_hide, onHide),
        moveUp?.let { RowAction(AppIcons.MoveUp, R.string.queue_move_up, it) },
        moveDown?.let { RowAction(AppIcons.MoveDown, R.string.queue_move_down, it) },
    )
    MenuListRow(
        hasActions = !lifted,
        holdOpens = !touch,
        onClick = {
            when {
                byKeys -> reordering.drop()
                !touch -> reordering.pick(row.id, byFinger = false)
            }
        },
        menu = { close -> ActionMenu(actions, close) },
        modifier = modifier
            .semantics {
                if (lifted) stateDescription = pickedUp
                customActions = listOfNotNull(moveUp?.let { up to it }, moveDown?.let { down to it }).map { (label, act) -> CustomAccessibilityAction(label) { act(); true } }
            }
            .movesByKeys(reordering, row.id),
        container = if (lifted) CasaTheme.colors.surfaceFocused else Color.Transparent,
    ) { focused ->
        RowLine(
            title = row.name,
            details = if (byKeys) stringResource(R.string.home_rows_held) else detailsLine(source, row.serverName.takeIf { it != row.name }),
            detailsColor = if (byKeys) CasaTheme.colors.accent else CasaTheme.colors.textSecondary,
            words = Modifier.dragsRowOnceHeld(reordering, row.id),
            start = {
                Box(modifier = Modifier.size(TouchTarget).dragsRowAtOnce(reordering, row.id), contentAlignment = Alignment.Center) {
                    CasaIcon(AppIcons.Reorder, contentDescription = null, tint = if (lifted) CasaTheme.colors.accent else CasaTheme.colors.textTertiary, modifier = Modifier.size(rowIconSize))
                }
            },
            end = { RowMore(focused) },
        )
    }
}

@Composable
private fun OfferedRow(row: HomeRow, onAdd: () -> Unit, modifier: Modifier = Modifier) {
    MenuListRow(hasActions = false, onClick = onAdd, menu = {}, modifier = modifier) {
        RowLine(
            title = row.name,
            details = row.serverName.takeIf { it != row.name }.orEmpty(),
            detailsColor = CasaTheme.colors.textSecondary,
            start = { Spacer(Modifier) },
            end = {
                Box(modifier = Modifier.size(TouchTarget), contentAlignment = Alignment.Center) {
                    CasaIcon(AppIcons.Add, contentDescription = stringResource(R.string.home_rows_add), tint = CasaTheme.colors.textSecondary, modifier = Modifier.size(rowIconSize))
                }
            },
        )
    }
}

@Composable
private fun RowLine(title: String, details: String, detailsColor: Color, start: @Composable () -> Unit, end: @Composable () -> Unit, words: Modifier = Modifier) {
    Row(
        modifier = Modifier.fillMaxSize().padding(horizontal = CasaSpace.small),
        horizontalArrangement = Arrangement.spacedBy(CasaSpace.small),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        start()
        Column(modifier = words.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.Center) {
            Text(text = title, style = CasaType.body, color = CasaTheme.colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (details.isNotEmpty()) Text(text = details, style = CasaType.caption, color = detailsColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        end()
    }
}

/* An empty field takes the user's own name away again. */
@Composable
private fun RenameRow(row: HomeRow, inFront: Boolean, onSave: (String) -> Unit) {
    val name = rememberTextFieldState(row.name)
    val focus = remember { FocusRequester() }
    LaunchedEffect(inFront) { if (inFront) focus.tryRequestFocus() }
    val save = { onSave(name.text.toString()) }
    Column(modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(CasaSpace.small), verticalArrangement = Arrangement.spacedBy(CasaSpace.small)) {
        Row(horizontalArrangement = Arrangement.spacedBy(CasaSpace.control), verticalAlignment = Alignment.CenterVertically) {
            CasaTextField(state = name, focusRequester = focus, placeholder = row.serverName, onImeAction = save, textStyle = CasaType.caption, modifier = Modifier.weight(1f))
            CasaIconButton(AppIcons.Check, stringResource(R.string.settings_save), save, FieldButtonSize, FieldButtonIconSize)
        }
        PanelHint(stringResource(R.string.home_rows_rename_help, row.serverName))
    }
}

@Composable
private fun PanelHint(text: String) {
    Text(text = text, style = CasaType.caption.copy(lineBreak = LineBreak.Heading), color = CasaTheme.colors.textSecondary, modifier = Modifier.padding(horizontal = CasaSpace.medium))
}

private val previewRows = listOf(
    HomeRowChoice(HomeRow("in_progress", "recommendations", "In progress", null), shown = true),
    HomeRowChoice(HomeRow("recently_played", "recommendations", "Lately", null, serverName = "Recently played"), shown = true),
    HomeRowChoice(HomeRow("custom_mixes", "tidal--1", "Custom mixes", null), shown = true),
    HomeRowChoice(HomeRow("random_artists", "recommendations", "Random artists", null), shown = false),
    HomeRowChoice(HomeRow("new_albums", "tidal--1", "New Albums", null), shown = false),
)

@Composable
private fun PreviewPanel() {
    CasaAmpTheme {
        Box(modifier = Modifier.fillMaxSize().background(CasaTheme.colors.background)) {
            HomeRowsPanel(visible = true, ui = HomeRowsUi(Loadable.Ready(previewRows), arranged = true), message = null, actions = HomeRowsActions({}, { _, _ -> }, {}, { _, _ -> }, {}), onClose = {})
        }
    }
}

@Preview(device = "id:tv_1080p")
@Composable
private fun HomeRowsPanelTvPreview() = PreviewPanel()

@Preview(device = "id:pixel_9")
@Composable
private fun HomeRowsPanelPhonePreview() = PreviewPanel()
