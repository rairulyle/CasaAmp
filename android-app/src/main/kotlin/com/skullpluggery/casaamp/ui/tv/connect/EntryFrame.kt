package com.skullpluggery.casaamp.ui.tv.connect

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.ui.common.CasaSurface
import com.skullpluggery.casaamp.ui.common.ComingRow
import com.skullpluggery.casaamp.ui.common.LocalWindowLayout
import com.skullpluggery.casaamp.ui.common.theme.CasaFocus

internal val entryWidth = 440.dp
internal val entryWidthBeside = 600.dp
private val markSize = 20.dp
internal val logoSize = 56.dp

/* A launcher icon shows the middle 72 of its 108 parts. */
private const val ICON_DRAWN = 108f / 72
private const val ICON_CORNER = 24

@Composable
private fun Brand(named: Boolean = true) = Row(
    modifier = Modifier.staysAs("brand"),
    horizontalArrangement = Arrangement.spacedBy(CasaSpace.control),
    verticalAlignment = Alignment.CenterVertically,
) {
    Box(modifier = Modifier.size(logoSize).clip(RoundedCornerShape(ICON_CORNER)).background(colorResource(R.color.brand_background)), contentAlignment = Alignment.Center) {
        Image(painter = painterResource(R.drawable.ic_launcher_foreground), contentDescription = null, modifier = Modifier.requiredSize(logoSize * ICON_DRAWN))
    }
    if (named) Text(text = stringResource(R.string.app_name), style = CasaType.rowTitle, color = CasaTheme.colors.text)
}

/* A television's keyboard lies over the screen and tells nothing of its size. */
private const val TELEVISION_KEYBOARD = 0.45f

/** What every screen before Home stands in: the logo, a title, and what the screen is for in one centered column. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun EntryFrame(title: String?, width: Dp = entryWidth, sideRoom: Boolean = true, content: @Composable ColumnScope.() -> Unit) {
    val layout = LocalWindowLayout.current
    val typing = !layout.television && WindowInsets.ime.getBottom(LocalDensity.current) > 0
    Box(modifier = Modifier.fillMaxSize().imePadding()) {
        if (!layout.entryBrandAbove && !typing) Box(modifier = Modifier.padding(start = layout.edges.start, top = layout.edges.top)) {
            Brand(named = layout.entryBrandNamed)
        }
        Column {
            Box(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentAlignment = if (layout.entryBrandAbove) Alignment.TopCenter else Alignment.Center,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(top = layout.edges.top, bottom = layout.edges.bottom)
                        .then(if (sideRoom) Modifier.padding(start = layout.textEdges.start, end = layout.textEdges.end) else Modifier),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    if (layout.entryBrandAbove) ComingRow(visible = !typing) {
                        Box(modifier = Modifier.padding(top = layout.entryTop - layout.edges.top, bottom = CasaSpace.large)) { Brand() }
                    }
                    if (title != null) EntryTitle(title)
                    Column(modifier = Modifier.widthIn(max = width).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, content = content)
                }
            }
            ComingRow(visible = layout.television && WindowInsets.isImeVisible) { Spacer(Modifier.height(layout.height * TELEVISION_KEYBOARD)) }
        }
    }
}

/* A field that is typed in shows whole, with its label and its ring: by itself only its cursor stays in view over the keyboard. */
@Composable
internal fun Modifier.clearOfKeyboard(): Modifier {
    val requester = remember { BringIntoViewRequester() }
    var focused by remember { mutableStateOf(false) }
    var size by remember { mutableStateOf(Size.Zero) }
    val density = LocalDensity.current
    val keyboard = WindowInsets.ime.getBottom(density)
    val ring = with(density) { CasaSpace.small.toPx() }
    LaunchedEffect(focused, keyboard) { if (focused && keyboard > 0) requester.bringIntoView(Rect(0f, 0f, size.width, size.height + ring)) }
    return bringIntoViewRequester(requester).onFocusChanged { focused = it.hasFocus }.onSizeChanged { size = it.toSize() }
}

/* What a form is sent with. The answer stands under it, where the keyboard would cover it. */
@Composable
internal fun sending(send: () -> Unit): () -> Unit {
    val keyboard = LocalSoftwareKeyboardController.current
    return {
        keyboard?.hide()
        send()
    }
}

@Composable
internal fun EntryTitle(title: String) = Text(
    text = title,
    style = CasaType.screenTitle,
    color = CasaTheme.colors.text,
    textAlign = TextAlign.Center,
    modifier = Modifier.semantics { heading() },
)

/* `quiet` is for the way to another screen, beside what this one is for, and `wide` for one that fills the column. */
@Composable
internal fun FormButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, mark: ImageVector? = null, quiet: Boolean = false, wide: Boolean = false) = CasaSurface(
    onClick = onClick,
    modifier = if (wide) modifier.fillMaxWidth() else modifier,
    shape = ClickableSurfaceDefaults.shape(CasaTheme.shapes.pill),
    colors = if (quiet) CasaFocus.colors(container = Color.Transparent, content = CasaTheme.colors.textSecondary) else CasaFocus.colors(),
    border = CasaFocus.border(CasaTheme.shapes.pill),
    scale = if (wide) CasaFocus.wideScale else CasaFocus.scale,
) {
    Row(
        modifier = Modifier.align(Alignment.Center).padding(horizontal = CasaSpace.large, vertical = CasaSpace.control),
        horizontalArrangement = Arrangement.spacedBy(CasaSpace.control),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        mark?.let { Icon(imageVector = it, contentDescription = null, modifier = Modifier.size(markSize)) }
        Text(text = text, style = CasaType.body, textAlign = TextAlign.Center)
    }
}

@Composable
internal fun Said(text: String, isError: Boolean = false) = Text(
    text = text,
    style = CasaType.caption.copy(lineBreak = LineBreak.Heading),
    color = if (isError) CasaTheme.colors.error else CasaTheme.colors.textSecondary,
    textAlign = TextAlign.Center,
    modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
)
