package com.skullpluggery.casaamp.ui.tv.connect

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.server.DiscoveredServer
import com.skullpluggery.casaamp.core.server.ServerPickerState
import com.skullpluggery.casaamp.core.session.SignInError
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.ui.common.CasaTextField
import com.skullpluggery.casaamp.ui.common.ConnectViewModel
import com.skullpluggery.casaamp.ui.common.ServerPicker
import com.skullpluggery.casaamp.ui.common.theme.CasaAmpTheme
import com.skullpluggery.casaamp.ui.common.theme.CasaFocus
import com.skullpluggery.casaamp.ui.common.theme.InitialFocusEffect
import com.skullpluggery.casaamp.ui.common.theme.tryRequestFocus

private val formMaxWidth = 560.dp

@StringRes
private fun SignInError.message(): Int? = when (this) {
    SignInError.INVALID_ADDRESS -> R.string.error_invalid_address
    SignInError.UNREACHABLE -> R.string.error_unreachable
    SignInError.SERVER_TOO_OLD -> R.string.error_server_too_old
    SignInError.WRONG_CREDENTIALS -> R.string.error_wrong_credentials
    SignInError.FAILED -> R.string.error_sign_in_failed
    SignInError.BUSY -> null
}

@Composable
fun ConnectScreen(
    address: TextFieldState,
    username: TextFieldState,
    password: TextFieldState,
    ui: ConnectViewModel.UiState,
    servers: ServerPickerState.Ui,
    onFindServers: () -> Unit,
    onSignIn: () -> Unit,
) {
    val addressFocus = remember { FocusRequester() }
    val usernameFocus = remember { FocusRequester() }
    val passwordFocus = remember { FocusRequester() }
    val button = remember { FocusRequester() }

    InitialFocusEffect {
        listOf(address to addressFocus, username to usernameFocus, password to passwordFocus)
            .firstOrNull { (state, _) -> state.text.isEmpty() }
            ?.second
            ?.requestFocus()
            ?: button.requestFocus()
    }
    LaunchedEffect(ui.error) {
        if (ui.error != null) passwordFocus.requestFocus()
    }

    Box(modifier = Modifier.fillMaxSize().background(CasaTheme.colors.background), contentAlignment = Alignment.Center) {
        Column(
            modifier = Modifier.widthIn(max = formMaxWidth).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(CasaSpace.medium),
        ) {
            Text(text = stringResource(R.string.connect_title), style = CasaType.screenTitle, color = CasaTheme.colors.text)
            ServerPicker(
                state = address,
                focusRequester = addressFocus,
                ui = servers,
                onRefresh = onFindServers,
                onPicked = { usernameFocus.tryRequestFocus() },
                label = stringResource(R.string.connect_address),
                placeholder = stringResource(R.string.connect_address_hint),
            )
            CasaTextField(state = username, focusRequester = usernameFocus, label = stringResource(R.string.connect_username))
            CasaTextField(
                state = password,
                focusRequester = passwordFocus,
                label = stringResource(R.string.connect_password),
                keyboardType = KeyboardType.Password,
                onImeAction = onSignIn,
            )
            /* The error sits beside Sign in rather than under the password: with found servers listed the
               form has no height to spare, and a two-line error there pushed it past the safe area. */
            Row(horizontalArrangement = Arrangement.spacedBy(CasaSpace.large), verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    onClick = onSignIn,
                    modifier = Modifier.focusRequester(button),
                    shape = ClickableSurfaceDefaults.shape(CasaTheme.shapes.pill),
                    colors = CasaFocus.colors(),
                    border = CasaFocus.border(CasaTheme.shapes.pill),
                    scale = CasaFocus.scale,
                ) {
                    Text(
                        text = stringResource(if (ui.signingIn) R.string.connect_signing_in else R.string.connect_sign_in),
                        style = CasaType.body,
                        modifier = Modifier.padding(horizontal = CasaSpace.large, vertical = CasaSpace.control),
                    )
                }
                Box(modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite }) {
                    ui.error?.message()?.let {
                        Text(text = stringResource(it), style = CasaType.caption, color = CasaTheme.colors.error)
                    }
                }
            }
        }
    }
}

private val previewServers = (1..16).map {
    DiscoveredServer(serverId = "s$it", name = "Server $it", baseUrl = "http://192.0.2.$it:8095", version = "2.10.16")
}

@Composable
private fun ConnectPreview(
    ui: ConnectViewModel.UiState,
    servers: ServerPickerState.Ui = ServerPickerState.Ui(),
    address: String = "",
    username: String = "",
    password: String = "",
) {
    CasaAmpTheme {
        ConnectScreen(
            address = TextFieldState(address),
            username = TextFieldState(username),
            password = TextFieldState(password),
            ui = ui,
            servers = servers,
            onFindServers = {},
            onSignIn = {},
        )
    }
}

@Preview(device = "id:tv_1080p")
@Composable
private fun ConnectEmptyPreview() = ConnectPreview(ConnectViewModel.UiState())

@Preview(device = "id:tv_1080p")
@Composable
private fun ConnectScanningPreview() = ConnectPreview(ConnectViewModel.UiState(), ServerPickerState.Ui(scanning = true))

@Preview(device = "id:tv_1080p")
@Composable
private fun ConnectServersFoundPreview() = ConnectPreview(ConnectViewModel.UiState(), ServerPickerState.Ui(servers = previewServers.take(2), searched = true))

@Preview(device = "id:tv_1080p")
@Composable
private fun ConnectManyServersPreview() = ConnectPreview(ConnectViewModel.UiState(), ServerPickerState.Ui(scanning = true, servers = previewServers))

@Preview(device = "id:tv_1080p")
@Composable
private fun ConnectNoneFoundPreview() = ConnectPreview(ConnectViewModel.UiState(), ServerPickerState.Ui(searched = true))

@Preview(device = "id:tv_1080p")
@Composable
private fun ConnectSigningInPreview() = ConnectPreview(
    ConnectViewModel.UiState(signingIn = true),
    address = "https://music.example.com",
    username = "listener",
)

@Preview(device = "id:tv_1080p")
@Composable
private fun ConnectErrorPreview() = ConnectPreview(
    ConnectViewModel.UiState(error = SignInError.WRONG_CREDENTIALS),
    address = "https://music.example.com",
    username = "listener",
)

@Preview(device = "id:tv_1080p")
@Composable
private fun ConnectServersAndTwoLineErrorPreview() = ConnectPreview(
    ConnectViewModel.UiState(error = SignInError.UNREACHABLE),
    ServerPickerState.Ui(scanning = true, servers = previewServers.take(3)),
    address = "http://192.0.2.1:8095",
    username = "listener",
)
