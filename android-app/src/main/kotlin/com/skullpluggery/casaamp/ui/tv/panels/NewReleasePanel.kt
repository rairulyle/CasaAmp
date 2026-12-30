package com.skullpluggery.casaamp.ui.tv.panels

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.BuildConfig
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.theme.Themes
import com.skullpluggery.casaamp.core.update.AppRelease
import com.skullpluggery.casaamp.core.update.NoteBlock
import com.skullpluggery.casaamp.core.update.NotePart
import com.skullpluggery.casaamp.core.update.noteBlocks
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaThemePreview
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.theme.ThemedBackdrop
import com.skullpluggery.casaamp.ui.common.MenuRow
import com.skullpluggery.casaamp.ui.common.focusedByKeysOnly
import com.skullpluggery.casaamp.ui.common.scrolledByKeys
import com.skullpluggery.casaamp.ui.common.theme.CasaAmpTheme
import com.skullpluggery.casaamp.ui.common.theme.focusRing
import com.skullpluggery.casaamp.ui.common.theme.tryRequestFocus
import com.skullpluggery.casaamp.ui.tv.settings.SettingIcon
import com.skullpluggery.casaamp.ui.tv.settings.SettingRowGroup

/* Lower than this the notes would keep only a few lines, so the actions scroll away above them. */
private val notesApartFrom = 340.dp

@Composable
internal fun NewReleasePanel(visible: Boolean, release: AppRelease, onOpenPage: () -> Unit, onDecline: () -> Unit) {
    SidePanel(
        visible = visible,
        title = stringResource(R.string.release_title),
        subtitle = stringResource(R.string.release_versions, release.version, BuildConfig.VERSION_NAME),
        onClose = onDecline,
    ) {
        val openFocus = remember { FocusRequester() }
        LaunchedEffect(Unit) { openFocus.tryRequestFocus() }
        val answers = @Composable { Answers(onOpenPage, onDecline, openFocus) }
        BoxWithConstraints(modifier = Modifier.weight(1f)) {
            val apart = maxHeight >= notesApartFrom
            Column(verticalArrangement = Arrangement.spacedBy(CasaSpace.medium)) {
                Notes(release.notes, Modifier.weight(1f)) { if (!apart) answers() }
                if (apart) answers()
            }
        }
    }
}

@Composable
private fun Notes(markdown: String, modifier: Modifier, above: @Composable () -> Unit) {
    val blocks = remember(markdown) { noteBlocks(markdown) }
    val list = rememberLazyListState()
    LazyColumn(
        state = list,
        modifier = modifier
            .fillMaxWidth()
            .focusRing(CasaTheme.shapes.card, focusedScale = 1f)
            .fadingEdges(top = list.canScrollBackward, bottom = list.canScrollForward)
            .focusedByKeysOnly()
            .scrolledByKeys(list),
        verticalArrangement = Arrangement.spacedBy(CasaSpace.small),
    ) {
        item { above() }
        items(blocks) { Box(modifier = Modifier.padding(horizontal = PanelIndent)) { Note(it) } }
    }
}

@Composable
private fun Note(block: NoteBlock) = when (block) {
    is NoteBlock.Heading -> Text(
        text = block.text,
        style = CasaType.rowTitle,
        color = CasaTheme.colors.text,
        modifier = Modifier.padding(top = CasaSpace.small).semantics { heading() },
    )
    is NoteBlock.Paragraph -> NoteText(block.parts)
    is NoteBlock.Bullet -> Row(horizontalArrangement = Arrangement.spacedBy(CasaSpace.small)) {
        Text(text = "•", style = CasaType.body, color = CasaTheme.colors.textSecondary)
        NoteText(block.parts)
    }
}

@Composable
private fun NoteText(parts: List<NotePart>) {
    val strong = SpanStyle(color = CasaTheme.colors.text, fontWeight = FontWeight.SemiBold)
    val text = buildAnnotatedString { parts.forEach { part -> if (part.bold) withStyle(strong) { append(part.text) } else append(part.text) } }
    Text(text = text, style = CasaType.body, color = CasaTheme.colors.textSecondary)
}

@Composable
private fun Answers(onOpenPage: () -> Unit, onDecline: () -> Unit, openFocus: FocusRequester) = SettingRowGroup {
    MenuRow(stringResource(R.string.release_open_page), onOpenPage, Modifier.focusRequester(openFocus)) { SettingIcon(Icons.AutoMirrored.Rounded.OpenInNew) }
    MenuRow(stringResource(R.string.release_not_now), onDecline) { SettingIcon(Icons.Rounded.Schedule) }
}

@Preview(device = "id:tv_1080p")
@Composable
private fun NewReleasePanelPreview() {
    val notes = "## New\n\n- **touch:** pull now playing down to leave it\n- **settings:** add a diagnostics page\n\n## Fixed\n\n- show the guide\n"
    CasaThemePreview(Themes.dynamic) {
        CasaAmpTheme {
            Box(modifier = Modifier.fillMaxSize().background(CasaTheme.colors.background)) {
                ThemedBackdrop()
                NewReleasePanel(visible = true, AppRelease("0.2.0", notes, "https://example.com/tag"), onOpenPage = {}, onDecline = {})
            }
        }
    }
}
