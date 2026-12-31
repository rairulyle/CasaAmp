package com.skullpluggery.casaamp.ui.tv.accounts

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.session.Account
import com.skullpluggery.casaamp.core.session.SignInError
import com.skullpluggery.casaamp.core.theme.Themes
import com.skullpluggery.casaamp.theme.AppIcons
import com.skullpluggery.casaamp.theme.CasaMotion
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaThemePreview
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.theme.LocalEffects
import com.skullpluggery.casaamp.ui.common.AccountsViewModel
import com.skullpluggery.casaamp.ui.common.Avatar
import com.skullpluggery.casaamp.ui.common.CasaIcon
import com.skullpluggery.casaamp.ui.common.CasaSurface
import com.skullpluggery.casaamp.ui.common.ChangingText
import com.skullpluggery.casaamp.ui.common.ComingRow
import com.skullpluggery.casaamp.ui.common.LocalWindowLayout
import com.skullpluggery.casaamp.ui.common.lastOf
import com.skullpluggery.casaamp.ui.common.theme.CasaAmpTheme
import com.skullpluggery.casaamp.ui.common.theme.CasaFocus
import com.skullpluggery.casaamp.ui.common.theme.tryRequestFocus
import com.skullpluggery.casaamp.ui.tv.connect.EntryFrame
import com.skullpluggery.casaamp.ui.tv.connect.FormButton
import com.skullpluggery.casaamp.ui.tv.connect.PageFocusEffect
import com.skullpluggery.casaamp.ui.tv.connect.message
import com.skullpluggery.casaamp.ui.tv.frame.LocalNetworkFixer

private val avatarSize = 128.dp
private val accountWidth = 176.dp
private val messageHeight = 44.dp
private val addIconSize = 48.dp

/* What is not being signed in to, while something is. */
private const val RECEDED = 0.4f

/* `Account.baseUrl` is always a scheme and an authority. */
internal val Account.host get() = baseUrl.substringAfter("://")

@Composable
fun AccountPickerScreen(ui: AccountsViewModel.Ui, onPick: (String) -> Unit, onAdd: () -> Unit, onChooseCertificate: ((Account) -> Unit)?) {
    val start = remember {
        val shown = ui.switchingTo ?: ui.failure?.accountId
        with(ui.accounts) { firstOrNull { it.id == shown } ?: firstOrNull { it.active } ?: firstOrNull() }?.id
    }
    val startFocus = remember { FocusRequester() }
    PageFocusEffect { startFocus.tryRequestFocus() }

    val layout = LocalWindowLayout.current
    EntryFrame(title = stringResource(R.string.accounts_title), width = Dp.Unspecified, sideRoom = false) {
        // The padding is inside the scroll, which clips: it is the room a focused avatar grows into.
        Row(modifier = Modifier.horizontalScroll(rememberScrollState()).padding(start = layout.edges.start, end = layout.edges.end, top = CasaSpace.large + CasaSpace.medium, bottom = CasaSpace.large)) {
            ui.accounts.forEach { account ->
                AccountItem(
                    account = account,
                    switching = account.id == ui.switchingTo,
                    showHost = ui.severalServers,
                    onClick = { onPick(account.id) },
                    modifier = if (account.id == start) Modifier.focusRequester(startFocus) else Modifier,
                    recedes = ui.busy && account.id != ui.switchingTo,
                )
            }
            AddItem(onClick = onAdd, recedes = ui.busy)
        }
        Box(
            modifier = Modifier.fillMaxWidth().heightIn(min = messageHeight).semantics { liveRegion = LiveRegionMode.Polite },
            contentAlignment = Alignment.TopCenter,
        ) {
            val failure = lastOf(ui.failure)
            ComingRow(visible = ui.failure != null) {
                failure?.let {
                    Text(text = failureText(it, ui.accounts, onChooseCertificate != null), style = CasaType.caption, color = CasaTheme.colors.error, textAlign = TextAlign.Center)
                }
            }
        }
        ComingRow(visible = ui.failure?.error == SignInError.LOCAL_NETWORK && !ui.busy) {
            FormButton(text = stringResource(R.string.local_network_allow), onClick = LocalNetworkFixer.current)
        }
        val wantedBy = lastOf(ui.certificateWantedBy)
        ComingRow(visible = ui.certificateWantedBy != null && onChooseCertificate != null) {
            FormButton(
                text = stringResource(R.string.client_certificate_choose),
                onClick = {
                    // The pill goes away once a certificate is chosen.
                    startFocus.tryRequestFocus()
                    wantedBy?.let { onChooseCertificate?.invoke(it) }
                },
            )
        }
    }
}

@Composable
private fun failureText(failure: AccountsViewModel.Failure, accounts: List<Account>, canChooseCertificate: Boolean): String {
    val rejected = accounts.firstOrNull { it.id == failure.accountId && !it.signedIn }
    return if (rejected != null) {
        stringResource(R.string.accounts_sign_in_again, rejected.name)
    } else {
        stringResource(failure.error.message(canChooseCertificate) ?: R.string.accounts_busy)
    }
}

/* Stands after the accounts, as another one to choose. */
@Composable
private fun AddItem(onClick: () -> Unit, recedes: Boolean) {
    val label = stringResource(R.string.accounts_add)
    CirclePick(label = label, description = label, onClick = onClick, recedes = recedes) {
        CasaIcon(icon = AppIcons.Add, contentDescription = null, modifier = Modifier.size(addIconSize).align(Alignment.Center))
    }
}

@Composable
private fun CirclePick(
    label: String,
    description: String,
    onClick: () -> Unit,
    recedes: Boolean,
    modifier: Modifier = Modifier,
    below: @Composable () -> Unit = {},
    content: @Composable BoxScope.() -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val strength by animateFloatAsState(if (recedes) RECEDED else 1f, if (LocalEffects.current.motion) CasaMotion.pageFades else snap(), label = "recedes")
    Column(modifier = Modifier.width(accountWidth).graphicsLayer { alpha = strength }, horizontalAlignment = Alignment.CenterHorizontally) {
        CasaSurface(
            onClick = onClick,
            modifier = modifier
                .onFocusChanged { focused = it.isFocused }
                .size(avatarSize)
                .semantics { contentDescription = description },
            shape = ClickableSurfaceDefaults.shape(CircleShape),
            colors = CasaFocus.colors(),
            border = CasaFocus.border(CircleShape, aroundPicture = true),
            scale = CasaFocus.pictureScale(CasaFocus.FOCUSED_SCALE_AVATAR),
            content = content,
        )
        Line(
            text = label,
            style = CasaType.rowTitle,
            color = if (focused) CasaTheme.colors.text else CasaTheme.colors.textSecondary,
            modifier = Modifier.padding(top = CasaSpace.large),
        )
        below()
    }
}

@Composable
private fun AccountItem(account: Account, switching: Boolean, showHost: Boolean, onClick: () -> Unit, recedes: Boolean, modifier: Modifier = Modifier) {
    val status = when {
        switching -> stringResource(R.string.connect_signing_in)
        !account.signedIn -> stringResource(R.string.accounts_signed_out)
        else -> ""
    }
    CirclePick(
        label = account.name,
        description = listOfNotNull(account.name, account.host.takeIf { showHost }, status.ifEmpty { null }).joinToString(", "),
        onClick = onClick,
        recedes = recedes,
        modifier = modifier,
        below = {
            if (showHost) Line(text = account.host, style = CasaType.caption, color = CasaTheme.colors.textSecondary)
            // Always there, so the screen does not move when a status comes or goes.
            ChangingText(text = status, style = CasaType.caption, color = CasaTheme.colors.textSecondary, maxLines = 1, modifier = Modifier.padding(horizontal = CasaSpace.small))
        },
    ) {
        Avatar(account = account, initialStyle = CasaType.hero)
    }
}

@Composable
private fun Line(text: String, style: TextStyle, color: Color, modifier: Modifier = Modifier) {
    Text(text = text, style = style, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = modifier.padding(horizontal = CasaSpace.small))
}

private fun previewAccount(name: String, baseUrl: String = "https://music.example.com", signedIn: Boolean = true, active: Boolean = false) =
    Account(id = "$baseUrl/$name", baseUrl = baseUrl, username = name.lowercase(), displayName = name, avatarUrl = null, signedIn = signedIn, active = active)

private val previewAccounts = listOf(previewAccount("Demo Listener", active = true), previewAccount("Marlo Quist"))

@Composable
private fun AccountPickerPreview(ui: AccountsViewModel.Ui) {
    CasaThemePreview(Themes.dynamic) {
        CasaAmpTheme { AccountPickerScreen(ui, onPick = {}, onAdd = {}, onChooseCertificate = {}) }
    }
}

@Preview(device = "id:tv_1080p")
@Composable
private fun AccountPickerPairPreview() = AccountPickerPreview(AccountsViewModel.Ui(previewAccounts))

@Preview(device = "id:tv_1080p")
@Composable
private fun AccountPickerSeveralServersFailedPreview() = AccountPickerPreview(
    (previewAccounts + previewAccount("Marlo Quist", baseUrl = "https://other.example.com", signedIn = false))
        .let { AccountsViewModel.Ui(it, failure = AccountsViewModel.Failure(it[1].id, SignInError.UNREACHABLE)) },
)

@Preview(device = "id:tv_1080p")
@Composable
private fun AccountPickerClientCertificatePreview() = AccountPickerPreview(
    AccountsViewModel.Ui(previewAccounts, failure = AccountsViewModel.Failure(previewAccounts[1].id, SignInError.CLIENT_CERTIFICATE)),
)

@Preview(device = "id:tv_1080p")
@Composable
private fun AccountPickerManySwitchingPreview() = AccountPickerPreview(
    (1..9).map { previewAccount("Listener $it") }.let { AccountsViewModel.Ui(it, switchingTo = it[1].id) },
)
