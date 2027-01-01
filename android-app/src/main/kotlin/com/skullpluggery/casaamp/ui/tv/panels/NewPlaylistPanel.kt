package com.skullpluggery.casaamp.ui.tv.panels

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.providers.PlaylistMaker
import com.skullpluggery.casaamp.theme.AppIcons
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.ui.common.CasaIconButton
import com.skullpluggery.casaamp.ui.common.CasaTextField
import com.skullpluggery.casaamp.ui.common.ComingRow
import com.skullpluggery.casaamp.ui.common.FieldButtonIconSize
import com.skullpluggery.casaamp.ui.common.FieldButtonSize
import com.skullpluggery.casaamp.ui.common.LocalProviderNames
import com.skullpluggery.casaamp.ui.common.PlaybackMessage
import com.skullpluggery.casaamp.ui.common.theme.CasaAmpTheme
import com.skullpluggery.casaamp.ui.common.theme.tryRequestFocus
import com.skullpluggery.casaamp.ui.tv.settings.SettingChoiceRow
import com.skullpluggery.casaamp.ui.tv.settings.SettingsHeading

/* `onCreate` is told what to do with a name the server refuses. */
typealias CreatePlaylist = (name: String, on: PlaylistMaker, track: MediaItem, onRefused: () -> Unit) -> Unit

@Composable
fun NewPlaylistPanel(visible: Boolean, track: MediaItem?, message: PlaybackMessage?, onCreate: CreatePlaylist, onClose: () -> Unit) {
    AppPanel(visible = visible, title = stringResource(R.string.playlist_new), subtitle = track?.name, message = message, typed = true, onClose = onClose) {
        if (track != null) NewPlaylist(track, onCreate)
    }
}

@Composable
private fun ColumnScope.NewPlaylist(track: MediaItem, onCreate: CreatePlaylist) {
    val providers = LocalProviderNames.current
    val makers = remember(providers, track) { providers.playlistMakersFor(track) }
    var chosen by remember(makers) { mutableStateOf(makers.firstOrNull()) }
    var refused by remember { mutableStateOf(false) }
    val name = rememberTextFieldState()
    val nameFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { nameFocus.tryRequestFocus() }
    LaunchedEffect(name.text.toString()) { refused = false }
    val create: () -> Unit = {
        val maker = chosen
        if (name.text.isBlank()) refused = true else if (maker != null) onCreate(name.text.toString(), maker, track) { refused = true }
    }
    Column(
        modifier = Modifier.weight(1f, fill = false).fillMaxWidth().verticalScroll(rememberScrollState()).padding(CasaSpace.small),
        verticalArrangement = Arrangement.spacedBy(CasaSpace.small),
    ) {
        Column {
            Row(horizontalArrangement = Arrangement.spacedBy(CasaSpace.control), verticalAlignment = Alignment.CenterVertically) {
                CasaTextField(state = name, focusRequester = nameFocus, placeholder = stringResource(R.string.playlist_name), onImeAction = create, textStyle = CasaType.caption, modifier = Modifier.weight(1f))
                CasaIconButton(AppIcons.Check, stringResource(R.string.settings_save), create, FieldButtonSize, FieldButtonIconSize)
            }
            ComingRow(visible = refused, gap = CasaSpace.small) {
                Text(
                    text = stringResource(R.string.playlist_name_refused),
                    style = CasaType.caption,
                    color = CasaTheme.colors.error,
                    modifier = Modifier.padding(horizontal = CasaSpace.medium).semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
        }
        if (makers.size > 1) {
            SettingsHeading(stringResource(R.string.playlist_where), Modifier.padding(top = CasaSpace.control))
            makers.forEach { maker -> SettingChoiceRow(text = maker.name, chosen = maker == chosen, onClick = { chosen = maker }) }
        }
    }
}

@Preview(device = "id:tv_1080p")
@Composable
private fun NewPlaylistPanelPreview() {
    CasaAmpTheme {
        Box(modifier = Modifier.fillMaxSize().background(CasaTheme.colors.background)) {
            NewPlaylistPanel(visible = true, track = MediaItem(itemId = "1", name = "Northern Lights"), message = null, onCreate = { _, _, _, _ -> }, onClose = {})
        }
    }
}
