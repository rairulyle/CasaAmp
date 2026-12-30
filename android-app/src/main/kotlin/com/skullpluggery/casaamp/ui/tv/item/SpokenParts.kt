package com.skullpluggery.casaamp.ui.tv.item

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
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
import com.skullpluggery.casaamp.core.library.Listened
import com.skullpluggery.casaamp.core.model.Chapter
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.formatTime
import com.skullpluggery.casaamp.core.playback.NowPlaying
import com.skullpluggery.casaamp.core.playback.isOn
import com.skullpluggery.casaamp.core.playback.listenedTo
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.ui.common.CasaSurface
import com.skullpluggery.casaamp.ui.common.ExpandableRowHeight
import com.skullpluggery.casaamp.ui.common.LocalListened
import com.skullpluggery.casaamp.ui.common.PlayingMark
import com.skullpluggery.casaamp.ui.common.byTouch
import com.skullpluggery.casaamp.ui.common.listenedLine
import com.skullpluggery.casaamp.ui.common.theme.CasaFocus
import com.skullpluggery.casaamp.ui.tv.nowplaying.rememberPosition
import kotlinx.coroutines.launch

private const val DESCRIPTION_LINES = 3

/* With keys the page moves from row to row, so what does not fit the screen could not be read. */
private const val OPEN_DESCRIPTION_LINES = 14
private val descriptionMaxWidth = 720.dp
private val numberWidth = 48.dp

/* Room for the focus around the words, which start where the headings do. */
private val textInset = CasaSpace.small

/* What plays, and where it is, for the page of an item to follow. */
@Stable
class Playing(val now: NowPlaying? = null, val position: () -> Double = { 0.0 })

/* A state, so that a position that moves on recomposes only what shows it. */
@Composable
internal fun listenedOf(item: MediaItem, playing: Playing): State<Listened?> {
    val known = LocalListened.current
    if (!playing.now.isOn(item)) return remember(item, known) { mutableStateOf(known.of(item)) }
    val position = rememberPosition(playing.position)
    return remember(item, known, playing, position) { derivedStateOf { playing.now.listenedTo(item, known) { position.value } } }
}

@Composable
internal fun listenedLineOf(listened: Listened?, new: String = ""): String {
    val stopped = stringResource(R.string.listened_partly)
    val playing = stringResource(R.string.listened_playing)
    return listenedLine(listened, played = stringResource(R.string.listened_played), stoppedAt = { stopped.format(it) }, playingAt = { playing.format(it) }, new = new)
}

/* The first lines; a press shows the rest, where there is more. `onOpened` is called once that is laid out. */
@Composable
internal fun Description(text: String, onOpened: suspend () -> Unit, modifier: Modifier = Modifier) {
    var open by rememberSaveable { mutableStateOf(false) }
    var cut by remember(text) { mutableStateOf(false) }
    val opens = cut || open
    val scope = rememberCoroutineScope()
    CasaSurface(
        onClick = {
            open = !open
            if (open) scope.launch {
                /* The first frame to come lays it out, the second one knows its new size. */
                repeat(2) { withFrameNanos {} }
                onOpened()
            }
        },
        pressable = opens,
        shape = ClickableSurfaceDefaults.shape(CasaTheme.shapes.card),
        colors = CasaFocus.colors(container = Color.Transparent),
        border = CasaFocus.border(CasaTheme.shapes.card),
        scale = CasaFocus.still,
        modifier = modifier.offset(x = -textInset).widthIn(max = descriptionMaxWidth).focusProperties { canFocus = opens },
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
            modifier = Modifier.padding(textInset),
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
