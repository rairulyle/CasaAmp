package com.skullpluggery.casaamp.ui.tv.panels

import android.content.Context
import android.text.format.DateUtils
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.key
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.audio.QualityTier
import com.skullpluggery.casaamp.core.image.ArtSize
import com.skullpluggery.casaamp.core.image.artworkUrl
import com.skullpluggery.casaamp.core.image.placeholder
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.QueueItem
import com.skullpluggery.casaamp.core.model.detailsLine
import com.skullpluggery.casaamp.core.model.formatTime
import com.skullpluggery.casaamp.core.party.PartyMark
import com.skullpluggery.casaamp.core.party.partyMarkOf
import com.skullpluggery.casaamp.core.playback.Autoplay
import com.skullpluggery.casaamp.core.playback.PlayingFrom
import com.skullpluggery.casaamp.core.playback.QueueList
import com.skullpluggery.casaamp.theme.AppIcons
import com.skullpluggery.casaamp.theme.CasaMotion
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.ui.common.ActionMenu
import com.skullpluggery.casaamp.ui.common.Artwork
import com.skullpluggery.casaamp.ui.common.CasaPill
import com.skullpluggery.casaamp.ui.common.CasaSurface
import com.skullpluggery.casaamp.ui.common.ComingBeside
import com.skullpluggery.casaamp.ui.common.ComingRow
import com.skullpluggery.casaamp.ui.common.ExpandableRowHeight
import com.skullpluggery.casaamp.ui.common.LocalLeaves
import com.skullpluggery.casaamp.ui.common.MenuListRow
import com.skullpluggery.casaamp.ui.common.PartyLabel
import com.skullpluggery.casaamp.ui.common.PlayBlock
import com.skullpluggery.casaamp.ui.common.PlaybackMessage
import com.skullpluggery.casaamp.ui.common.PlayingFromLine
import com.skullpluggery.casaamp.ui.common.PlayingMark
import com.skullpluggery.casaamp.ui.common.QualitiesInView
import com.skullpluggery.casaamp.ui.common.RowAction
import com.skullpluggery.casaamp.ui.common.RowMore
import com.skullpluggery.casaamp.ui.common.RowText
import com.skullpluggery.casaamp.ui.common.SourcePreviewFrame
import com.skullpluggery.casaamp.ui.common.TextLinkRoom
import com.skullpluggery.casaamp.ui.common.badgeOf
import com.skullpluggery.casaamp.ui.common.comesInto
import com.skullpluggery.casaamp.ui.common.lastOf
import com.skullpluggery.casaamp.ui.common.pageActions
import com.skullpluggery.casaamp.ui.common.previewLine
import com.skullpluggery.casaamp.ui.common.previewSources
import com.skullpluggery.casaamp.ui.common.rememberConfirming
import com.skullpluggery.casaamp.ui.common.theme.CasaAmpTheme
import com.skullpluggery.casaamp.ui.common.theme.CasaFocus
import com.skullpluggery.casaamp.ui.tv.settings.SettingSwitch
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.flow.first

private const val LOAD_MORE_AHEAD = 40
private val clearConfirmWindow = 3.seconds
private val artSize = 48.dp

class QueueActions(
    val watch: (Boolean) -> Unit,
    val loadMore: () -> Unit,
    val retry: () -> Unit,
    val play: (String) -> Unit,
    val playNext: (String) -> Unit,
    val move: (String, Int) -> Unit,
    val moveToEnd: (String) -> Unit,
    val remove: (String) -> Unit,
    val save: (name: String) -> Unit,
    val clear: () -> Unit,
    val toggleAutoplay: () -> Unit,
    val openPage: (MediaItem) -> Unit,
)

private enum class QueuePhase { Loading, Failed, Empty, Items }

private enum class Placement { Played, Current, Upcoming }

internal data class QueueMoves(val playNext: Boolean, val up: Boolean, val down: Boolean, val toEnd: Boolean)

/* `end` is where the tracks end that were queued here: those Autoplay added come after it. From the place before the last
   one, moving down is moving to the end. */
internal fun queueMovesOf(index: Int, current: Int, total: Int, end: Int = total) =
    QueueMoves(playNext = index > current + 1, up = index > current + 1, down = index < total - 1, toEnd = index < end - 2)

/* What takes the focus when the row at `index` goes elsewhere or away: the one that moves into its place, so that several can
   be sent off one after another. */
internal fun <T> List<T>.neighborOf(index: Int): T? = getOrNull(index + 1) ?: getOrNull(index - 1)

@Composable
fun QueuePanel(
    visible: Boolean,
    queue: QueueList?,
    partyOn: Boolean,
    endlessMix: Boolean,
    playingFrom: PlayingFrom?,
    baseUrl: String,
    message: PlaybackMessage?,
    actions: QueueActions,
    onClose: () -> Unit,
) {
    AppPanel(
        visible = visible,
        title = stringResource(R.string.action_queue),
        subtitle = queue?.total?.takeIf { it > 0 }?.let { total ->
            val count = pluralStringResource(R.plurals.queue_count, total, total)
            detailsLine(count, stringResource(R.string.action_endless_mix).takeIf { endlessMix && playingFrom == null })
        },
        message = message,
        onClose = onClose,
        action = {
            val offered = !queue?.items.isNullOrEmpty()
            AnimatedVisibility(offered, enter = fadeIn(CasaMotion.pageFades), exit = fadeOut(CasaMotion.pageFades)) {
                CompositionLocalProvider(LocalLeaves provides !offered) {
                    Row { QueueButtons(onSave = actions.save, onClear = actions.clear) }
                }
            }
        },
    ) {
        val from = playingFrom?.takeUnless { queue?.items.isNullOrEmpty() }
        val shownFrom = lastOf(from)
        ComingRow(visible = from != null) {
            shownFrom?.let { PlayingFromLine(from = it, onOpenPage = actions.openPage, modifier = Modifier.padding(start = PanelIndent - TextLinkRoom)) }
        }
        QueueContent(queue = queue, partyOn = partyOn, baseUrl = baseUrl, actions = actions)
    }
}

/* While Clear asks again there is no room for both. */
@Composable
private fun QueueButtons(onSave: (String) -> Unit, onClear: () -> Unit) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val saveBlock = remember { PlayBlock() }
    var clearing by remember { mutableStateOf(false) }
    ComingBeside(visible = !clearing) {
        val description = stringResource(R.string.queue_save_description)
        CasaPill(
            text = stringResource(R.string.queue_save),
            onClick = {
                saveBlock.unlessBlocked { onSave(resources.getString(R.string.queue_saved_name, savedAt(context))) }
                saveBlock.start()
            },
            modifier = Modifier.padding(end = CasaSpace.medium).semantics { contentDescription = description },
        )
    }
    ClearButton(onClear = onClear, onArmed = { clearing = it })
}

private fun savedAt(context: Context): String =
    DateUtils.formatDateTime(context, System.currentTimeMillis(), DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_YEAR or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_MONTH)

@Composable
private fun ClearButton(onClear: () -> Unit, onArmed: (Boolean) -> Unit) {
    val confirming = rememberConfirming(window = clearConfirmWindow)
    LaunchedEffect(confirming.asking) { onArmed(confirming.asking) }
    CasaPill(
        text = stringResource(if (confirming.asking) R.string.queue_clear_confirm else R.string.queue_clear),
        changes = true,
        textColor = if (confirming.asking) CasaTheme.colors.error else null,
        onClick = { if (confirming.press()) onClear() },
        modifier = Modifier.onFocusChanged { if (!it.isFocused) confirming.drop() },
    )
}

@Composable
private fun ColumnScope.QueueContent(queue: QueueList?, partyOn: Boolean, baseUrl: String, actions: QueueActions) {
    val latestQueue by rememberUpdatedState(queue)
    val listState = rememberLazyListState()
    val messageFocus = remember { FocusRequester() }
    var focusTarget by remember { mutableStateOf<String?>(null) }
    var positioned by remember { mutableStateOf(false) }
    val phase = when {
        queue == null -> QueuePhase.Loading
        queue.items.isEmpty() && queue.failed -> QueuePhase.Failed
        queue.items.isEmpty() -> QueuePhase.Empty
        else -> QueuePhase.Items
    }

    DisposableEffect(actions) {
        actions.watch(true)
        onDispose { actions.watch(false) }
    }
    LaunchedEffect(phase) {
        val items = latestQueue?.items.orEmpty()
        if (phase != QueuePhase.Items) {
            messageFocus.requestFocus()
            return@LaunchedEffect
        }
        val current = items.indexOfFirst { it.queueItemId == latestQueue?.currentItemId }
        if (!positioned) {
            listState.scrollToItem((current - 1).coerceAtLeast(0))
            positioned = true
        }
        focusTarget = items.getOrNull(current)?.queueItemId
            ?: items.getOrNull(listState.firstVisibleItemIndex)?.queueItemId
    }

    val loadedCount = queue?.items?.size ?: 0
    val total = queue?.total ?: 0
    LaunchedEffect(loadedCount, total) {
        if (loadedCount == 0 || loadedCount >= total || queue?.failed == true) return@LaunchedEffect
        snapshotFlow { listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }
            .first { it >= loadedCount - LOAD_MORE_AHEAD }
        actions.loadMore()
    }

    val filled = lastOf(queue?.takeIf { it.items.isNotEmpty() })
    PanelState(phase) { shown, inFront ->
        val messageFocus = if (inFront) messageFocus else remember { FocusRequester() }
        when (shown) {
            QueuePhase.Loading -> PanelMessage(text = stringResource(R.string.queue_loading), focus = messageFocus)
            QueuePhase.Empty -> PanelMessage(text = stringResource(R.string.queue_empty), focus = messageFocus)
            QueuePhase.Failed -> {
                Text(
                    text = stringResource(R.string.queue_failed),
                    style = CasaType.body,
                    color = CasaTheme.colors.textSecondary,
                    modifier = Modifier.padding(horizontal = PanelIndent, vertical = CasaSpace.medium),
                )
                RetryButton(onRetry = actions.retry, modifier = Modifier.focusRequester(messageFocus))
            }
            QueuePhase.Items -> {
                val queue = filled ?: return@PanelState
                val items = queue.items
                val current = items.indexOfFirst { it.queueItemId == queue.currentItemId }
                /* A list keeps the row it showed first in view, wherever that one goes. */
                var sentOff by remember { mutableStateOf<String?>(null) }
                SideEffect {
                    val id = sentOff ?: return@SideEffect
                    if (items.indexOfFirst { it.queueItemId == id } == listState.firstVisibleItemIndex) return@SideEffect
                    sentOff = null
                    listState.requestScrollToItem(listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset)
                }
                val playBlock = remember { PlayBlock() }
                val autoplay = queue.autoplay
                /* A row can leave while it has focus: another app took it out, or repeat ended Autoplay's part. The one that
                   moves up into its place gets it then. */
                val focusedRow = remember { FocusedRow() }
                val rowBefore = remember(items, autoplay == null) { focusedRow.takeIf { it.focused }?.copy() }
                LaunchedEffect(items, autoplay == null) {
                    val row = rowBefore ?: return@LaunchedEffect
                    val stays = if (row.id == AUTOPLAY_KEY) autoplay != null else items.any { it.queueItemId == row.id }
                    if (!stays) focusTarget = items[row.index.coerceAtMost(items.lastIndex)].queueItemId
                }
                val rows: LazyListScope.(IntRange) -> Unit = { range ->
                    items(count = range.count(), key = { items[range.first + it].queueItemId }, contentType = { "track" }) { place ->
                        val index = range.first + place
                        val item = items[index]
                        val id = item.queueItemId
                        QueueRow(
                            item = item,
                            artUrl = artworkUrl(baseUrl, item.art, ArtSize.S160),
                            mark = partyMarkOf(item, partyOn),
                            placement = when {
                                index < current -> Placement.Played
                                index == current -> Placement.Current
                                else -> Placement.Upcoming
                            },
                            moves = queueMovesOf(index, current, queue.total, end = queue.autoplayedFrom ?: queue.total),
                            focusRequested = focusTarget == id,
                            onFocusRequestHandled = { focusTarget = null },
                            onPlay = { playBlock.unlessBlocked { actions.play(id) } },
                            onPlayNext = {
                                focusTarget = items.neighborOf(index)?.queueItemId
                                actions.playNext(id)
                            },
                            onMove = { shift -> actions.move(id, shift) },
                            onMoveToEnd = {
                                sentOff = id.takeIf { listState.layoutInfo.visibleItemsInfo.firstOrNull()?.key == id }
                                focusTarget = items.neighborOf(index)?.queueItemId
                                actions.moveToEnd(id)
                            },
                            onMenuDone = playBlock::start,
                            onOpenPage = actions.openPage,
                            onRemove = {
                                playBlock.start()
                                focusTarget = items.neighborOf(index)?.queueItemId
                                actions.remove(id)
                            },
                            modifier = Modifier.comesInto(this).onFocusChanged { focusedRow.changed(id, index, it.hasFocus) },
                        )
                    }
                }
                val media = remember(items) { items.map { it.mediaItem } }
                QualitiesInView(media, keyOf = { items[it].queueItemId }, visibleKeys = { listState.layoutInfo.visibleItemsInfo.map { it.key } })
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .fillMaxWidth()
                        .fadingEdges(top = listState.canScrollBackward, bottom = listState.canScrollForward),
                    contentPadding = PaddingValues(CasaSpace.small),
                    verticalArrangement = Arrangement.spacedBy(CasaSpace.small),
                ) {
                    val autoplayAt = autoplay?.at ?: items.size
                    rows(0 until autoplayAt)
                    if (autoplay != null) {
                        item(key = AUTOPLAY_KEY, contentType = AUTOPLAY_KEY) {
                            AutoplayRow(on = autoplay.enabled, onToggle = actions.toggleAutoplay, modifier = Modifier.comesInto(this).onFocusChanged { focusedRow.changed(AUTOPLAY_KEY, autoplayAt, it.hasFocus) })
                        }
                    }
                    if (queue.autoplayedFrom != null) {
                        item(key = AUTOPLAYED_KEY, contentType = AUTOPLAYED_KEY) { AutoplayedHeading(Modifier.comesInto(this)) }
                    }
                    rows(autoplayAt until items.size)
                    if (queue.failed) {
                        item(key = MORE_KEY) { RetryButton(onRetry = actions.retry, modifier = Modifier.comesInto(this)) }
                    } else if (items.size < queue.total) {
                        item(key = MORE_KEY) {
                            Text(
                                text = stringResource(R.string.queue_loading),
                                style = CasaType.caption,
                                color = CasaTheme.colors.textTertiary,
                                modifier = Modifier.comesInto(this).padding(CasaSpace.small),
                            )
                        }
                    }
                }
            }
        }
    }
}

/* `index` is the row's place among the tracks. */
private data class FocusedRow(var id: String = "", var index: Int = 0, var focused: Boolean = false) {
    fun changed(id: String, index: Int, hasFocus: Boolean) {
        if (!hasFocus && id != this.id) return
        this.id = id
        this.index = index
        focused = hasFocus
    }
}

private const val MORE_KEY = "more"
private const val AUTOPLAY_KEY = "autoplay"
private const val AUTOPLAYED_KEY = "autoplayed"

@Composable
private fun AutoplayedHeading(modifier: Modifier = Modifier) = Text(
    text = stringResource(R.string.queue_autoplayed),
    style = CasaType.caption,
    color = CasaTheme.colors.textSecondary,
    modifier = modifier.padding(horizontal = CasaSpace.small).semantics { heading() },
)

@Composable
private fun AutoplayRow(on: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier) {
    val state = stringResource(if (on) R.string.settings_on else R.string.settings_off)
    CasaSurface(
        onClick = onToggle,
        modifier = modifier.fillMaxWidth().heightIn(min = ExpandableRowHeight).semantics {
            role = Role.Switch
            stateDescription = state
        },
        shape = ClickableSurfaceDefaults.shape(CasaTheme.shapes.card),
        colors = CasaFocus.colors(container = Color.Transparent),
        border = CasaFocus.border(CasaTheme.shapes.card),
        scale = CasaFocus.wideScale,
    ) {
        Row(
            modifier = Modifier.heightIn(min = ExpandableRowHeight).padding(CasaSpace.small),
            horizontalArrangement = Arrangement.spacedBy(CasaSpace.control),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text = stringResource(R.string.queue_autoplay), style = CasaType.body, modifier = Modifier.weight(1f))
            SettingSwitch(on)
        }
    }
}

@Composable
private fun RetryButton(onRetry: () -> Unit, modifier: Modifier = Modifier) =
    CasaPill(text = stringResource(R.string.queue_retry), onClick = onRetry, modifier = modifier.padding(CasaSpace.small))

@Composable
private fun QueueRow(
    item: QueueItem,
    artUrl: String?,
    mark: PartyMark?,
    placement: Placement,
    moves: QueueMoves,
    focusRequested: Boolean,
    onFocusRequestHandled: () -> Unit,
    onPlay: () -> Unit,
    onPlayNext: () -> Unit,
    onMove: (Int) -> Unit,
    onMoveToEnd: () -> Unit,
    onRemove: () -> Unit,
    onMenuDone: () -> Unit,
    onOpenPage: (MediaItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    val rowFocus = remember { FocusRequester() }
    val pages = item.mediaItem?.let { pageActions(it, page = null, onOpenPage) }.orEmpty()

    LaunchedEffect(focusRequested) {
        if (focusRequested) {
            rowFocus.requestFocus()
            onFocusRequestHandled()
        }
    }

    val rowActions = listOf(
        RowAction(AppIcons.PlayNext, R.string.queue_play_next, onPlayNext, enabled = moves.playNext),
        RowAction(AppIcons.MoveUp, R.string.queue_move_up, { onMove(-1) }, enabled = moves.up),
        RowAction(AppIcons.MoveDown, R.string.queue_move_down, { onMove(1) }, enabled = moves.down),
        RowAction(AppIcons.MoveToEnd, R.string.queue_move_to_end, onMoveToEnd, enabled = moves.toEnd),
        RowAction(AppIcons.Close, R.string.queue_remove, onRemove),
    ) + pages

    MenuListRow(
        hasActions = placement == Placement.Upcoming,
        onClick = onPlay,
        menu = { close ->
            ActionMenu(rowActions.filter { it.enabled }) {
                onMenuDone()
                close()
            }
        },
        modifier = modifier.focusRequester(rowFocus),
        container = if (placement == Placement.Current) CasaTheme.colors.fill else Color.Transparent,
    ) { focused ->
        QueueRowContent(item = item, artUrl = artUrl, mark = mark, placement = placement, focused = focused, tier = badgeOf(item.mediaItem, plays = placement == Placement.Current))
    }
}

@Composable
private fun QueueRowContent(item: QueueItem, artUrl: String?, mark: PartyMark?, placement: Placement, focused: Boolean, tier: QualityTier?) {
    Row(
        modifier = Modifier.fillMaxSize().padding(horizontal = CasaSpace.small),
        horizontalArrangement = Arrangement.spacedBy(CasaSpace.control),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Artwork(url = artUrl, missing = item.mediaItem.placeholder, modifier = Modifier.size(artSize), shape = CasaTheme.shapes.thumb)
        RowText(
            tier = tier,
            focused = focused,
            title = item.title,
            details = item.subtitle,
            modifier = Modifier.weight(1f),
            titleColor = when (placement) {
                Placement.Current -> CasaTheme.colors.accent
                Placement.Played -> CasaTheme.colors.textSecondary
                Placement.Upcoming -> CasaTheme.colors.text
            },
            detailsColor = if (placement == Placement.Played) CasaTheme.colors.textTertiary else CasaTheme.colors.textSecondary,
            explicit = item.mediaItem?.isExplicit == true,
            mark = mark?.let { { PartyLabel(it) } },
        )
        if (placement == Placement.Current) {
            PlayingMark()
        } else {
            item.duration?.takeIf { it > 0 }?.let {
                Text(text = formatTime(it.toDouble()), style = CasaType.caption, color = CasaTheme.colors.textTertiary)
            }
        }
        if (placement == Placement.Upcoming) RowMore(focused)
    }
}

private val previewItems = (1..14).map { n ->
    QueueItem(
        queueItemId = "item-$n",
        queueId = "living",
        name = "Track $n",
        duration = 180 + n * 7,
        mediaItem = MediaItem(
            itemId = "track-$n",
            name = listOf("Northern Lights", "Paper Boats", "Slow Tide", "Glass Hours")[n % 4],
            artists = listOf(MediaItem(itemId = "artist", name = "The Example Band")),
            album = MediaItem(itemId = "album", name = "Quiet Hours"),
        ),
    )
}

private val previewActions = QueueActions({}, {}, {}, {}, {}, { _, _ -> }, {}, {}, {}, {}, {}, {})

@Composable
private fun QueuePanelPreview(queue: QueueList?) {
    CasaAmpTheme {
        Box(modifier = Modifier.fillMaxSize().background(CasaTheme.colors.background)) {
            QueuePanel(visible = true, partyOn = false, endlessMix = false, playingFrom = PlayingFrom("Quiet Hours", endless = false, page = null), queue = queue, baseUrl = "https://music.example.com", message = null, actions = previewActions, onClose = {})
        }
    }
}

@Preview(device = "id:tv_1080p")
@Composable
private fun QueuePanelCurrentPreview() =
    QueuePanelPreview(QueueList(queueId = "living", items = previewItems, total = previewItems.size, currentItemId = "item-4"))

@Preview(device = "id:tv_1080p")
@Composable
private fun QueuePanelAutoplayPreview() =
    QueuePanelPreview(QueueList("living", previewItems, previewItems.size, "item-4", autoplay = Autoplay(enabled = true, at = 6)))

@Preview(device = "id:tv_1080p")
@Composable
private fun QueuePanelEmptyPreview() =
    QueuePanelPreview(QueueList(queueId = "living", items = emptyList(), total = 0, currentItemId = null))

@Preview(device = "id:tv_1080p")
@Composable
private fun QueuePanelLoadingPreview() = QueuePanelPreview(queue = null)

@Preview(device = "id:tv_1080p")
@Composable
private fun QueuePanelFailedPreview() =
    QueuePanelPreview(QueueList(queueId = "living", items = emptyList(), total = 14, currentItemId = null, failed = true))

@Preview(device = "id:tv_1080p")
@Composable
private fun QueueRowSourcesPreview() {
    SourcePreviewFrame {
        Column(modifier = Modifier.width(panelPreviewWidth), verticalArrangement = Arrangement.spacedBy(CasaSpace.small)) {
            previewSources.forEachIndexed { index, source ->
                Box(modifier = Modifier.height(rowPreviewHeight).background(CasaTheme.colors.fillFocused, CasaTheme.shapes.card)) {
                    QueueRowContent(item = previewItems[index], artUrl = null, mark = PartyMark.entries.getOrNull(index), placement = Placement.Upcoming, focused = true, tier = previewLine(source).tier)
                }
            }
        }
    }
}

private val panelPreviewWidth = 560.dp
private val rowPreviewHeight = 72.dp
