package com.skullpluggery.casaamp.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.HourglassEmpty
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceColors
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.ui.common.theme.CasaFocus

private val pillIconSize = 18.dp

// TV Surfaces ignore OK key repeats, so `repeatIntervalMillis` makes a held OK key act repeatedly, throttled.
@Composable
fun CasaIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    size: Dp,
    iconSize: Dp,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tint: Color? = null,
    repeatIntervalMillis: Long? = null,
    iconModifier: Modifier = Modifier,
) {
    val repeats = repeatIntervalMillis?.let { Modifier.repeatingClick(rememberKeyThrottle(it), onClick) } ?: Modifier
    CasaSurface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.then(repeats).size(size),
        shape = ClickableSurfaceDefaults.shape(CasaTheme.shapes.pill),
        colors = CasaFocus.colors(),
        border = CasaFocus.border(CasaTheme.shapes.pill),
        scale = CasaFocus.scale,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint ?: LocalContentColor.current,
            modifier = iconModifier.size(iconSize).align(Alignment.Center),
        )
    }
}

/* The face of every play and pause button, and what it is called. It says so once music takes long to be heard. */
internal fun playPauseFace(isPlaying: Boolean, showsStarting: Boolean): Pair<ImageVector, Int> = when {
    showsStarting -> Icons.Rounded.HourglassEmpty to R.string.playback_starting
    isPlaying -> Icons.Rounded.Pause to R.string.action_pause
    else -> Icons.Rounded.PlayArrow to R.string.action_play
}

@Composable
fun CasaPill(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: TextStyle = CasaType.body,
    textColor: Color? = null,
    icon: ImageVector? = null,
    iconTint: Color? = null,
    endIcon: ImageVector? = null,
    selected: Boolean? = null,
    colors: ClickableSurfaceColors? = null,
) {
    CasaSurface(
        onClick = onClick,
        modifier = if (selected == null) modifier else modifier.semantics { this.selected = selected },
        shape = ClickableSurfaceDefaults.shape(CasaTheme.shapes.pill),
        colors = colors ?: when (selected) {
            null, true -> CasaFocus.colors()
            false -> CasaFocus.colors(container = Color.Transparent, content = CasaTheme.colors.textSecondary)
        },
        border = CasaFocus.border(CasaTheme.shapes.pill),
        scale = CasaFocus.scale,
    ) {
        Row(
            modifier = Modifier.align(Alignment.CenterStart).padding(horizontal = CasaSpace.medium, vertical = CasaSpace.small),
            horizontalArrangement = Arrangement.spacedBy(CasaSpace.small),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            icon?.let {
                Icon(
                    imageVector = it,
                    contentDescription = null,
                    tint = iconTint ?: LocalContentColor.current,
                    modifier = Modifier.size(pillIconSize),
                )
            }
            Text(
                text = text,
                style = style,
                color = textColor ?: Color.Unspecified,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                /* A weight takes nothing in a row that scrolls sideways, where the text would vanish. */
                modifier = if (endIcon == null) Modifier else Modifier.weight(1f, fill = false),
            )
            endIcon?.let { Icon(imageVector = it, contentDescription = null, modifier = Modifier.size(pillIconSize)) }
        }
    }
}
