package com.skullpluggery.casaamp.ui.tv.nowplaying

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.LibraryAdd
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.library.PlayingLike
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType
import com.skullpluggery.casaamp.core.model.RepeatMode
import com.skullpluggery.casaamp.core.model.detailsLine
import com.skullpluggery.casaamp.core.playback.SleepTimer
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.theme.overArtCurrent
import com.skullpluggery.casaamp.ui.common.CasaIconButton
import com.skullpluggery.casaamp.ui.common.LocalLikes
import com.skullpluggery.casaamp.ui.common.LocalWindowLayout
import com.skullpluggery.casaamp.ui.common.MenuAnchor
import com.skullpluggery.casaamp.ui.common.MenuContent
import com.skullpluggery.casaamp.ui.common.PlaylistChoice
import com.skullpluggery.casaamp.ui.common.PlaylistMenu
import com.skullpluggery.casaamp.ui.common.markOf

private val buttonSize = 52.dp

/* Eight of them stand beside the record. */
private val rowButtonSize = 44.dp
private val iconSize = 26.dp
private val labelMaxWidth = 280.dp

class PlaybackModes(val shuffle: Boolean, val repeat: RepeatMode)

/* How the buttons stand and where their names show: stacked with the names at their left; stacked beside the lyrics,
   where only the focused button's name and a running sleep timer show, on a backing; or in a row, with one line above
   it for the focused button's name, or the speaker's and the timer's. */
enum class SideLabels { Beside, OverLyrics, AboveRow }

@Composable
fun SideButtons(
    speakerName: String,
    speakerAvailable: Boolean,
    labels: SideLabels,
    modes: PlaybackModes?,
    lyrics: LyricsShown?,
    sleepTimer: SleepTimer?,
    showQueue: Boolean,
    playingItem: MediaItem?,
    like: PlayingLike?,
    speakerFocus: FocusRequester,
    queueFocus: FocusRequester,
    lyricsFocus: FocusRequester?,
    onOpenSpeakers: () -> Unit,
    onToggleLike: (PlayingLike) -> Unit,
    playlists: PlaylistChoice,
    onMenu: (Boolean) -> Unit,
    onCycleSleepTimer: () -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onOpenQueue: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val focusedLabel = remember { mutableStateOf<String?>(null) }
    val shown = remember(labels) { LabelPlace(labels, focusedLabel) }
    val timerLabel = sleepTimer?.let { labelOf(it) }
    val timerRuns = sleepTimer != null && sleepTimer != SleepTimer.Off
    val towardLyrics = lyricsFocus?.let { Modifier.focusProperties { left = it } } ?: Modifier
    val inRow = labels == SideLabels.AboveRow
    Arranged(labels, line = focusedLabel.value ?: detailsLine(speakerName, timerLabel.takeIf { timerRuns }), named = focusedLabel.value != null, modifier = if (inRow) modifier else modifier.then(towardLyrics)) {
        SideButton(
            icon = Icons.Rounded.Speaker,
            label = speakerName,
            labels = shown,
            alwaysLabelled = true,
            dimmed = !speakerAvailable,
            onClick = onOpenSpeakers,
            modifier = Modifier.focusRequester(speakerFocus).then(if (inRow) towardLyrics else Modifier),
        )
        if (timerLabel != null) {
            SideButton(
                icon = Icons.Rounded.Bedtime,
                label = timerLabel,
                active = timerRuns,
                labels = shown,
                alwaysLabelled = timerRuns,
                labelledOverLyrics = timerRuns,
                onClick = onCycleSleepTimer,
            )
        }
        if (lyrics != null) {
            SideButton(
                icon = Icons.Rounded.Lyrics,
                label = stringResource(
                    when {
                        lyrics.on && !lyrics.present -> R.string.lyrics_none
                        lyrics.on -> R.string.lyrics_on
                        else -> R.string.lyrics_off
                    },
                ),
                active = lyrics.on && lyrics.present,
                labels = shown,
                onClick = lyrics.toggle,
            )
        }
        if (modes != null) {
            SideButton(
                icon = Icons.Rounded.Shuffle,
                label = stringResource(if (modes.shuffle) R.string.shuffle_on else R.string.shuffle_off),
                active = modes.shuffle,
                labels = shown,
                onClick = onToggleShuffle,
            )
            SideButton(
                icon = if (modes.repeat == RepeatMode.ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                label = stringResource(modes.repeat.label()),
                active = modes.repeat == RepeatMode.ALL || modes.repeat == RepeatMode.ONE,
                labels = shown,
                onClick = onCycleRepeat,
            )
        }
        if (like != null) {
            val mark = LocalLikes.current.markOf(like.item)
            val label = stringResource(mark.label)
            SideButton(
                icon = mark.icon,
                label = like.song?.let { stringResource(R.string.like_of_song, label, it.title) } ?: label,
                active = mark.liked,
                labels = shown,
                onClick = { onToggleLike(like) },
            )
        }
        if (playingItem?.mediaType == MediaType.TRACK) {
            /* The track it was opened for, also when the next one starts meanwhile. */
            val menu: MenuContent = { close ->
                val track = remember { playingItem }
                PlaylistMenu(playlists) {
                    close()
                    playlists.add(track, it)
                }
            }
            MenuAnchor(menu, onOpen = onMenu) { open ->
                SideButton(
                    icon = Icons.Rounded.LibraryAdd,
                    label = stringResource(R.string.action_add_to_playlist),
                    labels = shown,
                    onClick = open,
                )
            }
        }
        if (showQueue) {
            SideButton(
                icon = Icons.AutoMirrored.Rounded.QueueMusic,
                label = stringResource(R.string.action_queue),
                labels = shown,
                alwaysLabelled = true,
                onClick = onOpenQueue,
                modifier = Modifier.focusRequester(queueFocus),
            )
        }
    }
}

@Stable
private class LabelPlace(val place: SideLabels, val focused: MutableState<String?>)

@Composable
private fun Arranged(labels: SideLabels, line: String, named: Boolean, modifier: Modifier, buttons: @Composable () -> Unit) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(CasaSpace.small), horizontalAlignment = if (labels == SideLabels.AboveRow) Alignment.Start else Alignment.End) {
        if (labels == SideLabels.AboveRow) {
            if (!LocalWindowLayout.current.columnShort) Text(
                text = line,
                style = CasaType.body,
                color = if (named) CasaTheme.colors.text else CasaTheme.colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val perRow = LocalWindowLayout.current.sideButtonsPerRow
            FlowRow(
                modifier = if (perRow == Int.MAX_VALUE) Modifier else Modifier.fillMaxWidth(),
                horizontalArrangement = if (perRow == Int.MAX_VALUE) Arrangement.spacedBy(CasaSpace.small / 2) else Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(CasaSpace.small),
                maxItemsInEachRow = perRow,
            ) { buttons() }
        } else {
            buttons()
        }
    }
}

/* Keeps a line of text readable over the lyrics. */
@Composable
internal fun Modifier.labelBacking(): Modifier = this
    .background(CasaTheme.colors.overArtCurrent, CasaTheme.shapes.card)
    .padding(horizontal = CasaSpace.control, vertical = CasaSpace.small / 2)

@Composable
private fun labelOf(sleepTimer: SleepTimer): String = when (sleepTimer) {
    SleepTimer.Off -> stringResource(R.string.sleep_timer_off)
    is SleepTimer.Minutes -> stringResource(R.string.sleep_timer_minutes, sleepTimer.count)
    SleepTimer.EndOfTrack -> stringResource(R.string.sleep_timer_end_of_track)
}

@StringRes
private fun RepeatMode.label() = when (this) {
    RepeatMode.ALL -> R.string.repeat_all
    RepeatMode.ONE -> R.string.repeat_one
    RepeatMode.OFF, RepeatMode.UNKNOWN -> R.string.repeat_off
}

@Composable
private fun SideButton(
    icon: ImageVector,
    label: String,
    labels: LabelPlace,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    active: Boolean? = null,
    alwaysLabelled: Boolean = false,
    labelledOverLyrics: Boolean = false,
    dimmed: Boolean = false,
) {
    var focused by remember { mutableStateOf(false) }
    if (labels.place == SideLabels.AboveRow) {
        DisposableEffect(focused, label) {
            if (focused) labels.focused.value = label
            onDispose { if (labels.focused.value == label) labels.focused.value = null }
        }
    }
    Row(
        horizontalArrangement = Arrangement.spacedBy(CasaSpace.medium),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val labelled = when (labels.place) {
            SideLabels.Beside -> alwaysLabelled || focused
            SideLabels.OverLyrics -> labelledOverLyrics || focused
            SideLabels.AboveRow -> false
        }
        if (labelled) {
            Text(
                text = label,
                style = CasaType.body,
                color = when {
                    focused -> CasaTheme.colors.text
                    dimmed -> CasaTheme.colors.textTertiary
                    else -> CasaTheme.colors.textSecondary
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = labelMaxWidth).then(if (labels.place == SideLabels.OverLyrics) Modifier.labelBacking() else Modifier),
            )
        }
        CasaIconButton(
            icon = icon,
            contentDescription = label,
            onClick = onClick,
            size = if (labels.place == SideLabels.AboveRow) rowButtonSize else buttonSize,
            iconSize = iconSize,
            modifier = modifier.onFocusChanged { focused = it.isFocused },
            tint = when (active) {
                true -> CasaTheme.colors.accent
                false -> CasaTheme.colors.textTertiary
                null -> null
            },
        )
    }
}
