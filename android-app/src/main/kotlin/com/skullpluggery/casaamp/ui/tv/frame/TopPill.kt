package com.skullpluggery.casaamp.ui.tv.frame

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.session.ConnectionNotice
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.theme.overArtCurrent
import com.skullpluggery.casaamp.ui.common.LocalWindowLayout
import com.skullpluggery.casaamp.ui.common.WindowLayout
import com.skullpluggery.casaamp.ui.tv.nowplaying.handleRoom

/* One line of any text a pill holds. */
internal fun topPillHeight(layout: WindowLayout): Dp =
    maxOf(layout.lineOf(CasaType.caption) + CasaSpace.small / 2, layout.lineOf(CasaType.timecode))

/* A television's margin holds the pill above the bar. Elsewhere the bar starts right under the system's, so the pill
   hangs under it; and on a page without a bar, whose `barBottom` is null, under the handle of what a finger pulls down. */
internal fun topPillTop(layout: WindowLayout, barBottom: Dp?): Dp {
    val above = layout.edges.top - layout.insets.top
    val height = topPillHeight(layout)
    return if (height <= above) layout.insets.top + (above - height) / 2 else barBottom ?: (layout.insets.top + handleRoom)
}

/* Over whatever screen is shown, so it never moves anything, and clear of the bar. Opaque: it can lie over artwork. */
@Composable
internal fun <T : Any> TopPill(shown: T?, barBottom: Dp?, modifier: Modifier = Modifier, content: @Composable RowScope.(T) -> Unit) {
    val layout = LocalWindowLayout.current
    var last by remember { mutableStateOf(shown) }
    if (shown != null) last = shown
    AnimatedVisibility(
        visible = shown != null,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = modifier.padding(start = layout.edges.start, end = layout.edges.end, top = topPillTop(layout, barBottom)),
    ) {
        Row(
            modifier = Modifier
                .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }
                .background(CasaTheme.colors.overArtCurrent, CasaTheme.shapes.pill)
                .heightIn(min = topPillHeight(layout))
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
}

/* The one place that says in words that there is no connection. */
@Composable
fun ConnectionPill(notice: ConnectionNotice?, barBottom: Dp?, modifier: Modifier = Modifier) = TopPill(notice, barBottom, modifier) {
    Text(text = stringResource(wordsOf(it)), style = CasaType.caption, color = CasaTheme.colors.text, textAlign = TextAlign.Center)
}
