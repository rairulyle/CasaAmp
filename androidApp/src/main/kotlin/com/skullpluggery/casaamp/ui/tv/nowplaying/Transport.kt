package com.skullpluggery.casaamp.ui.tv.nowplaying

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.ui.common.CasaIconButton
import com.skullpluggery.casaamp.ui.common.theme.CasaColors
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
    right: FocusRequester,
    onPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.focusProperties {
            this.up = up
            down = FocusRequester.Cancel
        },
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
            modifier = Modifier.focusRequester(playPauseFocus).then(if (hasQueue) Modifier else Modifier.exitRight(right)),
        )
        if (hasQueue) {
            TransportButton(Icons.Rounded.SkipNext, R.string.action_next, skipButtonSize, skipIconSize, onNext, Modifier.exitRight(right))
        }
    }
}

/* The side buttons can sit above the row (vinyl mode), outside the beam the focus search follows by itself. */
private fun Modifier.exitRight(target: FocusRequester) = focusProperties { right = target }

@Composable
private fun TransportButton(
    icon: ImageVector,
    label: Int,
    size: Dp,
    iconSize: Dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) = GlassIconButton(icon, stringResource(label), onClick, size, iconSize, modifier)

// No live blur behind a control: it sits on an already soft image, and blurring it again costs a pass per frame.
@Composable
internal fun GlassIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    size: Dp,
    iconSize: Dp,
    modifier: Modifier = Modifier,
    tint: Color? = null,
) = Box(
    modifier = Modifier
        .background(CasaColors.controlGlass, CasaSpace.pillShape)
        .border(CasaSpace.hairline, CasaColors.glassEdge, CasaSpace.pillShape),
) {
    CasaIconButton(icon, contentDescription, onClick, size, iconSize, modifier, tint = tint)
}
