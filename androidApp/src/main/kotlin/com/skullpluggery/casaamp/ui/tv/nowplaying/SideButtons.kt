package com.skullpluggery.casaamp.ui.tv.nowplaying

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.Timeline
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.model.RepeatMode
import com.skullpluggery.casaamp.core.playback.SleepTimer
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaType
import kotlin.math.roundToInt

private val buttonSize = 52.dp
private val smallestButton = 40.dp
private val iconSize = 26.dp
private val labelMaxWidth = 280.dp

class PlaybackModes(val shuffle: Boolean, val repeat: RepeatMode)

@Composable
fun SideButtons(
    speakerName: String,
    speakerAvailable: Boolean,
    modes: PlaybackModes?,
    lyricsOn: Boolean?,
    sleepTimer: SleepTimer,
    showQueue: Boolean,
    showAudioPath: Boolean,
    speakerFocus: FocusRequester,
    queueFocus: FocusRequester,
    pathFocus: FocusRequester,
    onOpenSpeakers: () -> Unit,
    onOpenAudioPath: () -> Unit,
    onToggleLyrics: () -> Unit,
    onCycleSleepTimer: () -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onOpenQueue: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val lyricsFocus = remember { FocusRequester() }
    val belowLyrics = remember { FocusRequester() }
    FittedColumn(spacing = CasaSpace.small, modifier = modifier) {
        SideButton(
            icon = Icons.Rounded.Speaker,
            label = speakerName,
            alwaysLabelled = true,
            dimmed = !speakerAvailable,
            onClick = onOpenSpeakers,
            modifier = Modifier.focusRequester(speakerFocus),
        )
        if (lyricsOn != null) {
            /* Two in one row: a seventh row does not fit beside the turntable. The focus search looks straight up and
               down first, where the sleep timer has none of the column's buttons. */
            SideButtonRow(
                SideAction(
                    icon = Icons.Rounded.Bedtime,
                    label = labelOf(sleepTimer),
                    active = sleepTimer != SleepTimer.Off,
                    alwaysLabelled = sleepTimer != SleepTimer.Off,
                    onClick = onCycleSleepTimer,
                    modifier = Modifier.focusProperties {
                        up = speakerFocus
                        right = lyricsFocus
                        if (modes != null || showAudioPath || showQueue) down = belowLyrics
                    },
                ),
                SideAction(
                    icon = Icons.Rounded.Lyrics,
                    label = stringResource(if (lyricsOn) R.string.lyrics_on else R.string.lyrics_off),
                    active = lyricsOn,
                    onClick = onToggleLyrics,
                    modifier = Modifier.focusRequester(lyricsFocus),
                ),
            )
        }
        if (modes != null) {
            SideButton(
                icon = Icons.Rounded.Shuffle,
                label = stringResource(if (modes.shuffle) R.string.shuffle_on else R.string.shuffle_off),
                active = modes.shuffle,
                onClick = onToggleShuffle,
                modifier = Modifier.focusRequester(belowLyrics),
            )
            SideButton(
                icon = if (modes.repeat == RepeatMode.ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                label = stringResource(modes.repeat.label()),
                active = modes.repeat == RepeatMode.ALL || modes.repeat == RepeatMode.ONE,
                onClick = onCycleRepeat,
            )
        }
        if (showAudioPath) {
            SideButton(
                icon = Icons.Rounded.Timeline,
                label = stringResource(R.string.audio_path_title),
                onClick = onOpenAudioPath,
                modifier = Modifier.focusRequester(pathFocus).then(if (modes == null) Modifier.focusRequester(belowLyrics) else Modifier),
            )
        }
        if (showQueue) {
            SideButton(
                icon = Icons.AutoMirrored.Rounded.QueueMusic,
                label = stringResource(R.string.action_queue),
                alwaysLabelled = true,
                onClick = onOpenQueue,
                modifier = Modifier.focusRequester(queueFocus)
                    .then(if (modes == null && !showAudioPath) Modifier.focusRequester(belowLyrics) else Modifier),
            )
        }
    }
}

/* Shrinks a stack taller than its space to fit, but never so far that a button is smaller than 40 dp: a
   smaller one is hard to read from the sofa. */
internal fun sideButtonsScale(contentHeight: Int, available: Int): Float =
    if (contentHeight <= available) 1f else (available.toFloat() / contentHeight).coerceAtLeast(smallestButton / buttonSize)

/* Stacks the buttons right-aligned. When the space it gets is short (vinyl mode's right column at a large
   font scale), the gaps close first, then the whole stack shrinks, so it does not cross the title above or
   the progress bar below unless that would shrink a button below 40 dp. */
@Composable
private fun FittedColumn(spacing: Dp, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Layout(content = content, modifier = modifier) { measurables, constraints ->
        val rows = measurables.map { it.measure(constraints.copy(minWidth = 0, minHeight = 0, maxHeight = Constraints.Infinity)) }
        val total = rows.sumOf { it.height }
        val available = if (constraints.hasBoundedHeight) constraints.maxHeight else Int.MAX_VALUE
        val gaps = (rows.size - 1).coerceAtLeast(0)
        val gap = if (gaps == 0) 0 else ((available - total) / gaps).coerceIn(0, spacing.roundToPx())
        val scale = sideButtonsScale(total, available)
        val width = rows.maxOfOrNull { it.width } ?: 0
        layout(width, if (scale < 1f) (total * scale).roundToInt() else total + gap * gaps) {
            var y = 0f
            rows.forEach { row ->
                val x = width - row.width
                if (scale < 1f) {
                    row.placeWithLayer(x, y.roundToInt()) {
                        scaleX = scale
                        scaleY = scale
                        transformOrigin = TransformOrigin(1f, 0f)
                    }
                } else {
                    row.place(x, y.roundToInt())
                }
                y += row.height * scale + gap
            }
        }
    }
}

@StringRes
private fun RepeatMode.label() = when (this) {
    RepeatMode.ALL -> R.string.repeat_all
    RepeatMode.ONE -> R.string.repeat_one
    RepeatMode.OFF, RepeatMode.UNKNOWN -> R.string.repeat_off
}

@Composable
private fun labelOf(sleepTimer: SleepTimer): String = when (sleepTimer) {
    SleepTimer.Off -> stringResource(R.string.sleep_timer_off)
    is SleepTimer.Minutes -> stringResource(R.string.sleep_timer_minutes, sleepTimer.count)
    SleepTimer.EndOfTrack -> stringResource(R.string.sleep_timer_end_of_track)
}

private class SideAction(
    val icon: ImageVector,
    val label: String,
    val onClick: () -> Unit,
    val modifier: Modifier = Modifier,
    val active: Boolean? = null,
    val alwaysLabelled: Boolean = false,
    val dimmed: Boolean = false,
)

@Composable
private fun SideButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    active: Boolean? = null,
    alwaysLabelled: Boolean = false,
    dimmed: Boolean = false,
) = SideButtonRow(SideAction(icon, label, onClick, modifier, active, alwaysLabelled, dimmed))

/* One label for the row, left of its buttons: the focused one's, else that of the one that always shows its own. */
@Composable
private fun SideButtonRow(vararg actions: SideAction) {
    var focused by remember { mutableStateOf<Int?>(null) }
    val named = focused?.let(actions::getOrNull) ?: actions.firstOrNull { it.alwaysLabelled }
    Row(
        horizontalArrangement = Arrangement.spacedBy(CasaSpace.medium),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (named != null) {
            Text(
                text = named.label,
                style = CasaType.body,
                color = when {
                    focused != null -> CasaTheme.colors.text
                    named.dimmed -> CasaTheme.colors.textTertiary
                    else -> CasaTheme.colors.textSecondary
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = labelMaxWidth),
            )
        }
        actions.forEachIndexed { index, action ->
            ControlIconButton(
                icon = action.icon,
                contentDescription = action.label,
                onClick = action.onClick,
                size = buttonSize,
                iconSize = iconSize,
                modifier = action.modifier.onFocusChanged {
                    if (it.isFocused) focused = index else if (focused == index) focused = null
                },
                tint = when (action.active) {
                    true -> CasaTheme.colors.accent
                    false -> CasaTheme.colors.textTertiary
                    null -> null
                },
            )
        }
    }
}
