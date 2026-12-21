package com.skullpluggery.casaamp.ui.tv.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.theme.ThemeSpec
import com.skullpluggery.casaamp.core.theme.Themes
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaThemePreview
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.theme.LocalEffects
import com.skullpluggery.casaamp.ui.common.ReportScroll
import com.skullpluggery.casaamp.ui.common.ScrollRoom
import com.skullpluggery.casaamp.ui.common.bottomCut
import com.skullpluggery.casaamp.ui.common.scrollEdges
import com.skullpluggery.casaamp.ui.common.theme.CasaAmpTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val textMaxWidth = 960.dp
private const val SCROLL_STEP_FRACTION = 0.6f

/* Blank lines split the text into paragraphs, so the list composes only those on screen. */
internal fun paragraphsOf(text: String): List<String> =
    text.split(Regex("\n\\s*\n")).map { it.trimEnd() }.filter { it.isNotBlank() }

@Composable
fun LicencesRoute() {
    val context = LocalContext.current
    val paragraphs by produceState(emptyList<String>()) {
        value = withContext(Dispatchers.IO) {
            paragraphsOf(context.resources.openRawResource(R.raw.licences).bufferedReader().use { it.readText() })
        }
    }
    LicencesScreen(paragraphs)
}

/* Text has nothing to focus, so the list itself takes focus and Up and Down scroll it by most of a screen.
   Up at the top is left to the frame, which moves focus to the top bar. */
@Composable
fun LicencesScreen(paragraphs: List<String>) {
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val motion = LocalEffects.current.motion
    ReportScroll(listState)
    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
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
        contentPadding = PaddingValues(top = ScrollRoom, bottom = CasaSpace.edgeVertical),
        verticalArrangement = Arrangement.spacedBy(CasaSpace.medium),
    ) {
        item(key = "title") {
            Text(text = stringResource(R.string.licences_title), style = CasaType.screenTitle, color = CasaTheme.colors.text)
        }
        items(paragraphs) { paragraph ->
            Text(
                text = paragraph,
                style = CasaType.body,
                color = CasaTheme.colors.textSecondary,
                modifier = Modifier.widthIn(max = textMaxWidth),
            )
        }
    }
}

private suspend fun LazyListState.scrollStep(distance: Float, motion: Boolean) {
    if (motion) animateScrollBy(distance) else scrollBy(distance)
}

@Composable
private fun LicencesPreview(spec: ThemeSpec) {
    CasaThemePreview(spec) {
        CasaAmpTheme {
            Column(modifier = Modifier.fillMaxSize().background(CasaTheme.colors.background).padding(CasaSpace.edgeHorizontal)) {
                LicencesScreen(
                    paragraphsOf(
                        "CasaAmp\nCopyright (C) 2026\n\nThis program is free software.\n\n" +
                            "androidx.activity:activity:1.13.0\n  The Apache Software License, Version 2.0",
                    ),
                )
            }
        }
    }
}

@Preview(device = "id:tv_1080p")
@Composable
private fun LicencesDynamicPreview() = LicencesPreview(Themes.dynamic)

@Preview(device = "id:tv_1080p")
@Composable
private fun LicencesVinylPreview() = LicencesPreview(Themes.vinyl)
