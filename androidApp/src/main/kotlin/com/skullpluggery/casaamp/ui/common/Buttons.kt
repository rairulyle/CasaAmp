package com.skullpluggery.casaamp.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.ui.common.theme.CasaColors
import com.skullpluggery.casaamp.ui.common.theme.CasaFocus
import com.skullpluggery.casaamp.ui.common.theme.CasaSpace
import com.skullpluggery.casaamp.ui.common.theme.CasaType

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
) {
    val repeats = repeatIntervalMillis?.let { Modifier.repeatingClick(rememberKeyThrottle(it), onClick) } ?: Modifier
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.then(repeats).size(size),
        shape = ClickableSurfaceDefaults.shape(CasaSpace.pillShape),
        colors = CasaFocus.colors(),
        border = CasaFocus.border(CasaSpace.pillShape),
        scale = CasaFocus.scale,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint ?: LocalContentColor.current,
            modifier = Modifier.size(iconSize).align(Alignment.Center),
        )
    }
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
    selected: Boolean? = null,
) {
    Surface(
        onClick = onClick,
        modifier = if (selected == null) modifier else modifier.semantics { this.selected = selected },
        shape = ClickableSurfaceDefaults.shape(CasaSpace.pillShape),
        colors = when (selected) {
            null, true -> CasaFocus.colors()
            false -> CasaFocus.colors(container = Color.Transparent, content = CasaColors.textSecondary)
        },
        border = CasaFocus.border(CasaSpace.pillShape),
        scale = CasaFocus.scale,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = CasaSpace.medium, vertical = CasaSpace.small),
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
            Text(text = text, style = style, color = textColor ?: Color.Unspecified, maxLines = 1)
        }
    }
}
