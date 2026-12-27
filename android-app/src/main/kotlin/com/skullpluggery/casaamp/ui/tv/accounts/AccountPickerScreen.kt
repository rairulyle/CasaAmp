package com.skullpluggery.casaamp.ui.tv.accounts

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.session.Account
import com.skullpluggery.casaamp.core.session.SignInError
import com.skullpluggery.casaamp.core.theme.Themes
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaThemePreview
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.ui.common.AccountsViewModel
import com.skullpluggery.casaamp.ui.common.Avatar
import com.skullpluggery.casaamp.ui.common.CasaPill
import com.skullpluggery.casaamp.ui.common.CasaSurface
import com.skullpluggery.casaamp.ui.common.LocalWindowLayout
import com.skullpluggery.casaamp.ui.common.rememberConfirming
import com.skullpluggery.casaamp.ui.common.theme.CasaAmpTheme
import com.skullpluggery.casaamp.ui.common.theme.CasaFocus
import com.skullpluggery.casaamp.ui.common.theme.InitialFocusEffect
import com.skullpluggery.casaamp.ui.common.theme.tryRequestFocus
import com.skullpluggery.casaamp.ui.tv.connect.message

private val avatarSize = 128.dp
private val accountWidth = 176.dp
private val messageHeight = 44.dp
private val addIconSize = 48.dp

/* `Account.baseUrl` is always a scheme and an authority. */
private val Account.host get() = baseUrl.substringAfter("://")

@Composable
fun AccountPickerScreen(ui: AccountsViewModel.Ui, onPick: (String) -> Unit, onRemove: (String) -> Unit, onAdd: () -> Unit) {
    var rested by remember { mutableStateOf(ui.switchingTo ?: ui.failure?.accountId) }
    val target = with(ui.accounts) { firstOrNull { it.id == rested } ?: firstOrNull { it.active } ?: firstOrNull() }
    val avatars = remember { mutableMapOf<String, FocusRequester>() }
    val removeFocus = remember { FocusRequester() }
    val severalServers = ui.accounts.distinctBy { it.baseUrl }.size > 1

    /* The button would otherwise keep focus and offer to remove the account the picker rests on next. */
    var removed by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(ui.accounts) {
        if (removed == null || ui.accounts.any { it.id == removed }) return@LaunchedEffect
        removed = null
        target?.let { avatars[it.id]?.tryRequestFocus() }
    }
    InitialFocusEffect { target?.let { avatars[it.id]?.tryRequestFocus() } }

    val layout = LocalWindowLayout.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(CasaTheme.colors.background)
            .padding(top = layout.edges.top, bottom = layout.edges.bottom)
            .then(if (layout.television) Modifier else Modifier.verticalScroll(rememberScrollState())),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(text = stringResource(R.string.accounts_title), style = CasaType.hero, color = CasaTheme.colors.text, textAlign = TextAlign.Center.takeIf { layout.compact }, modifier = Modifier.padding(bottom = CasaSpace.medium))
        // The padding is inside the scroll, which clips: it is the room a focused avatar grows into.
        Row(modifier = Modifier.horizontalScroll(rememberScrollState()).padding(start = layout.edges.start, end = layout.edges.end, top = CasaSpace.large, bottom = CasaSpace.large)) {
            ui.accounts.forEach { account ->
                AccountItem(
                    account = account,
                    switching = account.id == ui.switchingTo,
                    showHost = severalServers,
                    onClick = { onPick(account.id) },
                    onHold = { rested = account.id },
                    modifier = Modifier
                        .focusRequester(avatars.getOrPut(account.id) { FocusRequester() })
                        .focusProperties { down = removeFocus }
                        .onFocusChanged { if (it.isFocused) rested = account.id },
                )
            }
            AddItem(onClick = onAdd, modifier = Modifier.focusProperties { down = removeFocus })
        }
        Box(
            modifier = Modifier.fillMaxWidth().heightIn(min = messageHeight).semantics { liveRegion = LiveRegionMode.Polite },
            contentAlignment = Alignment.TopCenter,
        ) {
            ui.failure?.let { failure ->
                Text(text = failureText(failure, ui.accounts), style = CasaType.caption, color = CasaTheme.colors.error, textAlign = TextAlign.Center)
            }
        }
        if (target != null) {
            RemovePill(
                account = target,
                removing = target.id == ui.removing,
                onRemove = {
                    removed = target.id
                    onRemove(target.id)
                },
                modifier = Modifier
                    .focusRequester(removeFocus)
                    .focusProperties { up = avatars[target.id] ?: FocusRequester.Default },
            )
        }
    }
}

@Composable
private fun failureText(failure: AccountsViewModel.Failure, accounts: List<Account>): String {
    val rejected = accounts.firstOrNull { it.id == failure.accountId && !it.signedIn }
    return if (rejected != null) {
        stringResource(R.string.accounts_sign_in_again, rejected.name)
    } else {
        stringResource(failure.error.message() ?: R.string.accounts_busy)
    }
}

/* Stands after the accounts, as another one to choose. */
@Composable
private fun AddItem(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val label = stringResource(R.string.accounts_add)
    CirclePick(label = label, description = label, onClick = onClick, modifier = modifier) {
        Icon(imageVector = Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(addIconSize).align(Alignment.Center))
    }
}

@Composable
private fun CirclePick(
    label: String,
    description: String,
    onClick: () -> Unit,
    onHold: (() -> Unit)? = null,
    modifier: Modifier,
    below: @Composable () -> Unit = {},
    content: @Composable BoxScope.() -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    Column(modifier = Modifier.width(accountWidth), horizontalAlignment = Alignment.CenterHorizontally) {
        CasaSurface(
            onClick = onClick,
            onHold = onHold,
            modifier = modifier
                .onFocusChanged { focused = it.isFocused }
                .size(avatarSize)
                .semantics { contentDescription = description },
            shape = ClickableSurfaceDefaults.shape(CircleShape),
            colors = CasaFocus.colors(),
            border = CasaFocus.border(CircleShape, aroundPicture = true),
            scale = CasaFocus.avatarScale,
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
private fun AccountItem(account: Account, switching: Boolean, showHost: Boolean, onClick: () -> Unit, onHold: () -> Unit, modifier: Modifier = Modifier) {
    val status = when {
        switching -> stringResource(R.string.connect_signing_in)
        !account.signedIn -> stringResource(R.string.accounts_signed_out)
        else -> ""
    }
    CirclePick(
        label = account.name,
        description = listOfNotNull(account.name, account.host.takeIf { showHost }, status.ifEmpty { null }).joinToString(", "),
        onClick = onClick,
        onHold = onHold,
        modifier = modifier,
        below = {
            if (showHost) Line(text = account.host, style = CasaType.caption, color = CasaTheme.colors.textSecondary)
            // Always there, so the screen does not move when a status comes or goes.
            Line(text = status, style = CasaType.caption, color = CasaTheme.colors.textSecondary)
        },
    ) {
        Avatar(account = account, initialStyle = CasaType.hero)
    }
}

@Composable
private fun Line(text: String, style: TextStyle, color: Color, modifier: Modifier = Modifier) {
    Text(text = text, style = style, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = modifier.padding(horizontal = CasaSpace.small))
}

/* Removing signs the account out of its server, so the first press only asks, as Sign out does. */
@Composable
private fun RemovePill(account: Account, removing: Boolean, onRemove: () -> Unit, modifier: Modifier = Modifier) {
    var confirming by rememberConfirming(account.id)
    BackHandler(enabled = confirming) { confirming = false }
    CasaPill(
        text = stringResource(
            when {
                removing -> R.string.accounts_removing
                confirming -> R.string.accounts_remove_confirm
                else -> R.string.accounts_remove
            },
            account.name,
        ),
        textColor = if (confirming && !removing) CasaTheme.colors.error else null,
        onClick = {
            if (confirming) onRemove()
            confirming = !confirming
        },
        modifier = modifier.onFocusChanged { if (!it.hasFocus) confirming = false },
    )
}

private fun previewAccount(name: String, baseUrl: String = "https://music.example.com", signedIn: Boolean = true, active: Boolean = false) =
    Account(id = "$baseUrl/$name", baseUrl = baseUrl, username = name.lowercase(), displayName = name, avatarUrl = null, signedIn = signedIn, active = active)

private val previewAccounts = listOf(previewAccount("Demo Listener", active = true), previewAccount("Marlo Quist"))

@Composable
private fun AccountPickerPreview(ui: AccountsViewModel.Ui) {
    CasaThemePreview(Themes.dynamic) {
        CasaAmpTheme { AccountPickerScreen(ui, onPick = {}, onRemove = {}, onAdd = {}) }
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
private fun AccountPickerManySwitchingPreview() = AccountPickerPreview(
    (1..9).map { previewAccount("Listener $it") }.let { AccountsViewModel.Ui(it, switchingTo = it[1].id) },
)
