package com.skullpluggery.casaamp.ui.tv.panels

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaThemePreview
import com.skullpluggery.casaamp.theme.SurfaceKind
import com.skullpluggery.casaamp.theme.ThemedBackdrop
import com.skullpluggery.casaamp.theme.ThemedSurface
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.ui.common.theme.CasaAmpTheme

private const val WIDTH_FRACTION = 0.4f
private const val SLIDE_MILLIS = 240
private val fadeLength = 32.dp

@Composable
fun SidePanel(
    visible: Boolean,
    title: String,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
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
        Box(modifier = Modifier.fillMaxSize().background(CasaTheme.colors.scrim)) {
            ThemedSurface(
                kind = SurfaceKind.PANEL,
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .fillMaxHeight()
                    .fillMaxWidth(WIDTH_FRACTION)
                    .animateEnterExit(
                        enter = slideInHorizontally(tween(SLIDE_MILLIS)) { it },
                        exit = slideOutHorizontally(tween(SLIDE_MILLIS)) { it },
                    ),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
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
                }
            }
        }
    }
}

@Composable
private fun PanelHeader(title: String, subtitle: String?, action: @Composable RowScope.() -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = CasaSpace.small),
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
        graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen).drawWithContent {
            drawContent()
            val fade = fadeLength.toPx() / size.height
            drawRect(
                brush = Brush.verticalGradient(
                    0f to if (top) Color.Transparent else Color.Black,
                    fade to Color.Black,
                    1f - fade to Color.Black,
                    1f to if (bottom) Color.Transparent else Color.Black,
                ),
                blendMode = BlendMode.DstIn,
            )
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
            .padding(horizontal = CasaSpace.small, vertical = CasaSpace.medium)
            .focusRequester(focus)
            .focusable(),
    )
}

@Preview(device = "id:tv_1080p")
@Composable
private fun SidePanelPreview() {
    CasaThemePreview {
        CasaAmpTheme {
            Box(modifier = Modifier.fillMaxSize()) {
                ThemedBackdrop(browsing = false, drifting = false)
                SidePanel(visible = true, title = "Queue", subtitle = "14 items", onClose = {}) {
                    PanelMessage(text = "The queue is empty.", focus = remember { FocusRequester() })
                }
            }
        }
    }
}
