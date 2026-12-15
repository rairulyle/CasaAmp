package com.skullpluggery.casaamp.ui.common

import androidx.annotation.StringRes
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType
import com.skullpluggery.casaamp.ui.common.theme.CasaAmpTheme
import com.skullpluggery.casaamp.ui.common.theme.CasaColors
import com.skullpluggery.casaamp.ui.common.theme.CasaFocus
import com.skullpluggery.casaamp.ui.common.theme.CasaSpace
import com.skullpluggery.casaamp.ui.common.theme.CasaType

val TrackRowHeight = 64.dp
private val leadSize = 48.dp
private val actionSize = 40.dp
private val actionIconSize = 20.dp
private const val SKELETON_ROWS = 6

class TrackActions(val playNext: (MediaItem) -> Unit, val addToQueue: (MediaItem) -> Unit)

@Composable
fun TrackRow(
    track: MediaItem,
    artUrl: String?,
    number: Int?,
    onClick: () -> Unit,
    actions: TrackActions,
    modifier: Modifier = Modifier,
) {
    val rowFocus = remember { FocusRequester() }
    val firstActionFocus = remember { FocusRequester() }
    var actionsOpen by remember { mutableStateOf(false) }
    LaunchedEffect(actionsOpen) { if (actionsOpen) firstActionFocus.requestFocus() }
    val act = { action: (MediaItem) -> Unit ->
        action(track)
        rowFocus.requestFocus()
    }
    Column(
        modifier = modifier
            .background(if (actionsOpen) CasaColors.glass else Color.Transparent, CasaSpace.cardShape)
            .onFocusChanged { if (!it.hasFocus) actionsOpen = false }
            .focusGroup(),
    ) {
        Surface(
            onClick = onClick,
            modifier = Modifier
                .fillMaxWidth()
                .height(TrackRowHeight)
                .focusRequester(rowFocus)
                .onFocusChanged { if (it.isFocused) actionsOpen = false }
                .onPreviewKeyEvent { event ->
                    val opensActions = event.key == Key.DirectionRight && event.type == KeyEventType.KeyDown
                    if (opensActions) actionsOpen = true
                    opensActions
                },
            shape = ClickableSurfaceDefaults.shape(CasaSpace.cardShape),
            colors = CasaFocus.colors(container = Color.Transparent),
            border = CasaFocus.border(CasaSpace.cardShape),
            scale = CasaFocus.wideScale,
        ) {
            TrackRowContent(track = track, artUrl = artUrl, number = number)
        }
        if (actionsOpen) {
            TrackRowActions(
                firstFocus = firstActionFocus,
                rowFocus = rowFocus,
                onPlayNext = { act(actions.playNext) },
                onAddToQueue = { act(actions.addToQueue) },
            )
        }
    }
}

@Composable
private fun TrackRowContent(track: MediaItem, artUrl: String?, number: Int?) {
    Row(
        modifier = Modifier.fillMaxSize().padding(horizontal = CasaSpace.small),
        horizontalArrangement = Arrangement.spacedBy(CasaSpace.control),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (number != null) {
            Box(modifier = Modifier.size(leadSize), contentAlignment = Alignment.Center) {
                Text(text = number.toString(), style = CasaType.timecode, color = CasaColors.textTertiary)
            }
        } else {
            Artwork(url = artUrl, modifier = Modifier.size(leadSize), shape = CasaSpace.cardShape)
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(text = track.name, style = CasaType.body, color = CasaColors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (track.artistNames.isNotEmpty()) {
                Text(
                    text = track.artistNames,
                    style = CasaType.caption,
                    color = CasaColors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (track.duration > 0) {
            Text(text = formatTime(track.duration.toDouble()), style = CasaType.timecode, color = CasaColors.textTertiary)
        }
    }
}

@Composable
private fun TrackRowActions(firstFocus: FocusRequester, rowFocus: FocusRequester, onPlayNext: () -> Unit, onAddToQueue: () -> Unit) {
    var focusedLabel by remember { mutableStateOf<Int?>(null) }
    val onFocused = { label: Int -> focusedLabel = label }
    Row(
        modifier = Modifier
            .padding(start = CasaSpace.small, top = CasaSpace.small, bottom = CasaSpace.small)
            .onFocusChanged { if (!it.hasFocus) focusedLabel = null },
        horizontalArrangement = Arrangement.spacedBy(CasaSpace.small),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ActionButton(
            icon = Icons.AutoMirrored.Rounded.PlaylistPlay,
            label = R.string.action_play_next,
            onClick = onPlayNext,
            onFocused = onFocused,
            modifier = Modifier.focusRequester(firstFocus).focusProperties { left = rowFocus },
        )
        ActionButton(Icons.AutoMirrored.Rounded.PlaylistAdd, R.string.action_add_to_queue, onAddToQueue, onFocused)
        Text(
            text = focusedLabel?.let { stringResource(it) }.orEmpty(),
            style = CasaType.caption,
            color = CasaColors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = CasaSpace.small),
        )
    }
}

@Composable
private fun ActionButton(
    icon: ImageVector,
    @StringRes label: Int,
    onClick: () -> Unit,
    onFocused: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    CasaIconButton(
        icon = icon,
        contentDescription = stringResource(label),
        onClick = onClick,
        size = actionSize,
        iconSize = actionIconSize,
        modifier = modifier.onFocusChanged { if (it.isFocused) onFocused(label) },
    )
}

@Composable
fun SkeletonTrackRows(modifier: Modifier = Modifier) {
    val pulse by rememberSkeletonPulse()
    Column(
        modifier = modifier.graphicsLayer { alpha = pulse },
        verticalArrangement = Arrangement.spacedBy(CasaSpace.small),
    ) {
        repeat(SKELETON_ROWS) {
            Row(
                modifier = Modifier.height(TrackRowHeight).padding(horizontal = CasaSpace.small),
                horizontalArrangement = Arrangement.spacedBy(CasaSpace.control),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(modifier = Modifier.size(leadSize).background(CasaColors.glass, CasaSpace.cardShape))
                Column(verticalArrangement = Arrangement.spacedBy(CasaSpace.small)) {
                    Box(modifier = Modifier.size(MediaCardWidth * 1.5f, CasaSpace.medium).background(CasaColors.glass, CasaSpace.cardShape))
                    Box(modifier = Modifier.size(MediaCardWidth, CasaSpace.control).background(CasaColors.glass, CasaSpace.cardShape))
                }
            }
        }
    }
}

/* Track lists move a whole row at a time, so the row at the top edge is never cut through. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun rememberTrackListSpec(): BringIntoViewSpec {
    val density = LocalDensity.current
    return remember(density) {
        with(density) { SlotSpec(room = CasaSpace.control.toPx(), pitch = (TrackRowHeight + CasaSpace.small).toPx()) }
    }
}

internal val previewTracks = listOf(
    "Northern Lights" to 212,
    "Paper Boats" to 187,
    "A Very Long Song Title That Keeps Going Well Past the Edge of the Row" to 254,
    "Slow Tide" to 301,
    "Glass Hours" to 3_725,
).mapIndexed { index, (name, seconds) ->
    previewItem(MediaType.TRACK, name, artists = "The Example Band").copy(duration = seconds, trackNumber = index + 1)
}

internal val previewTrackActions = TrackActions({}, {})

@Preview(device = "id:tv_1080p")
@Composable
private fun TrackRowPreview() {
    CasaAmpTheme {
        Column(
            modifier = Modifier.background(CasaColors.background).padding(CasaSpace.edgeHorizontal),
            verticalArrangement = Arrangement.spacedBy(CasaSpace.small),
        ) {
            previewTracks.forEachIndexed { index, track ->
                TrackRow(track = track, artUrl = null, number = (index + 1).takeIf { index < 2 }, onClick = {}, actions = previewTrackActions)
            }
            SkeletonTrackRows()
        }
    }
}
