package com.skullpluggery.casaamp.ui.tv.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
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
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.ui.common.theme.CasaAmpTheme
import com.skullpluggery.casaamp.ui.common.theme.CasaFocus

private val detailsMaxWidth = 640.dp
private val detailLabelWidth = 160.dp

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
fun SettingsScreen(state: SessionState, signingOut: Boolean, onSignOut: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(CasaSpace.large)) {
        Text(text = stringResource(R.string.settings_title), style = CasaType.screenTitle, color = CasaTheme.colors.text)
        Column(
            modifier = Modifier
                .widthIn(max = detailsMaxWidth)
                .fillMaxWidth()
                .background(CasaTheme.colors.fill, CasaTheme.shapes.card)
                .padding(horizontal = CasaSpace.large, vertical = CasaSpace.medium),
            verticalArrangement = Arrangement.spacedBy(CasaSpace.small),
        ) {
            detailsOf(state).forEach { detail ->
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
}

private val previewServer =
    ServerInfo(serverId = "preview", serverVersion = "2.10.16", schemaVersion = 65, name = "Living Room Server")

@Composable
private fun SettingsPreview(state: SessionState, signingOut: Boolean = false) {
    CasaAmpTheme {
        Column(modifier = Modifier.fillMaxSize().background(CasaTheme.colors.background).padding(CasaSpace.edgeHorizontal)) {
            SettingsScreen(state = state, signingOut = signingOut, onSignOut = {})
        }
    }
}

@Preview(device = "id:tv_1080p")
@Composable
private fun SettingsReadyPreview() = SettingsPreview(
    SessionState.Ready(previewServer, username = "listener", seq = 1, baseUrl = "https://music.example.com"),
)

@Preview(device = "id:tv_1080p")
@Composable
private fun SettingsReconnectingPreview() =
    SettingsPreview(SessionState.Connecting("https://music.example.com", "listener", previewServer))

@Preview(device = "id:tv_1080p")
@Composable
private fun SettingsSigningOutPreview() = SettingsPreview(
    SessionState.Ready(previewServer, username = "listener", seq = 1, baseUrl = "https://music.example.com"),
    signingOut = true,
)
