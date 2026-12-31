package com.skullpluggery.casaamp.ui.tv.frame

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.layout.BarArrangement
import com.skullpluggery.casaamp.core.session.ConnectionNotice
import com.skullpluggery.casaamp.theme.CasaMotion
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.theme.LocalEffects
import com.skullpluggery.casaamp.theme.messageSurface
import com.skullpluggery.casaamp.ui.common.LocalWindowLayout
import com.skullpluggery.casaamp.ui.common.PlaybackMessage
import com.skullpluggery.casaamp.ui.common.TextLink
import com.skullpluggery.casaamp.ui.common.WindowLayout
import com.skullpluggery.casaamp.ui.common.lastOf
import com.skullpluggery.casaamp.ui.common.textOf
import com.skullpluggery.casaamp.ui.tv.nowplaying.handleRoom
import com.skullpluggery.casaamp.ui.tv.nowplaying.lyricsBeside
import com.skullpluggery.casaamp.ui.tv.nowplaying.lyricsControlsWidth
import com.skullpluggery.casaamp.ui.tv.nowplaying.lyricsHeaderBottom

internal fun pillHeight(layout: WindowLayout): Dp = layout.lineOf(CasaType.message) + CasaSpace.small

internal enum class PillOver { PAGE, PLAYER, LYRICS }

/* What the pills at the bottom stand on: the bars that are there, so without the place that is kept for a compact player over
   the destinations. */
internal fun pillsStandOn(layout: WindowLayout, bars: Dp, playerThere: Boolean): Dp =
    if (layout.bars == BarArrangement.TWO_AT_BOTTOM && !playerThere) minOf(bars, destinationsRoom(layout)) else bars

/* What the pills keep from each other. */
private val pillGap = CasaSpace.small

/* `away` is from the window's top edge or its bottom one, `start` and `end` from its sides. */
internal data class PillPlace(val atTop: Boolean, val away: Dp, val start: Dp, val end: Dp)

/*
 * Where the pills lie, so that they cover no text and no control: over a page at its bottom, on what scrolls there, above
 * the bar whose height is `bottomBar` or clear of what a television may cut off; in now playing, whose controls fill the bottom, on the artwork under the handle; and on the lyrics' page on the first of the words, which
 * have faded out there. They keep to one side of a panel, and over a panel that fills the window to its bottom.
 */
internal fun pillPlace(layout: WindowLayout, over: PillOver, bottomBar: Dp, panelOpen: Boolean): PillPlace {
    val edges = layout.edges
    if (panelOpen && layout.compact) return PillPlace(atTop = false, away = edges.bottom, start = edges.start, end = edges.end)
    val room = when {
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
    CompositionLocalProvider(LocalPillsAtTop provides place.atTop) {
        Column(modifier = area, horizontalAlignment = Alignment.CenterHorizontally) { messages() }
    }
}

private val LocalPillsAtTop = compositionLocalOf { false }

/* Two at once stand one over the other. The one at the edge the pills stand on only fades; the others make room for it. */
@Composable
internal fun <T : Any> MessagePill(shown: T?, modifier: Modifier = Modifier, surface: @Composable (T) -> Unit = { PillSurface() }, content: @Composable RowScope.(T) -> Unit) {
    val said = lastOf(shown)
    val atTop = LocalPillsAtTop.current
    val edge = if (atTop) Alignment.Top else Alignment.Bottom
    val motion = LocalEffects.current.motion
    AnimatedVisibility(
        visible = shown != null,
        enter = fadeIn(CasaMotion.messageFades) + if (motion) expandVertically(CasaMotion.rowMakesRoom, edge, clip = false) else EnterTransition.None,
        exit = fadeOut(CasaMotion.messageFades) + if (motion) shrinkVertically(CasaMotion.rowMakesRoom, edge, clip = false) else ExitTransition.None,
        modifier = modifier,
    ) {
        MessageSays(Modifier.padding(top = if (atTop) 0.dp else pillGap, bottom = if (atTop) pillGap else 0.dp), surface = { said?.let { surface(it) } }) { said?.let { content(it) } }
    }
}

/* The pill itself, for a message that has its place in a layout, as in a panel. */
@Composable
internal fun MessageSays(modifier: Modifier = Modifier, surface: @Composable () -> Unit = { PillSurface() }, content: @Composable RowScope.() -> Unit) = Box(modifier = modifier) {
    Box(modifier = Modifier.matchParentSize(), propagateMinConstraints = true) { surface() }
    Row(
        modifier = Modifier
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }
            .heightIn(min = pillHeight(LocalWindowLayout.current))
            .padding(horizontal = CasaSpace.medium),
        horizontalArrangement = Arrangement.spacedBy(CasaSpace.small),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

@Composable
internal fun PillSurface() = Box(modifier = Modifier.messageSurface())

/* The words of a message. What can be pressed beside them, and what they name, is in `text`. */
@Composable
internal fun RowScope.PillWords(text: String, color: Color = CasaTheme.colors.textSecondary) = Text(
    text = text,
    style = CasaType.message,
    color = color,
    textAlign = TextAlign.Center,
    modifier = Modifier.weight(1f, fill = false).padding(vertical = CasaSpace.small / 2),
)

/* The last thing asked of a speaker or the server, and what came of it. */
@Composable
internal fun MessageChip(message: PlaybackMessage?) = MessagePill(message) { PillWords(textOf(it), it.tone.color) }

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
        style = CasaType.message,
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
    PillWords(stringResource(wordsOf(it)))
    if (it == ConnectionNotice.LOCAL_NETWORK_WANTED) PillLink(stringResource(R.string.local_network_allow), LocalNetworkFixer.current)
}
