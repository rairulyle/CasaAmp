package com.skullpluggery.casaamp.ui.tv.nowplaying

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.model.RepeatMode
import com.skullpluggery.casaamp.ui.common.theme.CasaColors
import com.skullpluggery.casaamp.ui.common.theme.CasaFocus
import com.skullpluggery.casaamp.ui.common.theme.CasaSpace
import com.skullpluggery.casaamp.ui.common.theme.CasaType

private val buttonSize = 52.dp
private val iconSize = 26.dp
private val labelMaxWidth = 280.dp

class PlaybackModes(val shuffle: Boolean, val repeat: RepeatMode)

@Composable
fun SideButtons(
    speakerName: String,
    speakerAvailable: Boolean,
    modes: PlaybackModes?,
    showQueue: Boolean,
    speakerFocus: FocusRequester,
    queueFocus: FocusRequester,
    onOpenSpeakers: () -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onOpenQueue: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(CasaSpace.medium),
    ) {
        SideButton(
            icon = Icons.Rounded.Speaker,
            label = speakerName,
            alwaysLabelled = true,
            dimmed = !speakerAvailable,
            onClick = onOpenSpeakers,
            modifier = Modifier.focusRequester(speakerFocus),
        )
        if (modes != null) {
            SideButton(
                icon = Icons.Rounded.Shuffle,
                label = stringResource(if (modes.shuffle) R.string.shuffle_on else R.string.shuffle_off),
                active = modes.shuffle,
                onClick = onToggleShuffle,
            )
            SideButton(
                icon = if (modes.repeat == RepeatMode.ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                label = stringResource(modes.repeat.label()),
                active = modes.repeat == RepeatMode.ALL || modes.repeat == RepeatMode.ONE,
                onClick = onCycleRepeat,
            )
        }
        if (showQueue) {
            SideButton(
                icon = Icons.AutoMirrored.Rounded.QueueMusic,
                label = stringResource(R.string.action_queue),
                alwaysLabelled = true,
                onClick = onOpenQueue,
                modifier = Modifier.focusRequester(queueFocus),
            )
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
private fun SideButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    active: Boolean? = null,
    alwaysLabelled: Boolean = false,
    dimmed: Boolean = false,
) {
    var focused by remember { mutableStateOf(false) }
    Row(
        horizontalArrangement = Arrangement.spacedBy(CasaSpace.medium),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (alwaysLabelled || focused) {
            Text(
                text = label,
                style = CasaType.body,
                color = when {
                    focused -> CasaColors.text
                    dimmed -> CasaColors.textTertiary
                    else -> CasaColors.textSecondary
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = labelMaxWidth),
            )
        }
        Surface(
            onClick = onClick,
            modifier = modifier.size(buttonSize).onFocusChanged { focused = it.isFocused },
            shape = ClickableSurfaceDefaults.shape(CasaSpace.pillShape),
            colors = CasaFocus.colors(),
            border = CasaFocus.border(CasaSpace.pillShape),
            scale = CasaFocus.scale,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = when (active) {
                    true -> CasaColors.playing
                    false -> CasaColors.textTertiary
                    null -> LocalContentColor.current
                },
                modifier = Modifier.size(iconSize).align(Alignment.Center),
            )
        }
    }
}
