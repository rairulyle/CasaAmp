package com.skullpluggery.casaamp.ui.tv.connect

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.server.ServerAddress
import com.skullpluggery.casaamp.signin.DeviceSignIn
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.ui.common.ConnectViewModel
import com.skullpluggery.casaamp.ui.common.LoadingRing
import com.skullpluggery.casaamp.ui.common.LocalWindowLayout
import com.skullpluggery.casaamp.ui.common.QrCode
import com.skullpluggery.casaamp.ui.common.lastOf
import com.skullpluggery.casaamp.ui.common.theme.tryRequestFocus
import com.skullpluggery.casaamp.ui.tv.nav.PageChange
import com.skullpluggery.casaamp.ui.tv.nav.PageWay
import com.skullpluggery.casaamp.ui.tv.nav.transform

private val wordsWidth = 320.dp

/** The code is what this screen is for; everything else is around it, or beside it in a low window. */
@Composable
internal fun OtherDeviceSignIn(
    address: String,
    state: DeviceSignIn.State,
    ui: ConnectViewModel.UiState,
    onNewCode: () -> Unit,
    onServer: () -> Unit,
    onPassword: (() -> Unit)?,
) {
    val layout = LocalWindowLayout.current
    val passwordFocus = remember { FocusRequester() }
    val serverFocus = remember { FocusRequester() }
    val codeFocus = remember { FocusRequester() }
    var inUse by remember { mutableStateOf(false) }
    val leaveCode: () -> Unit = { (if (onPassword == null) serverFocus else passwordFocus).tryRequestFocus() }
    PageFocusEffect { leaveCode() }
    LaunchedEffect(state) { if (state == DeviceSignIn.State.Expired && inUse) codeFocus.tryRequestFocus() }

    val code = @Composable {
        Code(state = state, focus = codeFocus) {
            /* The button goes with the code that has expired, and the focus with it. */
            leaveCode()
            onNewCode()
        }
    }
    val waiting = lastOf(state as? DeviceSignIn.State.Waiting)
    val words = @Composable {
        if (waiting != null) Said(stringResource(R.string.other_device_open, waiting.url))
        SignInSafety(address, pageShown = true)
    }
    val password = @Composable {
        if (onPassword != null) FormButton(text = stringResource(R.string.sign_in_by_password), onClick = onPassword, modifier = Modifier.focusRequester(passwordFocus), quiet = true)
    }
    val title = stringResource(R.string.other_device_scan)
    val used = Modifier.onFocusChanged { inUse = it.hasFocus }
    if (layout.entryBeside) {
        val clearOfLogo = layout.width - (layout.edges.start + logoSize + CasaSpace.medium) * 2
        EntryFrame(title = null, width = (layout.codeSize + CasaSpace.edgeHorizontal + wordsWidth).coerceAtMost(clearOfLogo)) {
            Row(modifier = used, horizontalArrangement = Arrangement.spacedBy(CasaSpace.edgeHorizontal), verticalAlignment = Alignment.CenterVertically) {
                code()
                Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    EntryTitle(title)
                    ServerLink(address, onServer, Modifier.focusRequester(serverFocus))
                    Column(modifier = Modifier.padding(vertical = CasaSpace.medium)) { words() }
                    password()
                    Problem(ui.error, onChooseCertificate = null, leave = leaveCode)
                }
            }
        }
    } else {
        EntryFrame(title = title) {
            Column(modifier = used, horizontalAlignment = Alignment.CenterHorizontally) {
                ServerLink(address, onServer, Modifier.focusRequester(serverFocus))
                Box(modifier = Modifier.padding(top = CasaSpace.medium, bottom = CasaSpace.control)) { code() }
                words()
                Problem(ui.error, onChooseCertificate = null, leave = leaveCode)
                Box(modifier = Modifier.padding(top = CasaSpace.small)) { password() }
            }
        }
    }
}

/* Everything the code gives way to has its size, so nothing around it moves. */
@Composable
private fun Code(state: DeviceSignIn.State, focus: FocusRequester, onNewCode: () -> Unit) {
    AnimatedContent(
        targetState = state,
        modifier = Modifier.size(LocalWindowLayout.current.codeSize),
        transitionSpec = { PageChange.Fade.transform(PageWay.Forward) using null },
        contentKey = { (it as? DeviceSignIn.State.Waiting)?.url ?: it::class },
        label = "code",
    ) { shown ->
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            when (shown) {
                is DeviceSignIn.State.Waiting -> {
                    val about = stringResource(R.string.other_device_waiting)
                    QrCode(
                        text = shown.url,
                        dark = CasaTheme.colors.background,
                        light = CasaTheme.colors.text,
                        modifier = Modifier.fillMaxSize().clip(CasaTheme.shapes.card).semantics { contentDescription = about },
                    )
                }
                DeviceSignIn.State.Received -> Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(CasaSpace.medium)) {
                    LoadingRing()
                    Said(stringResource(R.string.connect_signing_in))
                }
                DeviceSignIn.State.Off, DeviceSignIn.State.Unavailable -> LoadingRing(Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                DeviceSignIn.State.Expired -> Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(CasaSpace.medium)) {
                    Said(stringResource(R.string.other_device_expired))
                    FormButton(text = stringResource(R.string.other_device_new_code), onClick = onNewCode, modifier = Modifier.focusRequester(focus))
                }
            }
        }
    }
}

/* Who could read along: on the way to the server, or on the way to the page here, which never has encryption of its own. */
@Composable
internal fun SignInSafety(address: String, pageShown: Boolean) {
    val encrypted = ServerAddress.parse(address)?.isSecure != false
    when {
        !encrypted -> Said(stringResource(R.string.connect_unencrypted))
        pageShown -> Said(stringResource(R.string.other_device_unencrypted))
    }
}
