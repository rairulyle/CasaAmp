package com.skullpluggery.casaamp.ui.tv.nowplaying

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Forward30
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay30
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
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.ui.common.CasaIconButton

val TransportHeight = 64.dp
private val skipButtonSize = 52.dp
private val skipIconSize = 28.dp
private val playIconSize = 36.dp

@Composable
fun Transport(
    isPlaying: Boolean,
    canSkip: Boolean,
    skipSeconds: Int?,
    playPauseFocus: FocusRequester,
    up: FocusRequester,
    right: FocusRequester,
    onPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onSkip: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.focusProperties {
            this.up = up
            down = FocusRequester.Cancel
        },
        horizontalArrangement = Arrangement.spacedBy(if (skipSeconds == null) CasaSpace.medium else CasaSpace.small),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (canSkip) {
            TransportButton(Icons.Rounded.SkipPrevious, stringResource(R.string.action_previous), skipButtonSize, skipIconSize, onPrevious)
        }
        skipSeconds?.let { TransportButton(Icons.Rounded.Replay30, stringResource(R.string.action_skip_back), skipButtonSize, skipIconSize, { onSkip(-it) }) }
        TransportButton(
            icon = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
            label = stringResource(if (isPlaying) R.string.action_pause else R.string.action_play),
            size = TransportHeight,
            iconSize = playIconSize,
            onClick = onPlayPause,
            modifier = Modifier.focusRequester(playPauseFocus).then(if (canSkip || skipSeconds != null) Modifier else Modifier.exitRight(right)),
        )
        skipSeconds?.let {
            TransportButton(
                icon = Icons.Rounded.Forward30,
                label = stringResource(R.string.action_skip_forward),
                size = skipButtonSize,
                iconSize = skipIconSize,
                onClick = { onSkip(it) },
                modifier = if (canSkip) Modifier else Modifier.exitRight(right),
            )
        }
        if (canSkip) {
            TransportButton(Icons.Rounded.SkipNext, stringResource(R.string.action_next), skipButtonSize, skipIconSize, onNext, Modifier.exitRight(right))
        }
    }
}

/* The side buttons can sit above the row (vinyl mode), outside the beam the focus search follows by itself. */
private fun Modifier.exitRight(target: FocusRequester) = focusProperties { right = target }

@Composable
private fun TransportButton(
    icon: ImageVector,
    label: String,
    size: Dp,
    iconSize: Dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) = CasaIconButton(icon, label, onClick, size, iconSize, modifier)
