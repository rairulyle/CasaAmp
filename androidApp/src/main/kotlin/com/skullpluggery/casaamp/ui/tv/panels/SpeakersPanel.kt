package com.skullpluggery.casaamp.ui.tv.panels

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Input
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.SpeakerGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.model.PlaybackState
import com.skullpluggery.casaamp.core.model.Player
import com.skullpluggery.casaamp.core.model.PlayerMedia
import com.skullpluggery.casaamp.ui.common.theme.CasaAmpTheme
import com.skullpluggery.casaamp.ui.common.theme.CasaColors
import com.skullpluggery.casaamp.ui.common.theme.CasaFocus
import com.skullpluggery.casaamp.ui.common.theme.CasaSpace
import com.skullpluggery.casaamp.ui.common.theme.CasaType

private const val VOLUME_STEP = 5
private const val VOLUME_REPEAT_MILLIS = 150L
private const val MAX_VOLUME = 100f
private val rowHeight = 64.dp
private val speakerIconSize = 28.dp
private val controlSize = 40.dp
private val controlIconSize = 20.dp
private val pillIconSize = 18.dp
private val levelTrackHeight = 4.dp
private val levelNumberWidth = 32.dp
private val confirmKeys = setOf(Key.DirectionCenter, Key.Enter, Key.NumPadEnter)

class SpeakerEntry(
    val player: Player,
    val selected: Boolean,
    val grouped: Boolean,
    val groupable: Boolean,
    val canMoveHere: Boolean,
    val leaderName: String?,
)

class SpeakerActions(
    val select: (String) -> Unit,
    val changeVolume: (String, Int) -> Unit,
    val toggleMuted: (String) -> Unit,
    val toggleGroup: (String) -> Unit,
    val moveQueueTo: (String) -> Unit,
)

@Composable
fun SpeakersPanel(visible: Boolean, speakers: List<SpeakerEntry>, actions: SpeakerActions, onClose: () -> Unit) {
    SidePanel(visible = visible, title = stringResource(R.string.action_speakers), onClose = onClose) {
        SpeakersContent(speakers = speakers, actions = actions)
    }
}

@Composable
private fun ColumnScope.SpeakersContent(speakers: List<SpeakerEntry>, actions: SpeakerActions) {
    val latest by rememberUpdatedState(speakers)
    val messageFocus = remember { FocusRequester() }
    val rowFocus = remember { mutableMapOf<String, FocusRequester>() }
    val focusOf = { id: String -> rowFocus.getOrPut(id) { FocusRequester() } }
    val empty = speakers.isEmpty()

    LaunchedEffect(empty) {
        val target = latest.firstOrNull { it.selected } ?: latest.firstOrNull()
        if (target == null) messageFocus.requestFocus() else focusOf(target.player.playerId).requestFocus()
    }

    if (empty) {
        PanelMessage(text = stringResource(R.string.speakers_none), focus = messageFocus)
    } else {
        val scroll = rememberScrollState()
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .fadingEdges(top = scroll.canScrollBackward, bottom = scroll.canScrollForward)
                .verticalScroll(scroll)
                .padding(CasaSpace.small),
            verticalArrangement = Arrangement.spacedBy(CasaSpace.medium),
        ) {
            speakers.forEachIndexed { index, entry ->
                SpeakerCard(
                    entry = entry,
                    rowFocus = focusOf(entry.player.playerId),
                    previous = speakers.getOrNull(index - 1)?.let { focusOf(it.player.playerId) },
                    next = speakers.getOrNull(index + 1)?.let { focusOf(it.player.playerId) },
                    actions = actions,
                )
            }
        }
    }
}

@Composable
private fun SpeakerCard(
    entry: SpeakerEntry,
    rowFocus: FocusRequester,
    previous: FocusRequester?,
    next: FocusRequester?,
    actions: SpeakerActions,
) {
    val player = entry.player
    val id = player.playerId
    val volumeDownFocus = remember { FocusRequester() }
    Column(
        modifier = Modifier
            .background(if (entry.selected) CasaColors.glass else Color.Transparent, CasaSpace.cardShape)
            .focusGroup(),
    ) {
        Surface(
            onClick = { actions.select(id) },
            enabled = player.available,
            modifier = Modifier
                .fillMaxWidth()
                .height(rowHeight)
                .focusRequester(rowFocus)
                .focusProperties {
                    up = previous ?: FocusRequester.Default
                    down = next ?: FocusRequester.Default
                    if (player.available) right = volumeDownFocus
                },
            shape = ClickableSurfaceDefaults.shape(CasaSpace.cardShape),
            colors = CasaFocus.colors(container = Color.Transparent),
            border = CasaFocus.border(CasaSpace.cardShape),
            scale = CasaFocus.wideScale,
        ) {
            SpeakerRowContent(entry)
        }
        if (player.available) {
            VolumeControls(
                player = player,
                firstFocus = volumeDownFocus,
                rowFocus = rowFocus,
                onChange = { delta -> actions.changeVolume(id, delta) },
                onToggleMuted = { actions.toggleMuted(id) },
            )
            if (entry.groupable || entry.canMoveHere) {
                Row(
                    modifier = Modifier.padding(start = CasaSpace.small, end = CasaSpace.small, bottom = CasaSpace.small),
                    horizontalArrangement = Arrangement.spacedBy(CasaSpace.small),
                ) {
                    if (entry.groupable) {
                        Pill(
                            icon = Icons.Rounded.Link,
                            label = R.string.speaker_group,
                            active = entry.grouped,
                            onClick = { actions.toggleGroup(id) },
                        )
                    }
                    if (entry.canMoveHere) {
                        Pill(
                            icon = Icons.AutoMirrored.Rounded.Input,
                            label = R.string.speaker_move_here,
                            active = false,
                            onClick = {
                                rowFocus.requestFocus()
                                actions.moveQueueTo(id)
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SpeakerRowContent(entry: SpeakerEntry) {
    val player = entry.player
    Row(
        modifier = Modifier.fillMaxSize().padding(horizontal = CasaSpace.small),
        horizontalArrangement = Arrangement.spacedBy(CasaSpace.control),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = if (player.groupMembers.size > 1) Icons.Rounded.SpeakerGroup else Icons.Rounded.Speaker,
            contentDescription = null,
            tint = if (entry.selected) CasaColors.playing else LocalContentColor.current,
            modifier = Modifier.size(speakerIconSize),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(text = player.name, style = CasaType.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                text = speakerStatus(entry),
                style = CasaType.caption,
                color = if (player.available) CasaColors.textSecondary else CasaColors.textTertiary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (entry.selected) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = stringResource(R.string.speaker_selected),
                tint = CasaColors.playing,
                modifier = Modifier.size(controlIconSize),
            )
        }
    }
}

@Composable
private fun speakerStatus(entry: SpeakerEntry): String {
    val player = entry.player
    return when {
        !player.available -> stringResource(R.string.speaker_unavailable)
        entry.leaderName != null -> stringResource(R.string.speaker_grouped_with, entry.leaderName)
        player.playbackState == PlaybackState.PLAYING ->
            player.currentMedia?.title?.takeIf { it.isNotEmpty() } ?: stringResource(R.string.speaker_playing)
        player.playbackState == PlaybackState.PAUSED -> stringResource(R.string.speaker_paused)
        else -> stringResource(R.string.speaker_idle)
    }
}

@Composable
private fun VolumeControls(
    player: Player,
    firstFocus: FocusRequester,
    rowFocus: FocusRequester,
    onChange: (Int) -> Unit,
    onToggleMuted: () -> Unit,
) {
    val muted = player.volumeMuted == true
    Row(
        modifier = Modifier.padding(start = CasaSpace.small, end = CasaSpace.small, bottom = CasaSpace.small),
        horizontalArrangement = Arrangement.spacedBy(CasaSpace.small),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ControlButton(
            icon = Icons.Rounded.Remove,
            label = R.string.speaker_volume_down,
            onClick = { onChange(-VOLUME_STEP) },
            repeats = true,
            modifier = Modifier.focusRequester(firstFocus).focusProperties { left = rowFocus },
        )
        VolumeLevel(level = player.volumeLevel, muted = muted, modifier = Modifier.weight(1f))
        ControlButton(
            icon = Icons.Rounded.Add,
            label = R.string.speaker_volume_up,
            onClick = { onChange(VOLUME_STEP) },
            repeats = true,
        )
        ControlButton(
            icon = if (muted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
            label = if (muted) R.string.speaker_unmute else R.string.speaker_mute,
            onClick = onToggleMuted,
            tint = if (muted) CasaColors.error else null,
        )
    }
}

@Composable
private fun VolumeLevel(level: Int?, muted: Boolean, modifier: Modifier = Modifier) {
    val fill = if (muted) CasaColors.textTertiary else CasaColors.text
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(CasaSpace.small),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .height(levelTrackHeight)
                .background(CasaColors.track, CasaSpace.pillShape),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(((level ?: 0) / MAX_VOLUME).coerceIn(0f, 1f))
                    .background(fill, CasaSpace.pillShape),
            )
        }
        Text(
            text = level?.toString() ?: "–",
            style = CasaType.timecode,
            color = if (muted) CasaColors.textTertiary else CasaColors.textSecondary,
            textAlign = TextAlign.End,
            modifier = Modifier.widthIn(min = levelNumberWidth),
        )
    }
}

/* TV Surfaces ignore OK key repeats, so held volume buttons act on the repeats themselves, throttled. */
private fun Modifier.repeatingClick(lastAt: () -> Long, setLastAt: (Long) -> Unit, onClick: () -> Unit) =
    onPreviewKeyEvent { event ->
        if (event.key !in confirmKeys) return@onPreviewKeyEvent false
        if (event.type == KeyEventType.KeyDown) {
            val native = event.nativeKeyEvent
            if (native.repeatCount == 0 || native.eventTime - lastAt() >= VOLUME_REPEAT_MILLIS) {
                setLastAt(native.eventTime)
                onClick()
            }
        }
        true
    }

@Composable
private fun ControlButton(
    icon: ImageVector,
    @StringRes label: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    repeats: Boolean = false,
    tint: Color? = null,
) {
    val lastAt = remember { mutableLongStateOf(0L) }
    val keys = if (repeats) {
        Modifier.repeatingClick({ lastAt.longValue }, { lastAt.longValue = it }, onClick)
    } else {
        Modifier
    }
    Surface(
        onClick = onClick,
        modifier = modifier.then(keys).size(controlSize),
        shape = ClickableSurfaceDefaults.shape(CasaSpace.pillShape),
        colors = CasaFocus.colors(),
        border = CasaFocus.border(CasaSpace.pillShape),
        scale = CasaFocus.scale,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = stringResource(label),
            tint = tint ?: LocalContentColor.current,
            modifier = Modifier.size(controlIconSize).align(Alignment.Center),
        )
    }
}

@Composable
private fun Pill(icon: ImageVector, @StringRes label: Int, active: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = ClickableSurfaceDefaults.shape(CasaSpace.pillShape),
        colors = CasaFocus.colors(),
        border = CasaFocus.border(CasaSpace.pillShape),
        scale = CasaFocus.scale,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = CasaSpace.medium, vertical = CasaSpace.small),
            horizontalArrangement = Arrangement.spacedBy(CasaSpace.small),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (active) CasaColors.playing else LocalContentColor.current,
                modifier = Modifier.size(pillIconSize),
            )
            Text(text = stringResource(label), style = CasaType.caption, maxLines = 1)
        }
    }
}

private val previewSpeakers = listOf(
    SpeakerEntry(
        player = Player(playerId = "bedroom", name = "Bedroom", playbackState = PlaybackState.PAUSED, volumeLevel = 30),
        selected = false,
        grouped = false,
        groupable = false,
        canMoveHere = true,
        leaderName = null,
    ),
    SpeakerEntry(
        player = Player(
            playerId = "kitchen",
            name = "Kitchen",
            playbackState = PlaybackState.PLAYING,
            volumeLevel = 45,
            volumeMuted = true,
            syncedTo = "living",
        ),
        selected = false,
        grouped = true,
        groupable = true,
        canMoveHere = true,
        leaderName = "Living Room",
    ),
    SpeakerEntry(
        player = Player(
            playerId = "living",
            name = "Living Room",
            playbackState = PlaybackState.PLAYING,
            volumeLevel = 60,
            groupMembers = listOf("living", "kitchen"),
            currentMedia = PlayerMedia(title = "Northern Lights"),
        ),
        selected = true,
        grouped = false,
        groupable = false,
        canMoveHere = false,
        leaderName = null,
    ),
    SpeakerEntry(
        player = Player(playerId = "office", name = "Office", available = false),
        selected = false,
        grouped = false,
        groupable = false,
        canMoveHere = false,
        leaderName = null,
    ),
)

private val previewActions = SpeakerActions({}, { _, _ -> }, {}, {}, {})

@Composable
private fun SpeakersPanelPreview(speakers: List<SpeakerEntry>) {
    CasaAmpTheme {
        Box(modifier = Modifier.fillMaxSize().background(CasaColors.background)) {
            SpeakersPanel(visible = true, speakers = speakers, actions = previewActions, onClose = {})
        }
    }
}

@Preview(device = "id:tv_1080p")
@Composable
private fun SpeakersPanelGroupedPreview() = SpeakersPanelPreview(previewSpeakers)

@Preview(device = "id:tv_1080p")
@Composable
private fun SpeakersPanelEmptyPreview() = SpeakersPanelPreview(emptyList())
