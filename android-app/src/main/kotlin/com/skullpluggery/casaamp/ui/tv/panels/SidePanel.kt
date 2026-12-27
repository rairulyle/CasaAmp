package com.skullpluggery.casaamp.ui.tv.panels

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.theme.Themes
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaThemePreview
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.theme.ThemedBackdrop
import com.skullpluggery.casaamp.theme.ThemedSurface
import com.skullpluggery.casaamp.theme.fadingIntoBackground
import com.skullpluggery.casaamp.ui.common.MessageTone
import com.skullpluggery.casaamp.ui.common.PlaybackMessage
import com.skullpluggery.casaamp.ui.common.textOf
import com.skullpluggery.casaamp.ui.common.theme.CasaAmpTheme
import com.skullpluggery.casaamp.ui.common.theme.tryRequestFocus
import com.skullpluggery.casaamp.ui.tv.frame.color
import kotlin.math.roundToInt

private const val WIDTH_FRACTION = 0.4f
private const val SLIDE_MILLIS = 240
internal val fadeLength = 32.dp

/* Lines up a panel's own text with what its rows hold: the list's room for their focus and their own padding. */
val PanelIndent = CasaSpace.small * 2

@Composable
fun SidePanel(
    visible: Boolean,
    title: String,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    message: PlaybackMessage? = null,
    action: @Composable RowScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    val open by rememberUpdatedState(visible)
    if (visible) BackHandler(onBack = onClose)
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(SLIDE_MILLIS)),
        exit = fadeOut(tween(SLIDE_MILLIS)),
        modifier = modifier.fillMaxSize(),
    ) {
        val slide by transition.animateFloat(transitionSpec = { tween(SLIDE_MILLIS) }, label = "panelSlide") {
            if (it == EnterExitState.Visible) 0f else 1f
        }
        Box(modifier = Modifier.fillMaxSize()) {
            /* Only beside the panel, reaching under its rounded corners and following it while it slides: under the
               opaque panel it would be drawn for nothing. */
            val scrim = CasaTheme.colors.scrim
            val corner = CasaTheme.spec.shapes.panelDp.dp
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(1 - WIDTH_FRACTION)
                    .drawBehind {
                        val panelWidth = size.width / (1 - WIDTH_FRACTION) * WIDTH_FRACTION
                        drawRect(scrim, size = size.copy(width = size.width + corner.toPx() + panelWidth * slide))
                    },
            )
            ThemedSurface(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .fillMaxHeight()
                    .fillMaxWidth(WIDTH_FRACTION)
                    .layout { measurable, constraints ->
                        val placeable = measurable.measure(constraints)
                        layout(placeable.width, placeable.height) { placeable.place((placeable.width * slide).roundToInt(), 0) }
                    },
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .keepsFocus(open = visible)
                        .focusProperties { onExit = { if (open) cancelFocusChange() } }
                        .focusGroup()
                        .padding(
                            start = CasaSpace.large,
                            end = CasaSpace.edgeHorizontal,
                            top = CasaSpace.edgeVertical,
                            bottom = CasaSpace.edgeVertical,
                        ),
                ) {
                    PanelHeader(title = title, subtitle = subtitle, action = action)
                    Spacer(modifier = Modifier.height(CasaSpace.medium))
                    content()
                    MessageLine(message.takeIf { visible })
                }
            }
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

@Composable
private fun PanelHeader(title: String, subtitle: String?, action: @Composable RowScope.() -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = PanelIndent),
        horizontalArrangement = Arrangement.spacedBy(CasaSpace.medium),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = CasaType.screenTitle, color = CasaTheme.colors.text, maxLines = 1)
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = CasaType.caption,
                    color = CasaTheme.colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        action()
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

@Composable
private fun MessageLine(message: PlaybackMessage?) {
    Box(modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
        message?.let {
            Text(
                text = textOf(it),
                style = CasaType.body,
                color = it.tone.color,
                modifier = Modifier.padding(start = PanelIndent, end = PanelIndent, top = CasaSpace.medium),
            )
        }
    }
}

/* The only focusable thing in a panel with nothing listed, so focus stays inside the panel. */
@Composable
fun PanelMessage(text: String, focus: FocusRequester, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = CasaType.body,
        color = CasaTheme.colors.textSecondary,
        modifier = modifier
            .padding(horizontal = PanelIndent, vertical = CasaSpace.medium)
            .focusRequester(focus)
            .focusable(),
    )
}

@Preview(device = "id:tv_1080p")
@Composable
private fun SidePanelPreview() {
    CasaThemePreview(Themes.dynamic) {
        CasaAmpTheme {
            Box(modifier = Modifier.fillMaxSize()) {
                ThemedBackdrop()
                SidePanel(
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
