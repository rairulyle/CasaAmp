package com.skullpluggery.casaamp.ui.tv.frame

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.layout.BarArrangement
import com.skullpluggery.casaamp.core.session.ConnectionNotice
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.theme.overArtCurrent
import com.skullpluggery.casaamp.ui.common.LocalWindowLayout
import com.skullpluggery.casaamp.ui.common.TextLink
import com.skullpluggery.casaamp.ui.common.WindowLayout
import com.skullpluggery.casaamp.ui.tv.nowplaying.handleRoom
import com.skullpluggery.casaamp.ui.tv.nowplaying.lyricsBeside
import com.skullpluggery.casaamp.ui.tv.nowplaying.lyricsControlsWidth
import com.skullpluggery.casaamp.ui.tv.nowplaying.lyricsHeaderBottom

private val WindowLayout.marginAbove: Dp get() = edges.top - insets.top

/* Low lines, so that the margin over a television's bar holds one at its largest font. */
internal val pillText = CasaType.caption.copy(lineHeight = 16.sp)

/* A pill's one line, with a little room that it gives up where the margin above the bar then holds it. */
internal fun pillHeight(layout: WindowLayout): Dp {
    val line = layout.lineOf(pillText)
    val roomy = line + CasaSpace.small
    return if (line <= layout.marginAbove) minOf(roomy, layout.marginAbove) else roomy
}

internal enum class PillOver { PAGE, PLAYER, LYRICS }

/* What the pills at the bottom stand on: the bars that are there, so without the place that is kept for a compact player over
   the destinations. */
internal fun pillsStandOn(layout: WindowLayout, bars: Dp, playerThere: Boolean): Dp =
    if (layout.bars == BarArrangement.TWO_AT_BOTTOM && !playerThere) minOf(bars, destinationsRoom(layout)) else bars

/* `away` is from the window's top edge or its bottom one, `start` and `end` from its sides. The margin above everything
   holds one line: the pills stand beside each other there. */
internal data class PillPlace(val atTop: Boolean, val away: Dp, val start: Dp, val end: Dp, val inMargin: Boolean = false)

/*
 * Where the pills lie, so that they cover no text and no control: over a page in the margin above everything where that holds
 * one, as on a television, else at its bottom, on what scrolls there, above the bar whose height is `bottomBar`; in now playing,
 * whose handle stands in that margin and whose controls fill the bottom, on the artwork under the handle; and on the lyrics' page on the first of the words, which
 * have faded out there. They keep to one side of a fold and of a panel, and over a panel that fills the window to its bottom.
 */
internal fun pillPlace(layout: WindowLayout, over: PillOver, bottomBar: Dp, panelOpen: Boolean): PillPlace {
    val edges = layout.edges
    val margin = layout.marginAbove
    val height = pillHeight(layout)
    if (over == PillOver.PAGE && height <= margin) return PillPlace(atTop = true, away = layout.insets.top + (margin - height) / 2, start = edges.start, end = edges.end, inMargin = true)
    if (panelOpen && layout.compact) return PillPlace(atTop = false, away = edges.bottom, start = edges.start, end = edges.end)
    val room = when {
        layout.book != null -> layout.book.start
        over == PillOver.LYRICS && layout.lyricsBeside -> layout.lyricsControlsWidth
        over == PillOver.PLAYER && !layout.artAbove && layout.artShown -> layout.artMaxWidth
        else -> layout.width - edges.end
    }
    val end = maxOf(layout.width - room, if (panelOpen) layout.panelWidth else 0.dp)
    return when {
        over == PillOver.PAGE -> PillPlace(atTop = false, away = maxOf(bottomBar, edges.bottom), start = edges.start, end = end)
        over == PillOver.LYRICS && !layout.lyricsBeside -> PillPlace(atTop = true, away = lyricsHeaderBottom(layout), start = edges.start, end = end)
        else -> PillPlace(atTop = true, away = layout.handleTop + handleRoom, start = edges.start, end = end)
    }
}

/* The one place for what the app says for a moment. It lies over whatever is shown, so it never moves anything. It does not
   rise with the keyboard, right above which is what is being typed: a low window has no room for both. */
@Composable
internal fun BoxScope.MessageArea(place: PillPlace, messages: @Composable () -> Unit) {
    val sides = Modifier.padding(start = place.start, end = place.end)
    val area = if (place.atTop) sides.align(Alignment.TopCenter).padding(top = place.away) else sides.align(Alignment.BottomCenter).padding(bottom = place.away)
    if (place.inMargin) Row(modifier = area, horizontalArrangement = Arrangement.spacedBy(CasaSpace.small)) { messages() } else Column(
        modifier = area,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(CasaSpace.small),
    ) { messages() }
}

/* Opaque: it can lie over artwork. */
@Composable
internal fun <T : Any> MessagePill(shown: T?, modifier: Modifier = Modifier, content: @Composable RowScope.(T) -> Unit) {
    val layout = LocalWindowLayout.current
    var last by remember { mutableStateOf(shown) }
    if (shown != null) last = shown
    val frame = LocalFrame.current
    if (shown != null) DisposableEffect(frame) {
        frame.pills++
        onDispose { frame.pills-- }
    }
    AnimatedVisibility(
        visible = shown != null,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier
                .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }
                .background(CasaTheme.colors.overArtCurrent, CasaTheme.shapes.pill)
                .heightIn(min = pillHeight(layout))
                .padding(horizontal = CasaSpace.medium),
            horizontalArrangement = Arrangement.spacedBy(CasaSpace.small),
            verticalAlignment = Alignment.CenterVertically,
        ) { last?.let { content(it) } }
    }
}

@StringRes
internal fun wordsOf(notice: ConnectionNotice): Int = when (notice) {
    ConnectionNotice.CONNECTING -> R.string.speakers_connecting
    ConnectionNotice.RECONNECTING -> R.string.frame_reconnecting
    ConnectionNotice.CERTIFICATE_WANTED -> R.string.error_client_certificate
    ConnectionNotice.LOCAL_NETWORK_WANTED -> R.string.local_network_wanted
}

/* What can be pressed in a pill. It takes no focus by itself: Up from the bar leads to it, to the last one that came where
   there are two. */
@Composable
internal fun PillLink(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val frame = LocalFrame.current
    val link = remember { FocusRequester() }
    DisposableEffect(frame) {
        frame.overBar = link
        onDispose { if (frame.overBar == link) frame.overBar = null }
    }
    TextLink(
        text = text,
        style = pillText,
        color = CasaTheme.colors.text,
        onClick = onClick,
        modifier = modifier
            .focusProperties {
                down = frame.requesters.getValue(BarItem.Home)
                left = FocusRequester.Cancel
                right = FocusRequester.Cancel
            }
            .focusRequester(link),
    )
}

/* The one place that says in words that there is no connection. */
@Composable
fun ConnectionPill(notice: ConnectionNotice?, modifier: Modifier = Modifier) = MessagePill(notice, modifier) {
    val fixable = it == ConnectionNotice.LOCAL_NETWORK_WANTED
    Text(
        text = stringResource(wordsOf(it)),
        style = pillText,
        color = if (fixable) CasaTheme.colors.textSecondary else CasaTheme.colors.text,
        textAlign = TextAlign.Center,
        modifier = Modifier.weight(1f, fill = false),
    )
    if (fixable) PillLink(stringResource(R.string.local_network_allow), LocalNetworkFixer.current)
}
