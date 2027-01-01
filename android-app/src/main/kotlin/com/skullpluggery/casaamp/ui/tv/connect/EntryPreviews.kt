package com.skullpluggery.casaamp.ui.tv.connect

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.skullpluggery.casaamp.core.server.DiscoveredServer
import com.skullpluggery.casaamp.core.server.ServerPickerState
import com.skullpluggery.casaamp.core.session.ApprovalSignIn
import com.skullpluggery.casaamp.core.session.BrowserMethod
import com.skullpluggery.casaamp.core.session.SignInError
import com.skullpluggery.casaamp.core.session.SignInOffer
import com.skullpluggery.casaamp.core.theme.Themes
import com.skullpluggery.casaamp.signin.DeviceSignIn
import com.skullpluggery.casaamp.theme.CasaThemePreview
import com.skullpluggery.casaamp.theme.ThemedBackdrop
import com.skullpluggery.casaamp.ui.common.ConnectViewModel
import com.skullpluggery.casaamp.ui.common.theme.CasaAmpTheme

private const val ADDRESS = "https://music.example.com"
private val servers = (1..16).map { DiscoveredServer(serverId = "s$it", name = "Server $it", baseUrl = "http://192.0.2.$it:8095", version = "2.10.16") }
private val offer = SignInOffer(inBrowser = listOf(BrowserMethod("homeassistant", "Home Assistant")), approval = true)

@Composable
private fun EntryPreview(screen: @Composable () -> Unit) = CasaThemePreview(Themes.dynamic) {
    CasaAmpTheme {
        ThemedBackdrop()
        screen()
    }
}

@Composable
private fun ServerPreview(servers: ServerPickerState.Ui, address: String = "", ui: ConnectViewModel.UiState = ConnectViewModel.UiState()) =
    EntryPreview { ServerSelection(adding = false, TextFieldState(address), ui, servers, onFindServers = {}, onConnect = {}, onChooseCertificate = {}) }

@Composable
private fun CodePreview(state: DeviceSignIn.State) =
    EntryPreview { OtherDeviceSignIn(ADDRESS, state, ConnectViewModel.UiState(), onNewCode = {}, onServer = {}, onPassword = {}) }

@Composable
private fun PasswordPreview(ways: ConnectViewModel.WaysUi = ConnectViewModel.WaysUi(), byToken: Boolean = false, ui: ConnectViewModel.UiState = ConnectViewModel.UiState()) =
    EntryPreview { PasswordSignIn(ADDRESS, TextFieldState("listener"), TextFieldState(), TextFieldState(), byToken, {}, ui, ways, OtherWaysActions({}, {}, {}), onSignIn = {}, onServer = {}, onOtherDevice = {}, onChooseCertificate = {}) }

@Preview(device = "id:tv_1080p")
@Composable
private fun LookingPreview() = ServerPreview(ServerPickerState.Ui(scanning = true))

@Preview(device = "id:tv_1080p")
@Composable
private fun ConnectingPreview() = ServerPreview(ServerPickerState.Ui(servers = servers.take(3), searched = true), servers[1].baseUrl, ConnectViewModel.UiState(connecting = true))

@Preview(device = "id:tv_1080p")
@Composable
private fun ManyServersPreview() = ServerPreview(ServerPickerState.Ui(scanning = true, servers = servers))

@Preview(device = "id:tv_1080p")
@Composable
private fun NoneFoundPreview() = ServerPreview(ServerPickerState.Ui(searched = true))

@Preview(device = "id:tv_1080p")
@Composable
private fun ConnectionFailedPreview() = ServerPreview(ServerPickerState.Ui(servers = servers.take(1), searched = true), ADDRESS, ConnectViewModel.UiState(error = SignInError.UNREACHABLE))

@Preview(device = "id:tv_1080p")
@Composable
private fun CertificateWantedPreview() = ServerPreview(ServerPickerState.Ui(searched = true), ADDRESS, ConnectViewModel.UiState(error = SignInError.CLIENT_CERTIFICATE))

@Preview(device = "id:tv_1080p")
@Composable
private fun CertificateUntrustedPreview() = ServerPreview(ServerPickerState.Ui(searched = true), ADDRESS, ConnectViewModel.UiState(error = SignInError.CERTIFICATE_UNTRUSTED))

@Preview(device = "id:tv_1080p")
@Composable
private fun CodeWaitingPreview() = CodePreview(DeviceSignIn.State.Waiting("http://192.0.2.20:41234/ABCDEFGH", "ABCDEFGH"))

@Preview(device = "id:tv_1080p")
@Composable
private fun CodeExpiredPreview() = CodePreview(DeviceSignIn.State.Expired)

@Preview(device = "id:tv_1080p")
@Composable
private fun EveryWayPreview() = PasswordPreview(ConnectViewModel.WaysUi(offer))

@Preview(device = "id:tv_1080p")
@Composable
private fun WrongCredentialsPreview() = PasswordPreview(ui = ConnectViewModel.UiState(error = SignInError.WRONG_CREDENTIALS))

@Preview(device = "id:tv_1080p")
@Composable
private fun TokenRejectedPreview() = PasswordPreview(byToken = true, ui = ConnectViewModel.UiState(error = SignInError.TOKEN_REJECTED))

@Preview(device = "id:tv_1080p")
@Composable
private fun ApprovalPreview() = PasswordPreview(ConnectViewModel.WaysUi(offer.copy(password = false), approval = ApprovalSignIn.State.Waiting("ABCD2345", "$ADDRESS/?user_code=ABCD2345", 581)))
