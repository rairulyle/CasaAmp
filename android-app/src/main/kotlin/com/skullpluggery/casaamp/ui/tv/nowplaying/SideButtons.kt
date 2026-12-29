package com.skullpluggery.casaamp.ui.tv.nowplaying

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
    val timer = sleepTimer?.let { faceOf(it) }
    val timerRuns = timer?.active == true
    val towardLyrics = lyricsFocus?.let { Modifier.focusProperties { left = it } } ?: Modifier
    val inRow = labels == SideLabels.AboveRow
    Arranged(labels, line = focusedLabel.value ?: detailsLine(speakerName, timer?.label.takeIf { timerRuns }), named = focusedLabel.value != null, modifier = if (inRow) modifier else modifier.then(towardLyrics)) {
        SideButton(
            icon = Icons.Rounded.Speaker,
            label = speakerName,
            labels = shown,
            alwaysLabelled = true,
            dimmed = !speakerAvailable,
            onClick = onOpenSpeakers,
            modifier = Modifier.focusRequester(speakerFocus).then(if (inRow) towardLyrics else Modifier),
        )
        if (timer != null) {
            SideButton(
                face = timer,
                labels = shown,
                alwaysLabelled = timerRuns,
                labelledOverLyrics = timerRuns,
                onClick = onCycleSleepTimer,
            )
        }
        if (lyrics != null) {
            SideButton(faceOf(lyrics), labels = shown, onClick = lyrics.toggle)
        }
        if (modes != null) {
            SideButton(shuffleFace(modes.shuffle), labels = shown, onClick = onToggleShuffle)
            SideButton(faceOf(modes.repeat), labels = shown, onClick = onCycleRepeat)
        }
        if (like != null) {
            SideButton(faceOf(like), labels = shown, onClick = { onToggleLike(like) })
        }
        if (playingItem?.mediaType == MediaType.TRACK) {
            MenuAnchor(addToPlaylist(playingItem, playlists), onOpen = onMenu) { open ->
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

/* How an action shows, wherever it stands. `active` is null for one that has no state. */
internal class ActionFace(val icon: ImageVector, val label: String, val active: Boolean? = null)

@Composable
internal fun faceOf(sleepTimer: SleepTimer) = ActionFace(
    icon = Icons.Rounded.Bedtime,
    label = when (sleepTimer) {
        SleepTimer.Off -> stringResource(R.string.sleep_timer_off)
        is SleepTimer.Minutes -> stringResource(R.string.sleep_timer_minutes, sleepTimer.count)
        SleepTimer.EndOfTrack -> stringResource(R.string.sleep_timer_end_of_track)
    },
    active = sleepTimer != SleepTimer.Off,
)

@Composable
internal fun faceOf(lyrics: LyricsShown) = ActionFace(
    icon = Icons.Rounded.Lyrics,
    label = stringResource(
        when {
            lyrics.on && !lyrics.present -> R.string.lyrics_none
            lyrics.on -> R.string.lyrics_on
            else -> R.string.lyrics_off
        },
    ),
    active = lyrics.on && lyrics.present,
)

@Composable
internal fun shuffleFace(on: Boolean) = ActionFace(Icons.Rounded.Shuffle, stringResource(if (on) R.string.shuffle_on else R.string.shuffle_off), on)

@Composable
internal fun faceOf(repeat: RepeatMode?): ActionFace = when (repeat) {
    RepeatMode.ALL -> ActionFace(Icons.Rounded.Repeat, stringResource(R.string.repeat_all), true)
    RepeatMode.ONE -> ActionFace(Icons.Rounded.RepeatOne, stringResource(R.string.repeat_one), true)
    RepeatMode.OFF, RepeatMode.UNKNOWN, null -> ActionFace(Icons.Rounded.Repeat, stringResource(R.string.repeat_off), false)
}

@Composable
internal fun faceOf(like: PlayingLike): ActionFace {
    val mark = LocalLikes.current.markOf(like.item)
    val label = stringResource(mark.label)
    return ActionFace(mark.icon, like.song?.let { stringResource(R.string.like_of_song, label, it.title) } ?: label, mark.liked)
}

/* For the track it was opened for, also when the next one starts meanwhile. */
internal fun addToPlaylist(playing: MediaItem, playlists: PlaylistChoice, onAdded: () -> Unit = {}): MenuContent = { close ->
    val track = remember { playing }
    PlaylistMenu(playlists) {
        close()
        onAdded()
        playlists.add(track, it)
    }
}

@Stable
private class LabelPlace(val place: SideLabels, val focused: MutableState<String?>)

@Composable
private fun Arranged(labels: SideLabels, line: String, named: Boolean, modifier: Modifier, buttons: @Composable () -> Unit) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(CasaSpace.small), horizontalAlignment = if (labels == SideLabels.AboveRow) Alignment.Start else Alignment.End) {
        if (labels == SideLabels.AboveRow) {
            Text(
                text = line,
                style = CasaType.body,
                color = if (named) CasaTheme.colors.text else CasaTheme.colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(CasaSpace.small / 2)) { buttons() }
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
private fun SideButton(
    face: ActionFace,
    labels: LabelPlace,
    onClick: () -> Unit,
    alwaysLabelled: Boolean = false,
    labelledOverLyrics: Boolean = false,
) = SideButton(face.icon, face.label, labels, onClick, active = face.active, alwaysLabelled = alwaysLabelled, labelledOverLyrics = labelledOverLyrics)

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
