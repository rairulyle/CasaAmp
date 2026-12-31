package com.skullpluggery.casaamp.ui.tv.panels

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.theme.Themes
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaThemePreview
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.theme.ThemedBackdrop
import com.skullpluggery.casaamp.theme.fadingIntoBackground
import com.skullpluggery.casaamp.ui.common.ComingRow
import com.skullpluggery.casaamp.ui.common.LoadingRing
import com.skullpluggery.casaamp.ui.common.LocalPanelComes
import com.skullpluggery.casaamp.ui.common.LocalWindowLayout
import com.skullpluggery.casaamp.ui.common.MessageTone
import com.skullpluggery.casaamp.ui.common.PlaybackMessage
import com.skullpluggery.casaamp.ui.common.focusedByKeysOnly
import com.skullpluggery.casaamp.ui.common.lastOf
import com.skullpluggery.casaamp.ui.common.textOf
import com.skullpluggery.casaamp.ui.common.theme.CasaAmpTheme
import com.skullpluggery.casaamp.ui.common.theme.tryRequestFocus
import com.skullpluggery.casaamp.ui.tv.frame.MessageSays
import com.skullpluggery.casaamp.ui.tv.frame.PillWords
import com.skullpluggery.casaamp.ui.tv.frame.color
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNotNull

internal val fadeLength = 32.dp

/* Lines up a panel's own text with what its rows hold: the list's room for their focus and their own padding. */
val PanelIndent = CasaSpace.small * 2

/* Where a panel's content ends: above the keyboard, so that what it would cover scrolls into view. A television moves the
   whole window for its keyboard. */
internal fun panelFloor(edge: Dp, keyboard: WindowInsets, television: Boolean): WindowInsets =
    WindowInsets(bottom = edge).let { if (television) it else it.union(keyboard.only(WindowInsetsSides.Bottom)) }

/* Everything the app opens over a screen, in the one design. The window decides whether it rises from its bottom edge or stands
   at its side. `words` is for a panel whose title changes with its pages, `typed` for one that opens with the
   keyboard, which leaves no room to be halfway up. */
@Composable
fun AppPanel(
    visible: Boolean,
    title: String,
    onClose: () -> Unit,
    subtitle: String? = null,
    message: PlaybackMessage? = null,
    typed: Boolean = false,
    words: @Composable () -> Unit = { PanelWords(title, subtitle) },
    action: @Composable RowScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    if (LocalWindowLayout.current.panelRises) {
        SheetPanel(visible, whole = typed, message, onClose) { comes, room -> PanelBody(visible, comes, title, words, action, room, content) }
    } else {
        SidePanel(visible, onClose) { comes, room ->
            PanelBody(visible, comes, title, words, action, room) {
                Column(modifier = Modifier.weight(1f), content = content)
                MessageLine(message.takeIf { visible })
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PanelBody(
    visible: Boolean,
    comes: Boolean,
    title: String,
    words: @Composable () -> Unit,
    action: @Composable RowScope.() -> Unit,
    room: Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val open by rememberUpdatedState(visible)
    Column(
        modifier = Modifier
            /* A page of the panel leaves by its side, not over the screen behind. */
            .clipToBounds()
            .keepsFocus(open = visible)
            .focusProperties { onExit = { if (open) cancelFocusChange() } }
            .focusGroup()
            .then(room),
    ) {
        CompositionLocalProvider(LocalPanelComes provides comes) {
            if (LocalWindowLayout.current.panelTitleShown(WindowInsets.isImeVisible)) {
                PanelHeader(title = title, words = words, action = action)
                Spacer(modifier = Modifier.height(CasaSpace.medium))
            }
            content()
        }
    }
}

/* Focus that an open panel loses was not moved but dropped: what had it is gone, and the screen behind would take it. A
   panel that knows better than the first thing in it asks for focus itself, within the first frame. */
@Composable
private fun Modifier.keepsFocus(open: Boolean): Modifier {
    val panelFocus = remember { FocusRequester() }
    var focused by remember { mutableStateOf(false) }
    var drops by remember { mutableIntStateOf(0) }
    LaunchedEffect(drops, open) {
        if (drops == 0 || !open) return@LaunchedEffect
        repeat(2) { withFrameNanos {} }
        if (!focused) panelFocus.tryRequestFocus()
    }
    return this
        .onFocusChanged {
            if (focused && !it.hasFocus) drops++
            focused = it.hasFocus
        }
        .focusRequester(panelFocus)
}

/* The title, then the panel's own buttons, which by touch go under a title that they would leave too little room. */
@Composable
private fun PanelHeader(title: String, words: @Composable () -> Unit, action: @Composable RowScope.() -> Unit) {
    val television = LocalWindowLayout.current.television
    Layout(
        contents = listOf(
            words,
            { Text(text = title, style = CasaType.screenTitle, maxLines = 1, softWrap = false) },
            { Row(horizontalArrangement = Arrangement.spacedBy(CasaSpace.medium), verticalAlignment = Alignment.CenterVertically, content = action) },
        ),
        modifier = Modifier.fillMaxWidth().padding(horizontal = PanelIndent),
    ) { (said, whole, buttons), constraints ->
        val acting = buttons.first().measure(Constraints(maxWidth = constraints.maxWidth))
        val beside = constraints.maxWidth - if (acting.width > 0) acting.width + CasaSpace.medium.roundToPx() else 0
        val under = !television && acting.width > 0 && whole.first().maxIntrinsicWidth(Constraints.Infinity) > beside
        val text = said.first().measure(Constraints(maxWidth = (if (under) constraints.maxWidth else beside).coerceAtLeast(0)))
        val first = maxOf(text.height, if (under) 0 else acting.height)
        val underTop = first + CasaSpace.small.roundToPx()
        layout(constraints.maxWidth, if (under) underTop + acting.height else first) {
            text.place(0, (first - text.height) / 2)
            if (under) acting.place(0, underTop) else acting.place(constraints.maxWidth - acting.width, (first - acting.height) / 2)
        }
    }
}

@Composable
internal fun PanelWords(title: String, subtitle: String?) {
    Column {
        Text(
            text = title,
            style = CasaType.screenTitle,
            color = CasaTheme.colors.text,
            maxLines = 1,
            overflow = if (LocalWindowLayout.current.television) TextOverflow.Clip else TextOverflow.Ellipsis,
        )
        val shown = lastOf(subtitle)
        ComingRow(visible = subtitle != null) {
            Text(
                text = shown.orEmpty(),
                style = CasaType.caption,
                color = CasaTheme.colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

fun Modifier.fadingEdges(top: Boolean, bottom: Boolean): Modifier =
    if (!top && !bottom) {
        this
    } else {
        fadingIntoBackground(inPanel = true) {
            clipRect { this@fadingIntoBackground.drawContent() }
            val fade = fadeLength.toPx()
            if (top) fadeBand(0f, fade, topAlpha = 1f, bottomAlpha = 0f)
            if (bottom) fadeBand(size.height - fade, size.height, topAlpha = 0f, bottomAlpha = 1f)
        }
    }

/* For a row of a panel's list: what appears or goes above it moves it, and opening makes it larger. While it has focus the list
   then follows, so that all of it shows, clear of the fade at the edges. A scroll itself does not count: it moves the list,
   not the row in it. */
@Composable
internal fun Modifier.staysShown(): Modifier {
    val requester = remember { BringIntoViewRequester() }
    val edge = with(LocalDensity.current) { fadeLength.toPx() }
    var focused by remember { mutableStateOf(false) }
    var size by remember { mutableStateOf(IntSize.Zero) }
    var top by remember { mutableStateOf<Float?>(null) }
    LaunchedEffect(requester, edge) {
        snapshotFlow { top?.to(size) }.filterNotNull().drop(1).collectLatest {
            if (focused) requester.bringIntoView(Rect(0f, -edge, size.width.toFloat(), size.height + edge))
        }
    }
    return this
        .onFocusChanged { focused = it.hasFocus }
        .bringIntoViewRequester(requester)
        .onPlaced {
            size = it.size
            top = it.positionInParent().y
        }
}

@Composable
private fun MessageLine(message: PlaybackMessage?) {
    val said = lastOf(message)
    ComingRow(visible = message != null, gap = CasaSpace.medium) {
        MessageSays(Modifier.padding(horizontal = PanelIndent)) { said?.let { PillWords(textOf(it), it.tone.color) } }
    }
}

/* The only focusable thing in a panel with nothing listed, so focus stays inside the panel. */
@Composable
fun PanelMessage(text: String, focus: FocusRequester, modifier: Modifier = Modifier) {
    Text(text = text, style = CasaType.body, color = CasaTheme.colors.textSecondary, modifier = modifier.standsForList(focus))
}

@Composable
internal fun PanelLoading(focus: FocusRequester) {
    val label = stringResource(R.string.speaker_awaited)
    LoadingRing(Modifier.standsForList(focus).semantics { contentDescription = label })
}

@Composable
private fun Modifier.standsForList(focus: FocusRequester): Modifier = this
    .padding(horizontal = PanelIndent, vertical = CasaSpace.medium)
    .focusRequester(focus)
    .focusedByKeysOnly()
    .focusable()

@Preview(device = "id:tv_1080p")
@Composable
private fun AppPanelPreview() {
    CasaThemePreview(Themes.dynamic) {
        CasaAmpTheme {
            Box(modifier = Modifier.fillMaxSize()) {
                ThemedBackdrop()
                AppPanel(
                    visible = true,
                    title = "Queue",
                    subtitle = "14 items",
                    message = PlaybackMessage(R.string.playback_failed, MessageTone.Error),
                    onClose = {},
                ) {
                    PanelMessage(text = "The queue is empty.", focus = remember { FocusRequester() })
                }
            }
        }
    }
}
