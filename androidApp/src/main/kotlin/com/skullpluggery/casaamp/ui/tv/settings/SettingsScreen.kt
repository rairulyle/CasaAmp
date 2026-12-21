package com.skullpluggery.casaamp.ui.tv.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.api.ServerInfo
import com.skullpluggery.casaamp.core.session.SessionState
import com.skullpluggery.casaamp.core.theme.ThemeSpec
import com.skullpluggery.casaamp.core.theme.Themes
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaThemePreview
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.ui.common.AlignedScrolling
import com.skullpluggery.casaamp.ui.common.ExpandableRowHeight
import com.skullpluggery.casaamp.ui.common.ReportScroll
import com.skullpluggery.casaamp.ui.common.ScrollRoom
import com.skullpluggery.casaamp.ui.common.bottomCut
import com.skullpluggery.casaamp.ui.common.scrollEdges
import com.skullpluggery.casaamp.ui.common.theme.CasaAmpTheme
import com.skullpluggery.casaamp.ui.common.theme.CasaFocus

private val detailsMaxWidth = 640.dp
private val detailLabelWidth = 160.dp

/* A focused 640 dp row grows by about 6 dp on each side (CasaFocus.FOCUSED_SCALE_WIDE) and draws its
   3 dp ring outside that; the list clips at its edges, so it keeps this much room on both sides. */
private val focusRoom = CasaSpace.medium

private class Detail(@StringRes val label: Int, val value: String)

private fun detailsOf(state: SessionState): List<Detail> {
    val (server, baseUrl, username) = when (state) {
        is SessionState.Ready -> Triple(state.server, state.baseUrl, state.username)
        is SessionState.Connecting -> Triple(state.server, state.baseUrl, state.username)
        is SessionState.SignedOut -> return emptyList()
    }
    return listOfNotNull(
        server?.name?.let { Detail(R.string.settings_server, it) },
        server?.let { Detail(R.string.settings_version, it.serverVersion) },
        Detail(R.string.settings_address, baseUrl),
        Detail(R.string.settings_signed_in_as, username),
    )
}

@Composable
fun SettingsScreen(
    state: SessionState,
    signingOut: Boolean,
    onSignOut: () -> Unit,
    themes: List<ThemeSpec>,
    theme: String,
    onChooseTheme: (String) -> Unit,
    matchOutput: Boolean,
    onMatchOutputChange: (Boolean) -> Unit,
    openNowPlayingOnPlay: Boolean,
    onOpenNowPlayingOnPlayChange: (Boolean) -> Unit,
    showNowPlayingWhenIdle: Boolean,
    onShowNowPlayingWhenIdleChange: (Boolean) -> Unit,
) {
    var themesOpen by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    ReportScroll(listState)
    AlignedScrolling(listState) { endRoom ->
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().scrollEdges(CasaSpace.large, listState::bottomCut),
            contentPadding = PaddingValues(start = focusRoom, top = ScrollRoom, end = focusRoom, bottom = endRoom(ExpandableRowHeight)),
            verticalArrangement = Arrangement.spacedBy(CasaSpace.large),
        ) {
            item(key = "title") {
                Text(text = stringResource(R.string.settings_title), style = CasaType.screenTitle, color = CasaTheme.colors.text)
            }
            item(key = "details") { Details(detailsOf(state)) }
            item(key = "signOut") { SignOutButton(signingOut, onSignOut) }
            item(key = "theme") {
                ThemeSetting(
                    themes = themes,
                    current = theme,
                    onChoose = onChooseTheme,
                    open = themesOpen,
                    onOpenChange = { themesOpen = it },
                    modifier = Modifier.widthIn(max = detailsMaxWidth).fillMaxWidth(),
                )
            }
            item(key = "openOnPlay") {
                SettingToggle(
                    label = stringResource(R.string.settings_open_now_playing_on_play),
                    on = openNowPlayingOnPlay,
                    onToggle = onOpenNowPlayingOnPlayChange,
                    modifier = Modifier.widthIn(max = detailsMaxWidth).fillMaxWidth(),
                )
            }
            item(key = "whenIdle") {
                SettingToggle(
                    label = stringResource(R.string.settings_now_playing_when_idle),
                    on = showNowPlayingWhenIdle,
                    onToggle = onShowNowPlayingWhenIdleChange,
                    modifier = Modifier.widthIn(max = detailsMaxWidth).fillMaxWidth(),
                )
            }
            item(key = "matchOutput") {
                SettingToggle(
                    label = stringResource(R.string.settings_match_output),
                    help = stringResource(R.string.settings_match_output_help),
                    on = matchOutput,
                    onToggle = onMatchOutputChange,
                    modifier = Modifier.widthIn(max = detailsMaxWidth).fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun Details(details: List<Detail>) {
    Column(
        modifier = Modifier
            .widthIn(max = detailsMaxWidth)
            .fillMaxWidth()
            .background(CasaTheme.colors.fill, CasaTheme.shapes.card)
            .padding(horizontal = CasaSpace.large, vertical = CasaSpace.medium),
        verticalArrangement = Arrangement.spacedBy(CasaSpace.small),
    ) {
        details.forEach { detail ->
            Row {
                Text(
                    text = stringResource(detail.label),
                    style = CasaType.body,
                    color = CasaTheme.colors.textSecondary,
                    modifier = Modifier.width(detailLabelWidth),
                )
                Text(
                    text = detail.value,
                    style = CasaType.body,
                    color = CasaTheme.colors.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun SignOutButton(signingOut: Boolean, onSignOut: () -> Unit) {
    Surface(
        onClick = onSignOut,
        shape = ClickableSurfaceDefaults.shape(CasaTheme.shapes.pill),
        colors = CasaFocus.colors(),
        border = CasaFocus.border(CasaTheme.shapes.pill),
        scale = CasaFocus.scale,
    ) {
        Text(
            text = stringResource(if (signingOut) R.string.settings_signing_out else R.string.settings_sign_out),
            style = CasaType.body,
            modifier = Modifier.padding(horizontal = CasaSpace.large, vertical = CasaSpace.control),
        )
    }
}

private val previewServer =
    ServerInfo(serverId = "preview", serverVersion = "2.10.16", schemaVersion = 65, name = "Living Room Server")

private val previewReady =
    SessionState.Ready(previewServer, username = "listener", seq = 1, baseUrl = "https://music.example.com")

@Composable
private fun SettingsPreview(state: SessionState, signingOut: Boolean = false) {
    CasaThemePreview(Themes.dynamic) {
        CasaAmpTheme {
            Column(modifier = Modifier.fillMaxSize().background(CasaTheme.colors.background).padding(CasaSpace.edgeHorizontal)) {
                SettingsScreen(
                    state = state,
                    signingOut = signingOut,
                    onSignOut = {},
                    themes = Themes.all,
                    theme = Themes.dynamic.id,
                    onChooseTheme = {},
                    matchOutput = true,
                    onMatchOutputChange = {},
                    openNowPlayingOnPlay = true,
                    onOpenNowPlayingOnPlayChange = {},
                    showNowPlayingWhenIdle = false,
                    onShowNowPlayingWhenIdleChange = {},
                )
            }
        }
    }
}

@Preview(device = "id:tv_1080p")
@Composable
private fun SettingsReadyPreview() = SettingsPreview(previewReady)

@Preview(device = "id:tv_1080p")
@Composable
private fun SettingsReconnectingPreview() =
    SettingsPreview(SessionState.Connecting("https://music.example.com", "listener", previewServer))

@Preview(device = "id:tv_1080p")
@Composable
private fun SettingsSigningOutPreview() = SettingsPreview(previewReady, signingOut = true)
