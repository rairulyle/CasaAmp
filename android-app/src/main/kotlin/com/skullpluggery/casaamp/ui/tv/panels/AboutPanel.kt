package com.skullpluggery.casaamp.ui.tv.panels

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.tooling.preview.Preview
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.ui.common.PlaybackMessage
import com.skullpluggery.casaamp.ui.common.scrolledByKeys
import com.skullpluggery.casaamp.ui.common.theme.CasaAmpTheme
import com.skullpluggery.casaamp.ui.common.theme.tryRequestFocus

/* All that is said about an artist, an album, a book or a podcast, whose page has the first lines. */
data class AboutText(val name: String, val text: String)

@Composable
fun AboutPanel(visible: Boolean, about: AboutText?, message: PlaybackMessage?, onClose: () -> Unit) {
    AppPanel(visible = visible, title = about?.name.orEmpty(), message = message, onClose = onClose) {
        if (about == null) return@AppPanel
        val list = rememberLazyListState()
        val focus = remember { FocusRequester() }
        LaunchedEffect(about) { focus.tryRequestFocus() }
        LazyColumn(
            state = list,
            modifier = Modifier
                .weight(1f, fill = false)
                .fillMaxWidth()
                .fadingEdges(top = list.canScrollBackward, bottom = list.canScrollForward)
                .focusRequester(focus)
                .scrolledByKeys(list),
            contentPadding = PaddingValues(horizontal = PanelIndent, vertical = CasaSpace.small),
            verticalArrangement = Arrangement.spacedBy(CasaSpace.medium),
        ) {
            items(about.text.lines()) { Text(text = it, style = CasaType.body, color = CasaTheme.colors.textSecondary) }
        }
    }
}

@Preview(device = "id:tv_1080p")
@Composable
private fun AboutPanelPreview() {
    CasaAmpTheme {
        Box(modifier = Modifier.fillMaxSize().background(CasaTheme.colors.background)) {
            AboutPanel(visible = true, about = AboutText("Hollin Vey", List(6) { "She repairs clocks and keeps a list of doors. ".repeat(5) }.joinToString("\n")), message = null, onClose = {})
        }
    }
}
