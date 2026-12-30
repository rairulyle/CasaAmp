package com.skullpluggery.casaamp.ui.tv.connect

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.server.DiscoveredServer
import com.skullpluggery.casaamp.core.server.ServerAddress
import com.skullpluggery.casaamp.core.server.ServerPickerState
import com.skullpluggery.casaamp.core.session.ApprovalSignIn
import com.skullpluggery.casaamp.core.session.BrowserMethod
import com.skullpluggery.casaamp.core.session.SignInError
import com.skullpluggery.casaamp.core.session.SignInOffer
import com.skullpluggery.casaamp.core.theme.Themes
import com.skullpluggery.casaamp.signin.DeviceSignIn
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaThemePreview
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.ui.common.CasaSurface
import com.skullpluggery.casaamp.ui.common.CasaTextField
import com.skullpluggery.casaamp.ui.common.ConnectViewModel
import com.skullpluggery.casaamp.ui.common.LocalWindowLayout
import com.skullpluggery.casaamp.ui.common.ServerPicker
import com.skullpluggery.casaamp.ui.common.theme.CasaAmpTheme
import com.skullpluggery.casaamp.ui.common.theme.CasaFocus
import com.skullpluggery.casaamp.ui.common.theme.InitialFocusEffect
import com.skullpluggery.casaamp.ui.common.theme.tryRequestFocus

private val formMaxWidth = 560.dp
private val markSize = 20.dp

@StringRes
internal fun SignInError.message(canChooseCertificate: Boolean): Int? = when (this) {
    SignInError.INVALID_ADDRESS -> R.string.error_invalid_address
    SignInError.UNREACHABLE -> R.string.error_unreachable
    SignInError.CLIENT_CERTIFICATE -> certificateMessage(canChooseCertificate)
    SignInError.LOCAL_NETWORK -> R.string.error_local_network
    SignInError.SERVER_TOO_OLD -> R.string.error_server_too_old
    SignInError.WRONG_CREDENTIALS -> R.string.error_wrong_credentials
    SignInError.FAILED -> R.string.error_sign_in_failed
    SignInError.BUSY -> null
}

/* Where the device has no certificate chooser, installing one is all that can be named. */
@StringRes
internal fun certificateMessage(canChoose: Boolean): Int =
    if (canChoose) R.string.error_client_certificate else R.string.error_client_certificate_install

internal fun SignInError.isAboutAddress(): Boolean = when (this) {
    SignInError.INVALID_ADDRESS, SignInError.UNREACHABLE, SignInError.SERVER_TOO_OLD -> true
    SignInError.CLIENT_CERTIFICATE, SignInError.LOCAL_NETWORK, SignInError.WRONG_CREDENTIALS, SignInError.FAILED, SignInError.BUSY -> false
}

@Composable
fun ConnectScreen(
    adding: Boolean,
    address: TextFieldState,
    username: TextFieldState,
    password: TextFieldState,
    ui: ConnectViewModel.UiState,
    servers: ServerPickerState.Ui,
    otherDevice: ConnectViewModel.OtherDeviceUi,
    ways: ConnectViewModel.WaysUi,
    waysActions: OtherWaysActions,
    onFindServers: () -> Unit,
    onSignIn: () -> Unit,
    onNewCode: () -> Unit,
    onChooseCertificate: (() -> Unit)?,
) {
    val addressFocus = remember { FocusRequester() }
    val usernameFocus = remember { FocusRequester() }
    val passwordFocus = remember { FocusRequester() }
    val button = remember { FocusRequester() }
    val waysFocus = remember { FocusRequester() }
    var formFocused by remember { mutableStateOf(false) }
    var formShown by remember { mutableStateOf(ways.offer.password) }
    /* As where the code expires: the focus leaves the fields before they do. */
    LaunchedEffect(ways.offer.password) {
        if (!ways.offer.password && formFocused) waysFocus.tryRequestFocus()
        formShown = ways.offer.password
    }

    InitialFocusEffect {
        listOf(address to addressFocus, username to usernameFocus, password to passwordFocus)
            .firstOrNull { (state, _) -> state.text.isEmpty() }
            ?.second
            ?.requestFocus()
            ?: button.requestFocus()
    }
    LaunchedEffect(ui.error) {
        /* Known while the user is still typing, and its action stands beside Sign in, or explained over the screen: the focus stays where it is. */
        ui.error?.takeUnless { it == SignInError.CLIENT_CERTIFICATE || it == SignInError.LOCAL_NETWORK }?.let { (if (it.isAboutAddress()) addressFocus else passwordFocus).tryRequestFocus() }
    }

    val compact = LocalWindowLayout.current.compact
    val chooseCertificate: @Composable () -> Unit = {
        if (ui.error == SignInError.CLIENT_CERTIFICATE && onChooseCertificate != null) FormButton(
            text = stringResource(R.string.client_certificate_choose),
            onClick = {
                // The pill goes away once a certificate is chosen.
                button.tryRequestFocus()
                onChooseCertificate()
            },
        )
    }

    val unencrypted by remember { derivedStateOf { ServerAddress.parse(address.text.toString())?.isSecure == false } }

    FormArea {
        /* While one of the other ways is under way, it alone is shown. */
        val pageShown = otherDevice.visible && ways.shown == WaysShown.CHOICE
        val beside: @Composable () -> Unit = {
            Column(modifier = Modifier.width(otherDeviceWidth), verticalArrangement = Arrangement.spacedBy(CasaSpace.large)) {
                if (!ways.isEmpty) OtherWays(ways, ui.signingIn, waysActions, waysFocus)
                if (pageShown) OtherDeviceSignIn(
                    state = otherDevice.state,
                    signingIn = ui.signingIn,
                    addressEncrypted = !unencrypted,
                    onNewCode = onNewCode,
                    takeFocus = { (if (formShown) button else addressFocus).tryRequestFocus() },
                )
            }
        }
        FormAndWays(beside.takeIf { pageShown || !ways.isEmpty }) {
            Column(
                modifier = Modifier.widthIn(max = formMaxWidth).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(CasaSpace.medium),
            ) {
                Text(text = stringResource(if (adding) R.string.accounts_add else R.string.connect_title), style = CasaType.screenTitle, color = CasaTheme.colors.text)
                ServerPicker(
                    state = address,
                    focusRequester = addressFocus,
                    ui = servers,
                    onRefresh = onFindServers,
                    onPicked = { (if (formShown) usernameFocus else waysFocus).tryRequestFocus() },
                    label = stringResource(R.string.connect_address),
                    placeholder = stringResource(R.string.connect_address_hint),
                )
                if (unencrypted) Said(stringResource(R.string.connect_unencrypted))
                if (formShown) Column(modifier = Modifier.onFocusChanged { formFocused = it.hasFocus }, verticalArrangement = Arrangement.spacedBy(CasaSpace.medium)) {
                    CasaTextField(state = username, focusRequester = usernameFocus, label = stringResource(R.string.connect_username))
                    CasaTextField(
                        state = password,
                        focusRequester = passwordFocus,
                        label = stringResource(R.string.connect_password),
                        keyboardType = KeyboardType.Password,
                        onImeAction = onSignIn,
                    )
                }
                /* The error sits beside Sign in rather than under the password: with found servers listed the
                   form has no height to spare, and a two-line error there pushed it past the safe area. */
                Row(horizontalArrangement = Arrangement.spacedBy(CasaSpace.large), verticalAlignment = Alignment.CenterVertically) {
                    if (formShown) FormButton(
                        text = stringResource(if (ui.signingIn) R.string.connect_signing_in else R.string.connect_sign_in),
                        onClick = onSignIn,
                        /* Else the server picker's button, which is nearer, would be the one to the right. */
                        modifier = Modifier.focusRequester(button).focusProperties { if (ways.hasButton) right = waysFocus },
                    )
                    Box(modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite }) {
                        if (ui.signingIn && !formShown) Text(text = stringResource(R.string.connect_signing_in), style = CasaType.caption, color = CasaTheme.colors.textSecondary)
                        ui.error?.message(canChooseCertificate = onChooseCertificate != null)?.let {
                            Text(text = stringResource(it), style = CasaType.caption, color = CasaTheme.colors.error)
                        }
                    }
                    if (!compact) chooseCertificate()
                }
                if (compact) chooseCertificate()
            }
        }
    }
}

@Composable
internal fun FormButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, mark: ImageVector? = null) = CasaSurface(
    onClick = onClick,
    modifier = modifier,
    shape = ClickableSurfaceDefaults.shape(CasaTheme.shapes.pill),
    colors = CasaFocus.colors(),
    border = CasaFocus.border(CasaTheme.shapes.pill),
    scale = CasaFocus.scale,
) {
    Row(
        modifier = Modifier.padding(horizontal = CasaSpace.large, vertical = CasaSpace.control),
        horizontalArrangement = Arrangement.spacedBy(CasaSpace.control),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        mark?.let { Icon(imageVector = it, contentDescription = null, modifier = Modifier.size(markSize)) }
        Text(text = text, style = CasaType.body)
    }
}

/* On a touched device it scrolls, so that the keyboard hides no field. */
@Composable
private fun FormArea(content: @Composable () -> Unit) {
    val layout = LocalWindowLayout.current
    val area = Modifier.fillMaxSize().background(CasaTheme.colors.background)
    if (layout.television) {
        Box(modifier = area.padding(horizontal = CasaSpace.edgeHorizontal), contentAlignment = Alignment.Center) { content() }
        return
    }
    val margins = with(layout.textEdges) { Modifier.padding(start = start, end = end, top = top, bottom = bottom) }
    Box(modifier = area.imePadding(), contentAlignment = if (layout.book != null) Alignment.CenterStart else Alignment.Center) {
        Box(modifier = Modifier.verticalScroll(rememberScrollState()).then(margins)) { content() }
    }
}

/* The other ways keep their width, and the form takes what is left. */
@Composable
private fun FormAndWays(ways: (@Composable () -> Unit)?, form: @Composable () -> Unit) {
    val layout = LocalWindowLayout.current
    if (layout.connectBeside) {
        Row(horizontalArrangement = Arrangement.spacedBy(layout.connectGap), verticalAlignment = Alignment.CenterVertically) {
            Box(modifier = layout.connectFormWidth?.let { Modifier.width(it) } ?: Modifier.weight(1f, fill = false)) { form() }
            ways?.invoke()
        }
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(layout.connectGap)) {
            form()
            ways?.invoke()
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
    otherDevice: DeviceSignIn.State = DeviceSignIn.State.Off,
    ways: ConnectViewModel.WaysUi = ConnectViewModel.WaysUi(),
) {
    CasaThemePreview(Themes.dynamic) {
        CasaAmpTheme {
            ConnectScreen(
                adding = false,
                address = TextFieldState(address),
                username = TextFieldState(username),
                password = TextFieldState(password),
                ui = ui,
                servers = servers,
                otherDevice = ConnectViewModel.OtherDeviceUi(visible = otherDevice != DeviceSignIn.State.Off && otherDevice != DeviceSignIn.State.Unavailable, state = otherDevice),
                ways = ways,
                waysActions = OtherWaysActions({}, {}, {}),
                onFindServers = {},
                onSignIn = {},
                onNewCode = {},
                onChooseCertificate = {},
            )
        }
    }
}

private val previewWaiting = DeviceSignIn.State.Waiting("http://192.0.2.20:41234/ABCDEFGH", "ABCDEFGH")

@Preview(device = "id:tv_1080p")
@Composable
private fun ConnectOtherDeviceWaitingPreview() = ConnectPreview(
    ConnectViewModel.UiState(),
    ServerPickerState.Ui(servers = previewServers.take(3), searched = true),
    address = "https://music.example.com",
    otherDevice = previewWaiting,
)

@Preview(device = "id:tv_1080p")
@Composable
private fun ConnectOtherDeviceWaitingErrorPreview() = ConnectPreview(
    ConnectViewModel.UiState(error = SignInError.UNREACHABLE),
    ServerPickerState.Ui(scanning = true, servers = previewServers.take(3)),
    address = "https://music.example.com",
    otherDevice = previewWaiting,
)

@Preview(device = "id:tv_1080p")
@Composable
private fun ConnectOtherDeviceExpiredPreview() = ConnectPreview(
    ConnectViewModel.UiState(),
    address = "https://music.example.com",
    otherDevice = DeviceSignIn.State.Expired,
)

@Preview(device = "id:tv_1080p")
@Composable
private fun ConnectOtherDeviceUnavailablePreview() = ConnectPreview(
    ConnectViewModel.UiState(),
    address = "https://music.example.com",
    otherDevice = DeviceSignIn.State.Unavailable,
)

private val previewOffer = SignInOffer(inBrowser = listOf(BrowserMethod("homeassistant", "Home Assistant")), approval = true)

@Preview(device = "id:tv_1080p")
@Composable
private fun ConnectEveryWayPreview() = ConnectPreview(
    ConnectViewModel.UiState(),
    address = "https://music.example.com",
    ways = ConnectViewModel.WaysUi(previewOffer),
)

@Preview(device = "id:tv_1080p")
@Composable
private fun ConnectApprovalPreview() = ConnectPreview(
    ConnectViewModel.UiState(),
    address = "https://music.example.com",
    ways = ConnectViewModel.WaysUi(
        previewOffer.copy(password = false),
        approval = ApprovalSignIn.State.Waiting("ABCD2345", "https://music.example.com/?user_code=ABCD2345", 581),
    ),
)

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
private fun ConnectClientCertificatePreview() = ConnectPreview(
    ConnectViewModel.UiState(error = SignInError.CLIENT_CERTIFICATE),
    ServerPickerState.Ui(servers = previewServers.take(3), searched = true),
    address = "https://music.example.com",
)

@Preview(device = "id:tv_1080p")
@Composable
private fun ConnectServersAndTwoLineErrorPreview() = ConnectPreview(
    ConnectViewModel.UiState(error = SignInError.UNREACHABLE),
    ServerPickerState.Ui(scanning = true, servers = previewServers.take(3)),
    address = "http://192.0.2.1:8095",
    username = "listener",
)
