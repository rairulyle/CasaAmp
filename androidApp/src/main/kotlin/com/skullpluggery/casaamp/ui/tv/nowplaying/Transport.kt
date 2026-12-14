package com.skullpluggery.casaamp.ui.tv.nowplaying

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.Surface
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.ui.common.theme.CasaFocus
import com.skullpluggery.casaamp.ui.common.theme.CasaSpace

val TransportHeight = 64.dp
private val skipButtonSize = 52.dp
private val skipIconSize = 28.dp
private val playIconSize = 36.dp

@Composable
fun Transport(
    isPlaying: Boolean,
    hasQueue: Boolean,
    playPauseFocus: FocusRequester,
    up: FocusRequester,
    onPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.focusProperties { this.up = up },
        horizontalArrangement = Arrangement.spacedBy(CasaSpace.medium),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (hasQueue) {
            TransportButton(Icons.Rounded.SkipPrevious, R.string.action_previous, skipButtonSize, skipIconSize, onPrevious)
        }
        TransportButton(
            icon = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
            label = if (isPlaying) R.string.action_pause else R.string.action_play,
            size = TransportHeight,
            iconSize = playIconSize,
            onClick = onPlayPause,
            modifier = Modifier.focusRequester(playPauseFocus),
        )
        if (hasQueue) {
            TransportButton(Icons.Rounded.SkipNext, R.string.action_next, skipButtonSize, skipIconSize, onNext)
        }
    }
}

@Composable
private fun TransportButton(
    icon: ImageVector,
    label: Int,
    size: Dp,
    iconSize: Dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        modifier = modifier.size(size),
        shape = ClickableSurfaceDefaults.shape(CasaSpace.pillShape),
        colors = CasaFocus.colors(),
        border = CasaFocus.border(CasaSpace.pillShape),
        scale = CasaFocus.scale,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = stringResource(label),
            modifier = Modifier.size(iconSize).align(Alignment.Center),
        )
    }
}
