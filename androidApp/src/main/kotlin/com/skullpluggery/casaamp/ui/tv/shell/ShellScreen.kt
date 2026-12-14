package com.skullpluggery.casaamp.ui.tv.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Button
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.api.ServerInfo
import com.skullpluggery.casaamp.core.session.SessionState
import com.skullpluggery.casaamp.ui.common.theme.CasaAmpTheme

@Composable
fun ShellScreen(state: SessionState, onSignOut: () -> Unit) {
    val ready = state as? SessionState.Ready
    var lastReady by remember { mutableStateOf(ready) }
    LaunchedEffect(ready) {
        if (ready != null) lastReady = ready
    }
    val shown = ready ?: lastReady
    val signOut = remember { FocusRequester() }
    LaunchedEffect(Unit) { signOut.requestFocus() }

    Box(modifier = Modifier.fillMaxSize()) {
        if (state is SessionState.Connecting) {
            Text(
                text = stringResource(R.string.shell_reconnecting),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.secondaryContainer)
                    .padding(horizontal = 48.dp, vertical = 12.dp),
            )
        }
        Column(
            modifier = Modifier.align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                text = shown?.let { it.server.name ?: stringResource(R.string.app_name) }
                    ?: (state as? SessionState.Connecting)?.baseUrl.orEmpty(),
                style = MaterialTheme.typography.displaySmall,
            )
            shown?.let {
                Text(text = it.server.serverVersion, style = MaterialTheme.typography.titleMedium)
                Text(
                    text = stringResource(R.string.shell_signed_in_as, it.username),
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
            Button(onClick = onSignOut, modifier = Modifier.focusRequester(signOut)) {
                Text(stringResource(R.string.shell_sign_out))
            }
        }
    }
}

private val previewServer =
    ServerInfo(serverId = "preview", serverVersion = "2.10.7", schemaVersion = 45, name = "Living Room")

@Composable
private fun ShellPreview(state: SessionState) {
    CasaAmpTheme {
        Surface(modifier = Modifier.fillMaxSize()) {
            ShellScreen(state = state, onSignOut = {})
        }
    }
}

@Preview(device = "id:tv_1080p")
@Composable
private fun ShellReadyPreview() = ShellPreview(SessionState.Ready(previewServer, username = "listener", seq = 1))

@Preview(device = "id:tv_1080p")
@Composable
private fun ShellConnectingPreview() = ShellPreview(SessionState.Connecting("https://music.example.com"))
