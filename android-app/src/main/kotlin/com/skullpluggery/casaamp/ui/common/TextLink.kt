package com.skullpluggery.casaamp.ui.common

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.core.model.DETAIL_SEPARATOR
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.ui.common.theme.CasaFocus

/* The room for the focus ring at each end of a link's text. A caller lines the text up by starting that much earlier. */
val TextLinkRoom = CasaSpace.small

/* A line of secondary text that opens something on OK. Without focus, or with nothing to open, it reads as plain text. */
@Composable
fun TextLink(text: String, style: TextStyle, onClick: (() -> Unit)?, modifier: Modifier = Modifier, focusable: Boolean = true) {
    CasaSurface(
        onClick = { onClick?.invoke() },
        pressable = focusable && onClick != null,
        modifier = modifier.focusProperties { canFocus = focusable && onClick != null },
        shape = ClickableSurfaceDefaults.shape(CasaTheme.shapes.pill),
        colors = CasaFocus.colors(container = Color.Transparent),
        border = CasaFocus.border(CasaTheme.shapes.pill),
        scale = CasaFocus.scale,
    ) {
        Text(
            text = text,
            style = style,
            color = CasaTheme.colors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = TextLinkRoom, vertical = CasaSpace.focusRingWidth),
        )
    }
}

/* Between a link and what follows it: the room at the links' ends spaces it. */
@Composable
fun LinkSeparator(style: TextStyle) = Text(text = DETAIL_SEPARATOR.trim(), style = style, color = CasaTheme.colors.textSecondary)

/* How two texts share a line too short for both: the shorter keeps its width while it takes no more than half. */
internal fun sharedWidths(room: Int, first: Int, second: Int): Pair<Int, Int> {
    val half = room / 2
    return when {
        first + second <= room -> first to second
        first <= half -> first to room - first
        second <= half -> room - second to second
        else -> half to room - half
    }
}
