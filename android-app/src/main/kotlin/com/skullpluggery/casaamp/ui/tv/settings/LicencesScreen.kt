package com.skullpluggery.casaamp.ui.tv.settings

import androidx.annotation.RawRes
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.theme.Themes
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaThemePreview
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.theme.LocalEffects
import com.skullpluggery.casaamp.ui.common.LocalWindowLayout
import com.skullpluggery.casaamp.ui.common.ReportScroll
import com.skullpluggery.casaamp.ui.common.ScrollRoom
import com.skullpluggery.casaamp.ui.common.bottomCut
import com.skullpluggery.casaamp.ui.common.scrollEdges
import com.skullpluggery.casaamp.ui.common.theme.CasaAmpTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal val readingMaxWidth = 960.dp
private val actionMaxWidth = 560.dp
private const val SCROLL_STEP_FRACTION = 0.6f

/* Blank lines split the text into paragraphs, so the list composes only those on screen. */
internal fun paragraphsOf(text: String): List<String> =
    text.split(Regex("\n\\s*\n")).map { it.trimEnd() }.filter { it.isNotBlank() }

@Composable
fun LicencesRoute(onOpenGpl: () -> Unit) {
    val notice = rememberParagraphs(R.raw.notice)
    val libraries = rememberParagraphs(R.raw.libraries)
    val heading = stringResource(R.string.licences_libraries)
    TextPage(
        title = stringResource(R.string.licences_title),
        paragraphs = if (notice.isEmpty() || libraries.isEmpty()) emptyList() else notice + heading + libraries,
        action = { modifier ->
            SettingRowGroup(modifier = modifier) {
                SettingRow(
                    icon = Setting.Licences.icon,
                    label = stringResource(R.string.licences_gpl_title),
                    onClick = onOpenGpl,
                    end = { OpensScreen() },
                )
            }
        },
    )
}

@Composable
fun GplRoute() {
    TextPage(title = stringResource(R.string.licences_gpl_title), paragraphs = rememberParagraphs(R.raw.gpl))
}

@Composable
private fun rememberParagraphs(@RawRes text: Int): List<String> {
    val context = LocalContext.current
    val paragraphs by produceState(emptyList<String>(), text) {
        value = withContext(Dispatchers.IO) {
            paragraphsOf(context.resources.openRawResource(text).bufferedReader().use { it.readText() })
        }
    }
    return paragraphs
}

@Composable
fun TextPage(title: String, paragraphs: List<String>, action: (@Composable (Modifier) -> Unit)? = null) {
    ReadingPage(title, spacing = CasaSpace.medium, action = action) {
        items(paragraphs) { paragraph ->
            Text(
                text = paragraph,
                style = CasaType.body,
                color = CasaTheme.colors.textSecondary,
                modifier = Modifier.widthIn(max = readingMaxWidth),
            )
        }
    }
}

/* Text has nothing to focus, so the list itself takes focus and Up and Down scroll it by most of a screen.
   Up at the top is left to the frame: to the action above the list, or to the top bar. */
@Composable
internal fun ReadingPage(title: String, spacing: Dp, action: (@Composable (Modifier) -> Unit)? = null, content: LazyListScope.() -> Unit) {
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val motion = LocalEffects.current.motion
    ReportScroll(listState)
    Column(modifier = Modifier.fillMaxSize().padding(horizontal = CasaSpace.control)) {
        FlowRow(
            modifier = Modifier.padding(top = ScrollRoom, bottom = CasaSpace.medium),
            horizontalArrangement = Arrangement.spacedBy(CasaSpace.large),
            verticalArrangement = Arrangement.spacedBy(CasaSpace.small),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text = title, style = CasaType.screenTitle, color = CasaTheme.colors.text)
            action?.invoke(Modifier.widthIn(max = actionMaxWidth))
        }
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .scrollEdges(CasaSpace.large, listState::bottomCut)
                .onKeyEvent { event ->
                    val step = listState.layoutInfo.viewportSize.height * SCROLL_STEP_FRACTION
                    val distance = when (event.key) {
                        Key.DirectionDown -> step.takeIf { listState.canScrollForward }
                        Key.DirectionUp -> (-step).takeIf { listState.canScrollBackward }
                        else -> null
                    } ?: return@onKeyEvent false
                    if (event.type == KeyEventType.KeyDown) scope.launch { listState.scrollStep(distance, motion) }
                    true
                }
                .focusable(),
            contentPadding = PaddingValues(bottom = LocalWindowLayout.current.edges.bottom),
            verticalArrangement = Arrangement.spacedBy(spacing),
            content = content,
        )
    }
}

private suspend fun LazyListState.scrollStep(distance: Float, motion: Boolean) {
    if (motion) animateScrollBy(distance) else scrollBy(distance)
}

@Preview(device = "id:tv_1080p")
@Composable
private fun LicencesPreview() {
    CasaThemePreview(Themes.dynamic) {
        CasaAmpTheme {
            Column(modifier = Modifier.fillMaxSize().background(CasaTheme.colors.background).padding(CasaSpace.edgeHorizontal)) {
                TextPage(
                    title = stringResource(R.string.licences_title),
                    paragraphs = paragraphsOf(
                        "CasaAmp\nCopyright (C) 2026\n\nThis program is free software.\n\n" +
                            "androidx.activity:activity:1.13.0\n  The Apache Software License, Version 2.0",
                    ),
                )
            }
        }
    }
}
