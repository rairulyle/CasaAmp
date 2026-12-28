package com.skullpluggery.casaamp.ui.tv.item

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.model.Chapter
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.formatTime
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.ui.common.CasaSurface
import com.skullpluggery.casaamp.ui.common.ExpandableRowHeight
import com.skullpluggery.casaamp.ui.common.PlayingMark
import com.skullpluggery.casaamp.ui.common.byTouch
import com.skullpluggery.casaamp.ui.common.listenedLine
import com.skullpluggery.casaamp.ui.common.theme.CasaFocus

private const val DESCRIPTION_LINES = 3

/* With keys the page moves from row to row, so what does not fit the screen could not be read. */
private const val OPEN_DESCRIPTION_LINES = 14
private val descriptionMaxWidth = 720.dp
private val numberWidth = 48.dp

@Composable
internal fun listenedLineOf(item: MediaItem, new: String = ""): String {
    val template = stringResource(R.string.listened_partly)
    return listenedLine(item, played = stringResource(R.string.listened_played), stoppedAt = { template.format(it) }, new = new)
}

/* The first lines; a press shows the rest, where there is more. */
@Composable
internal fun Description(text: String, modifier: Modifier = Modifier) {
    var open by rememberSaveable { mutableStateOf(false) }
    var cut by remember(text) { mutableStateOf(false) }
    val opens = cut || open
    CasaSurface(
        onClick = { open = !open },
        pressable = opens,
        shape = ClickableSurfaceDefaults.shape(CasaTheme.shapes.card),
        colors = CasaFocus.colors(container = Color.Transparent),
        border = CasaFocus.border(CasaTheme.shapes.card),
        scale = CasaFocus.wideScale,
        modifier = modifier.widthIn(max = descriptionMaxWidth).focusProperties { canFocus = opens },
    ) {
        Text(
            text = text,
            style = CasaType.body,
            color = CasaTheme.colors.textSecondary,
            maxLines = when {
                !open -> DESCRIPTION_LINES
                byTouch() -> Int.MAX_VALUE
                else -> OPEN_DESCRIPTION_LINES
            },
            overflow = TextOverflow.Ellipsis,
            onTextLayout = { if (!open) cut = it.hasVisualOverflow },
            modifier = Modifier.padding(CasaSpace.small),
        )
    }
}

@Composable
internal fun ChapterRow(chapter: Chapter, number: Int, playing: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    CasaSurface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().height(ExpandableRowHeight),
        shape = ClickableSurfaceDefaults.shape(CasaTheme.shapes.card),
        colors = CasaFocus.colors(container = Color.Transparent),
        border = CasaFocus.border(CasaTheme.shapes.card),
        scale = CasaFocus.wideScale,
    ) {
        Row(
            modifier = Modifier.fillMaxSize().padding(horizontal = CasaSpace.small),
            horizontalArrangement = Arrangement.spacedBy(CasaSpace.control),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(modifier = Modifier.size(numberWidth), contentAlignment = Alignment.Center) {
                Text(text = number.toString(), style = CasaType.timecode, color = CasaTheme.colors.textTertiary)
            }
            Text(
                text = chapter.name.ifBlank { stringResource(R.string.item_chapter, number) },
                style = CasaType.body,
                color = if (playing) CasaTheme.colors.accent else CasaTheme.colors.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (playing) PlayingMark()
            Text(text = formatTime(chapter.start), style = CasaType.timecode, color = CasaTheme.colors.textTertiary)
        }
    }
}
