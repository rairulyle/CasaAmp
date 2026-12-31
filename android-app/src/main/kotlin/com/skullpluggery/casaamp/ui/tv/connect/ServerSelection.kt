package com.skullpluggery.casaamp.ui.tv.connect

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.server.DiscoveredServer
import com.skullpluggery.casaamp.core.server.ServerAddress
import com.skullpluggery.casaamp.core.server.ServerPickerState
import com.skullpluggery.casaamp.core.session.SignInError
import com.skullpluggery.casaamp.theme.AppIcons
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.ui.common.CasaIconButton
import com.skullpluggery.casaamp.ui.common.CasaSurface
import com.skullpluggery.casaamp.ui.common.CasaTextField
import com.skullpluggery.casaamp.ui.common.ChangingText
import com.skullpluggery.casaamp.ui.common.ComingBeside
import com.skullpluggery.casaamp.ui.common.ComingRow
import com.skullpluggery.casaamp.ui.common.ComingRows
import com.skullpluggery.casaamp.ui.common.ConnectViewModel
import com.skullpluggery.casaamp.ui.common.FieldButtonIconSize
import com.skullpluggery.casaamp.ui.common.FieldButtonSize
import com.skullpluggery.casaamp.ui.common.LoadingRing
import com.skullpluggery.casaamp.ui.common.LocalWindowLayout
import com.skullpluggery.casaamp.ui.common.clearOfKeyboard
import com.skullpluggery.casaamp.ui.common.lastOf
import com.skullpluggery.casaamp.ui.common.reachingOut
import com.skullpluggery.casaamp.ui.common.spinning
import com.skullpluggery.casaamp.ui.common.theme.CasaFocus
import com.skullpluggery.casaamp.ui.common.theme.tryRequestFocus

private val focusRoom = CasaSpace.small

/* The parts of the screen that come and go; a server is one by its address. */
private const val TYPE = "type"
private const val ALLOW = "allow"
private const val FIELD = "field"

/* Typing an address by hand is what is left where none was found, and where one was typed before. */
internal fun addressFieldShown(asked: Boolean, typed: String, servers: ServerPickerState.Ui): Boolean =
    asked || servers.localNetworkWanted || (servers.searched && !servers.scanning && servers.servers.isEmpty()) ||
        (typed.isNotEmpty() && servers.servers.none { it.baseUrl == typed })

@Composable
internal fun ServerSelection(
    adding: Boolean,
    address: TextFieldState,
    ui: ConnectViewModel.UiState,
    servers: ServerPickerState.Ui,
    onFindServers: () -> Unit,
    onConnect: () -> Unit,
    onChooseCertificate: (() -> Unit)?,
) {
    val firstFocus = remember { FocusRequester() }
    val typeFocus = remember { FocusRequester() }
    val fieldFocus = remember { FocusRequester() }
    val retryFocus = remember { FocusRequester() }
    var asked by rememberSaveable { mutableStateOf(false) }
    var pressed by remember { mutableStateOf(false) }
    var at by remember { mutableStateOf<String?>(null) }
    val typed = address.text.toString()
    val typing = addressFieldShown(asked, typed, servers)
    val connectingTo = typed.takeIf { ui.connecting }

    fun stays(part: String) = when (part) {
        TYPE -> !typing
        ALLOW -> servers.localNetworkWanted
        FIELD -> typing
        else -> servers.servers.any { it.baseUrl == part }
    }
    /* What has the focus. A part that goes loses it by that, before anything can be done about it, and still counts. */
    fun Modifier.asPart(part: String) = onFocusChanged { if (it.hasFocus) at = part else if (at == part && stays(part)) at = null }
    val focusFirst: () -> Unit = { (if (typing) listOf(retryFocus, fieldFocus) else listOf(firstFocus, typeFocus)).focusFirst() }

    LaunchedEffect(Unit) { onFindServers() }
    PageFocusEffect(focusFirst)
    LaunchedEffect(typing, servers) {
        when {
            pressed -> fieldFocus.tryRequestFocus()
            at?.let(::stays) == false || (at == TYPE && servers.servers.isNotEmpty()) -> focusFirst()
        }
        pressed = false
    }

    EntryFrame(title = stringResource(if (adding) R.string.accounts_add else R.string.connect_title)) {
        Row(modifier = Modifier.fillMaxWidth().padding(vertical = CasaSpace.medium), horizontalArrangement = Arrangement.spacedBy(CasaSpace.medium), verticalAlignment = Alignment.CenterVertically) {
            ChangingText(
                text = stringResource(
                    when {
                        servers.localNetworkWanted -> R.string.server_picker_local_network
                        servers.servers.isNotEmpty() -> R.string.server_picker_found
                        servers.searched && !servers.scanning -> R.string.server_picker_none_found
                        else -> R.string.server_picker_scanning
                    },
                ),
                style = CasaType.caption,
                color = CasaTheme.colors.textSecondary,
                modifier = Modifier.weight(1f).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
            )
            CasaIconButton(
                icon = AppIcons.Refresh,
                contentDescription = stringResource(if (servers.scanning) R.string.server_picker_scanning else R.string.server_picker_refresh),
                onClick = onFindServers,
                size = FieldButtonSize,
                iconSize = FieldButtonIconSize,
                iconModifier = if (servers.scanning) Modifier.spinning() else Modifier,
            )
        }
        ComingRow(visible = servers.localNetworkWanted) { LocalNetworkButton(Modifier.padding(bottom = CasaSpace.medium).asPart(ALLOW)) }
        Column(modifier = Modifier.fillMaxWidth().reachingOut(focusRoom)) {
            ComingRows(servers.servers, key = { it.baseUrl }, gap = 0.dp) { server ->
                ServerRow(
                    server = server,
                    connecting = server.baseUrl == connectingTo,
                    onClick = {
                        address.setTextAndPlaceCursorAtEnd(server.baseUrl)
                        asked = false
                        onConnect()
                    },
                    modifier = Modifier
                        .padding(horizontal = focusRoom, vertical = focusRoom / 2)
                        .then(if (server == servers.servers.firstOrNull()) Modifier.focusRequester(firstFocus) else Modifier)
                        .asPart(server.baseUrl),
                )
            }
            ComingRow(visible = typing) {
                Column(modifier = Modifier.asPart(FIELD).padding(start = focusRoom, end = focusRoom, top = CasaSpace.medium, bottom = focusRoom), verticalArrangement = Arrangement.spacedBy(CasaSpace.medium)) {
                    CasaTextField(
                        state = address,
                        focusRequester = fieldFocus,
                        modifier = Modifier.clearOfKeyboard(),
                        label = stringResource(R.string.connect_address),
                        placeholder = stringResource(R.string.connect_address_hint),
                        keyboardType = KeyboardType.Uri,
                        onImeAction = onConnect,
                    )
                    FormButton(
                        text = stringResource(if (ui.connecting) R.string.connect_connecting else R.string.connect_continue),
                        onClick = sending(onConnect),
                        modifier = if (typed.isEmpty()) Modifier else Modifier.focusRequester(retryFocus),
                        wide = true,
                    )
                }
            }
        }
        Problem(ui.error.takeUnless { it == SignInError.LOCAL_NETWORK && servers.localNetworkWanted }, onChooseCertificate, leave = { listOf(retryFocus, fieldFocus, firstFocus).focusFirst() })
        ComingRow(visible = !typing, gap = CasaSpace.control) {
            FormButton(
                text = stringResource(R.string.connect_type_address),
                onClick = {
                    pressed = true
                    asked = true
                },
                modifier = Modifier.focusRequester(typeFocus).asPart(TYPE),
                quiet = true,
            )
        }
    }
}

@Composable
private fun ServerRow(server: DiscoveredServer, connecting: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) = CasaSurface(
    onClick = onClick,
    modifier = modifier.fillMaxWidth(),
    shape = ClickableSurfaceDefaults.shape(CasaTheme.shapes.card),
    colors = CasaFocus.colors(),
    border = CasaFocus.border(CasaTheme.shapes.card),
    scale = CasaFocus.wideScale,
) {
    Row(modifier = Modifier.padding(horizontal = CasaSpace.large, vertical = CasaSpace.control), verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = server.name, style = CasaType.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
            /* The name is the announcer's to choose; the address is what was really seen, so it is measured first and never cut. */
            Row(horizontalArrangement = Arrangement.spacedBy(CasaSpace.medium)) {
                Text(text = server.baseUrl, style = CasaType.caption, color = CasaTheme.colors.textSecondary, maxLines = 1, softWrap = false)
                if (ServerAddress.parse(server.baseUrl)?.isSecure == false) {
                    Text(text = stringResource(R.string.server_picker_not_encrypted), style = CasaType.caption, color = CasaTheme.colors.textTertiary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        ComingBeside(visible = connecting, gap = CasaSpace.medium) { LoadingRing() }
    }
}

/* What went wrong, and what can be done about it here. The button goes once that is done, and `leave` takes the focus from it. */
@Composable
internal fun Problem(error: SignInError?, onChooseCertificate: (() -> Unit)?, leave: () -> Unit) {
    val message = error?.message(canChooseCertificate = onChooseCertificate != null)
    val last = lastOf(message)
    var allowFocused by remember { mutableStateOf(false) }
    LaunchedEffect(error) {
        if (error != SignInError.LOCAL_NETWORK && allowFocused) leave()
        allowFocused = false
    }
    val requester = remember { BringIntoViewRequester() }
    var size by remember { mutableStateOf(IntSize.Zero) }
    val barsBelow = with(LocalDensity.current) { LocalWindowLayout.current.edges.bottom.toPx() }
    /* Each time it has grown, as it takes its room slowly. */
    LaunchedEffect(size) { if (message != null) requester.bringIntoView(Rect(0f, 0f, size.width.toFloat(), size.height + barsBelow)) }
    Column(modifier = Modifier.bringIntoViewRequester(requester).onSizeChanged { size = it }, horizontalAlignment = Alignment.CenterHorizontally) {
        ComingRow(visible = message != null, gap = CasaSpace.medium) { last?.let { Said(stringResource(it), isError = true) } }
        ComingRow(visible = error == SignInError.CLIENT_CERTIFICATE && onChooseCertificate != null, gap = CasaSpace.medium) {
            FormButton(text = stringResource(R.string.client_certificate_choose), onClick = {
                leave()
                onChooseCertificate?.invoke()
            })
        }
        ComingRow(visible = error == SignInError.LOCAL_NETWORK, gap = CasaSpace.medium) { LocalNetworkButton(Modifier.onFocusChanged { if (it.isFocused || error == SignInError.LOCAL_NETWORK) allowFocused = it.isFocused }) }
    }
}
