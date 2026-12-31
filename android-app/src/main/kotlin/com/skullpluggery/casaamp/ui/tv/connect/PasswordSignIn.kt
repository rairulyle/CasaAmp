package com.skullpluggery.casaamp.ui.tv.connect

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.snap
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.session.SignInError
import com.skullpluggery.casaamp.theme.CasaMotion
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.theme.LocalEffects
import com.skullpluggery.casaamp.ui.common.CasaTextField
import com.skullpluggery.casaamp.ui.common.ConnectViewModel
import com.skullpluggery.casaamp.ui.common.LocalLeaves
import com.skullpluggery.casaamp.ui.common.LocalWindowLayout
import com.skullpluggery.casaamp.ui.common.TextLink
import com.skullpluggery.casaamp.ui.common.byTouch
import com.skullpluggery.casaamp.ui.common.theme.tryRequestFocus
import com.skullpluggery.casaamp.ui.tv.nav.PageChange
import com.skullpluggery.casaamp.ui.tv.nav.PageWay
import com.skullpluggery.casaamp.ui.tv.nav.transform

/** A username and a password, or an access token instead, with the server's other ways to sign in on this device. One that is
 *  under way has the screen to itself. */
@Composable
internal fun PasswordSignIn(
    address: String,
    username: TextFieldState,
    password: TextFieldState,
    accessToken: TextFieldState,
    byToken: Boolean,
    onByToken: (Boolean) -> Unit,
    ui: ConnectViewModel.UiState,
    ways: ConnectViewModel.WaysUi,
    waysActions: OtherWaysActions,
    onSignIn: () -> Unit,
    onServer: () -> Unit,
    onOtherDevice: (() -> Unit)?,
    onChooseCertificate: (() -> Unit)?,
) {
    val usernameFocus = remember { FocusRequester() }
    val passwordFocus = remember { FocusRequester() }
    val tokenFocus = remember { FocusRequester() }
    val waysFocus = remember { FocusRequester() }
    val signInFocus = remember { FocusRequester() }
    val serverFocus = remember { FocusRequester() }
    val motion = LocalEffects.current.motion
    /* A finger that corrects a field presses it; the focus would open the keyboard over what went wrong. */
    val touch = byTouch()
    val underWay = ways.shown != WaysShown.CHOICE
    val typed = when {
        underWay -> null
        byToken -> Typed.TOKEN
        ways.offer.password -> Typed.PASSWORD
        else -> null
    }
    val secretFocus = if (byToken) tokenFocus else passwordFocus
    val focusFirst: () -> Unit = {
        listOfNotNull(
            usernameFocus.takeIf { typed == Typed.PASSWORD && username.text.isEmpty() },
            secretFocus.takeIf { typed != null },
            waysFocus.takeIf { ways.hasButton },
            serverFocus,
        ).focusFirst()
    }
    key(byToken) { PageFocusEffect(focusFirst) }
    LaunchedEffect(ui.error) {
        /* Known while the user is still typing, and what it asks for stands under Sign in, or is explained over the screen: the focus stays where it is. */
        val error = ui.error?.takeUnless { it == SignInError.CLIENT_CERTIFICATE || it == SignInError.LOCAL_NETWORK } ?: return@LaunchedEffect
        if (!touch) (if (error.isAboutAddress()) serverFocus else secretFocus).tryRequestFocus()
    }

    val beside = LocalWindowLayout.current.entryBeside
    EntryFrame(title = stringResource(R.string.connect_sign_in), width = if (beside) entryWidthBeside else entryWidth) {
        ServerLink(address, onServer, Modifier.focusRequester(serverFocus))
        AnimatedContent(
            targetState = typed,
            modifier = Modifier.padding(top = CasaSpace.control),
            transitionSpec = { fieldsChange(motion) },
            label = "fields",
        ) { shown ->
            CompositionLocalProvider(LocalLeaves provides (shown != typed || LocalLeaves.current)) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    maxItemsInEachRow = if (beside) 2 else 1,
                    horizontalArrangement = Arrangement.spacedBy(CasaSpace.medium),
                    verticalArrangement = Arrangement.spacedBy(CasaSpace.medium),
                ) {
                    when (shown) {
                        Typed.PASSWORD -> {
                            CasaTextField(state = username, focusRequester = usernameFocus, modifier = Modifier.weight(1f).clearOfKeyboard(), label = stringResource(R.string.connect_username))
                            CasaTextField(
                                state = password,
                                focusRequester = passwordFocus,
                                modifier = Modifier.weight(1f).clearOfKeyboard(),
                                label = stringResource(R.string.connect_password),
                                keyboardType = KeyboardType.Password,
                                onImeAction = onSignIn,
                            )
                        }
                        Typed.TOKEN -> TokenField(accessToken, tokenFocus, onSignIn)
                        null -> Unit
                    }
                }
            }
        }
        FlowRow(
            modifier = Modifier.fillMaxWidth().padding(top = CasaSpace.medium),
            maxItemsInEachRow = if (beside) 2 else 1,
            horizontalArrangement = Arrangement.spacedBy(CasaSpace.medium),
            verticalArrangement = Arrangement.spacedBy(CasaSpace.medium),
        ) {
            if (typed != null) {
                FormButton(
                    text = stringResource(if (ui.signingIn) R.string.connect_signing_in else R.string.connect_sign_in),
                    onClick = sending(onSignIn),
                    modifier = Modifier.weight(1f).focusRequester(signInFocus),
                    wide = true,
                )
            } else if (ui.signingIn) {
                Said(stringResource(R.string.connect_signing_in))
            }
            if (!ways.isEmpty) OtherWays(ways, ui.signingIn, waysActions, waysFocus, Modifier.weight(1f))
        }
        Problem(ui.error, onChooseCertificate, leave = { (if (typed != null) signInFocus else waysFocus).tryRequestFocus() })
        if (!underWay) {
            Column(modifier = Modifier.padding(top = CasaSpace.medium, bottom = CasaSpace.small)) { SignInSafety(address, pageShown = false) }
            FlowRow(maxItemsInEachRow = if (beside) 2 else 1, horizontalArrangement = Arrangement.Center, modifier = Modifier.fillMaxWidth()) {
                if (!byToken || ways.offer.password) FormButton(
                    text = stringResource(if (byToken) R.string.connect_use_password else R.string.connect_use_token),
                    onClick = { onByToken(!byToken) },
                    quiet = true,
                )
                if (onOtherDevice != null) FormButton(text = stringResource(R.string.other_device_title), onClick = onOtherDevice, quiet = true)
            }
        }
    }
}

private enum class Typed { PASSWORD, TOKEN }

/* Behind dots like a password, but far too long to type blindly. */
@Composable
private fun TokenField(token: TextFieldState, focus: FocusRequester, onSignIn: () -> Unit) {
    var revealed by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(CasaSpace.small)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(text = stringResource(R.string.connect_token), style = CasaType.caption, color = CasaTheme.colors.textSecondary, modifier = Modifier.weight(1f))
            TextLink(text = stringResource(if (revealed) R.string.connect_token_hide else R.string.connect_token_show), style = CasaType.caption, onClick = { revealed = !revealed })
        }
        CasaTextField(state = token, focusRequester = focus, modifier = Modifier.clearOfKeyboard(), keyboardType = KeyboardType.Password, onImeAction = onSignIn, revealed = revealed)
        Said(stringResource(R.string.connect_token_help))
    }
}

private fun AnimatedContentTransitionScope<Typed?>.fieldsChange(motion: Boolean): ContentTransform =
    PageChange.Fade.transform(PageWay.Forward) using SizeTransform(clip = false) { _, _ -> if (motion) CasaMotion.rowMakesRoom else snap() }
