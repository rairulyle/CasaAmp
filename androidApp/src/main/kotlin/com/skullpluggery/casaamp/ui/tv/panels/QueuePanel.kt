package com.skullpluggery.casaamp.ui.tv.panels

import android.os.SystemClock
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.key
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.audio.listedQualityOf
import com.skullpluggery.casaamp.core.image.ArtSize
import com.skullpluggery.casaamp.core.image.artworkUrl
import com.skullpluggery.casaamp.core.model.AudioFormat
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.ProviderMapping
import com.skullpluggery.casaamp.core.model.QueueItem
import com.skullpluggery.casaamp.core.playback.QueueList
import com.skullpluggery.casaamp.core.theme.ThemeSpec
import com.skullpluggery.casaamp.core.theme.Themes
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.ui.common.Artwork
import com.skullpluggery.casaamp.ui.common.CasaPill
import com.skullpluggery.casaamp.ui.common.ExpandableRow
import com.skullpluggery.casaamp.ui.common.LocalProviderNames
import com.skullpluggery.casaamp.ui.common.RowAction
import com.skullpluggery.casaamp.ui.common.RowActions
import com.skullpluggery.casaamp.ui.common.RowText
import com.skullpluggery.casaamp.ui.common.SourcePreviewFrame
import com.skullpluggery.casaamp.ui.common.formatTime
import com.skullpluggery.casaamp.ui.common.pageActions
import com.skullpluggery.casaamp.ui.common.previewSourceInstances
import com.skullpluggery.casaamp.ui.common.theme.CasaAmpTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlin.time.Duration.Companion.seconds

private const val LOAD_MORE_AHEAD = 40
private val clearConfirmWindow = 3.seconds
private val artSize = 48.dp
private val markerSize = 20.dp

class QueueActions(
    val watch: (Boolean) -> Unit,
    val loadMore: () -> Unit,
    val retry: () -> Unit,
    val play: (String) -> Unit,
    val playNext: (String) -> Unit,
    val move: (String, Int) -> Unit,
    val remove: (String) -> Unit,
    val clear: () -> Unit,
    val openPage: (MediaItem) -> Unit,
)

private enum class QueuePhase { Loading, Failed, Empty, Items }

private enum class Placement { Played, Current, Upcoming }

@Composable
fun QueuePanel(visible: Boolean, queue: QueueList?, baseUrl: String, actions: QueueActions, onClose: () -> Unit) {
    SidePanel(
        visible = visible,
        title = stringResource(R.string.action_queue),
        subtitle = queue?.total?.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.queue_count, it, it) },
        onClose = onClose,
        action = { if (!queue?.items.isNullOrEmpty()) ClearButton(onClear = actions.clear) },
    ) {
        QueueContent(queue = queue, baseUrl = baseUrl, actions = actions)
    }
}

@Composable
private fun ClearButton(onClear: () -> Unit) {
    var armed by remember { mutableStateOf(false) }
    LaunchedEffect(armed) {
        if (armed) {
            delay(clearConfirmWindow)
            armed = false
        }
    }
    CasaPill(
        text = stringResource(if (armed) R.string.queue_clear_confirm else R.string.queue_clear),
        textColor = if (armed) CasaTheme.colors.error else null,
        onClick = {
            if (armed) onClear()
            armed = !armed
        },
    )
}

@Composable
private fun ColumnScope.QueueContent(queue: QueueList?, baseUrl: String, actions: QueueActions) {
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

    when (phase) {
        QueuePhase.Loading -> PanelMessage(text = stringResource(R.string.queue_loading), focus = messageFocus)
        QueuePhase.Empty -> PanelMessage(text = stringResource(R.string.queue_empty), focus = messageFocus)
        QueuePhase.Failed -> {
            Text(
                text = stringResource(R.string.queue_failed),
                style = CasaType.body,
                color = CasaTheme.colors.textSecondary,
                modifier = Modifier.padding(horizontal = CasaSpace.small, vertical = CasaSpace.medium),
            )
            RetryButton(onRetry = actions.retry, modifier = Modifier.focusRequester(messageFocus))
        }
        QueuePhase.Items -> {
            val items = queue!!.items
            val current = items.indexOfFirst { it.queueItemId == queue.currentItemId }
            val neighbourOf = { index: Int -> (items.getOrNull(index + 1) ?: items.getOrNull(index - 1))?.queueItemId }
            var playBlockedUntil by remember { mutableLongStateOf(0L) }
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .fadingEdges(top = listState.canScrollBackward, bottom = listState.canScrollForward),
                contentPadding = PaddingValues(CasaSpace.small),
                verticalArrangement = Arrangement.spacedBy(CasaSpace.small),
            ) {
                itemsIndexed(items, key = { _, item -> item.queueItemId }) { index, item ->
                    val id = item.queueItemId
                    QueueRow(
                        item = item,
                        artUrl = artworkUrl(baseUrl, item.art, ArtSize.S160),
                        placement = when {
                            index < current -> Placement.Played
                            index == current -> Placement.Current
                            else -> Placement.Upcoming
                        },
                        canPlayNext = index > current + 1,
                        canMoveUp = index > current + 1,
                        canMoveDown = index < queue.total - 1,
                        focusRequested = focusTarget == id,
                        onFocusRequestHandled = { focusTarget = null },
                        onPlay = { if (SystemClock.uptimeMillis() >= playBlockedUntil) actions.play(id) },
                        onPlayNext = {
                            focusTarget = neighbourOf(index)
                            actions.playNext(id)
                        },
                        onMove = { shift -> actions.move(id, shift) },
                        onOpenPage = actions.openPage,
                        onRemove = {
                            /* The OK press or key repeat that hit Remove can land on the row that takes focus next
                               and would play it. */
                            playBlockedUntil = SystemClock.uptimeMillis() + PLAY_AFTER_REMOVE_MILLIS
                            focusTarget = neighbourOf(index)
                            actions.remove(id)
                        },
                        modifier = Modifier.animateItem(),
                    )
                }
                if (queue.failed) {
                    item(key = MORE_KEY) { RetryButton(onRetry = actions.retry) }
                } else if (items.size < queue.total) {
                    item(key = MORE_KEY) {
                        Text(
                            text = stringResource(R.string.queue_loading),
                            style = CasaType.caption,
                            color = CasaTheme.colors.textTertiary,
                            modifier = Modifier.padding(CasaSpace.small),
                        )
                    }
                }
            }
        }
    }
}

private const val MORE_KEY = "more"
private const val PLAY_AFTER_REMOVE_MILLIS = 500L

@Composable
private fun RetryButton(onRetry: () -> Unit, modifier: Modifier = Modifier) =
    CasaPill(text = stringResource(R.string.queue_retry), onClick = onRetry, modifier = modifier.padding(CasaSpace.small))

@Composable
private fun QueueRow(
    item: QueueItem,
    artUrl: String?,
    placement: Placement,
    canPlayNext: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    focusRequested: Boolean,
    onFocusRequestHandled: () -> Unit,
    onPlay: () -> Unit,
    onPlayNext: () -> Unit,
    onMove: (Int) -> Unit,
    onRemove: () -> Unit,
    onOpenPage: (MediaItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    val rowFocus = remember { FocusRequester() }
    val firstActionFocus = remember { FocusRequester() }
    var actionsOpen by remember { mutableStateOf(false) }

    LaunchedEffect(focusRequested) {
        if (focusRequested) {
            rowFocus.requestFocus()
            onFocusRequestHandled()
        }
    }

    ExpandableRow(
        expanded = actionsOpen,
        onExpandedChange = { actionsOpen = it },
        canExpand = placement == Placement.Upcoming,
        onClick = onPlay,
        rowFocus = rowFocus,
        firstActionFocus = firstActionFocus,
        modifier = modifier,
        container = if (placement == Placement.Current) CasaTheme.colors.fill else Color.Transparent,
        actions = {
            RowActions(
                actions = listOf(
                    RowAction(Icons.AutoMirrored.Rounded.PlaylistPlay, R.string.queue_play_next, onPlayNext, enabled = canPlayNext),
                    RowAction(Icons.Rounded.ArrowUpward, R.string.queue_move_up, { onMove(-1) }, enabled = canMoveUp),
                    RowAction(Icons.Rounded.ArrowDownward, R.string.queue_move_down, { onMove(1) }, enabled = canMoveDown),
                    RowAction(Icons.Rounded.Close, R.string.queue_remove, onRemove),
                ) + item.mediaItem?.let { pageActions(it, page = null, onOpenPage) }.orEmpty(),
                firstFocus = firstActionFocus,
                rowFocus = rowFocus,
            )
        },
    ) { focused ->
        QueueRowContent(item = item, artUrl = artUrl, placement = placement, focused = focused)
    }
}

@Composable
private fun QueueRowContent(item: QueueItem, artUrl: String?, placement: Placement, focused: Boolean) {
    val providers = LocalProviderNames.current
    val quality = remember(item, providers) { item.mediaItem?.let { listedQualityOf(it, providers) } }
    Row(
        modifier = Modifier.fillMaxSize().padding(horizontal = CasaSpace.small),
        horizontalArrangement = Arrangement.spacedBy(CasaSpace.control),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Artwork(url = artUrl, modifier = Modifier.size(artSize), shape = CasaTheme.shapes.card)
        RowText(
            line = quality,
            focused = focused,
            modifier = Modifier.weight(1f),
            title = {
                Text(
                    text = item.title,
                    style = CasaType.body,
                    color = when (placement) {
                        Placement.Current -> CasaTheme.colors.accent
                        Placement.Played -> CasaTheme.colors.textSecondary
                        Placement.Upcoming -> CasaTheme.colors.text
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            details = item.subtitle.takeIf { it.isNotEmpty() }?.let { subtitle ->
                {
                    Text(
                        text = subtitle,
                        style = CasaType.caption,
                        color = if (placement == Placement.Played) CasaTheme.colors.textTertiary else CasaTheme.colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            },
        )
        if (placement == Placement.Current) {
            Icon(
                imageVector = Icons.Rounded.GraphicEq,
                contentDescription = stringResource(R.string.queue_now_playing),
                tint = CasaTheme.colors.accent,
                modifier = Modifier.size(markerSize),
            )
        } else {
            item.duration?.takeIf { it > 0 }?.let {
                Text(text = formatTime(it.toDouble()), style = CasaType.caption, color = CasaTheme.colors.textTertiary)
            }
        }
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

private val previewActions = QueueActions({}, {}, {}, {}, {}, { _, _ -> }, {}, {}, {})

@Composable
private fun QueuePanelPreview(queue: QueueList?) {
    CasaAmpTheme {
        Box(modifier = Modifier.fillMaxSize().background(CasaTheme.colors.background)) {
            QueuePanel(visible = true, queue = queue, baseUrl = "https://music.example.com", actions = previewActions, onClose = {})
        }
    }
}

@Preview(device = "id:tv_1080p")
@Composable
private fun QueuePanelCurrentPreview() =
    QueuePanelPreview(QueueList(queueId = "living", items = previewItems, total = previewItems.size, currentItemId = "item-4"))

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

@Composable
private fun QueueRowSourcesPreview(spec: ThemeSpec) {
    SourcePreviewFrame(spec) {
        Column(modifier = Modifier.width(panelPreviewWidth), verticalArrangement = Arrangement.spacedBy(CasaSpace.small)) {
            previewSourceInstances.forEachIndexed { index, instance ->
                val item = previewItems[index].let { queued ->
                    queued.copy(
                        mediaItem = queued.mediaItem?.copy(
                            providerMappings = listOf(ProviderMapping("p$index", instance.substringBefore("--"), instance, true, null, AudioFormat("flac", 96_000, 24))),
                        ),
                    )
                }
                Box(modifier = Modifier.height(rowPreviewHeight).background(CasaTheme.colors.fillFocused, CasaTheme.shapes.card)) {
                    QueueRowContent(item = item, artUrl = null, placement = Placement.Upcoming, focused = true)
                }
            }
        }
    }
}

private val panelPreviewWidth = 560.dp
private val rowPreviewHeight = 72.dp

@Preview(device = "id:tv_1080p")
@Composable
private fun QueueRowSourcesDynamicPreview() = QueueRowSourcesPreview(Themes.dynamic)

@Preview(device = "id:tv_1080p")
@Composable
private fun QueueRowSourcesVinylPreview() = QueueRowSourcesPreview(Themes.vinyl)
