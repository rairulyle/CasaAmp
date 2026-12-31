package com.skullpluggery.casaamp.ui.tv.connect

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.snap
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.session.SignInError
import com.skullpluggery.casaamp.theme.CasaMotion
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.LocalEffects
import com.skullpluggery.casaamp.ui.common.CasaTextField
import com.skullpluggery.casaamp.ui.common.ConnectViewModel
import com.skullpluggery.casaamp.ui.common.LocalLeaves
import com.skullpluggery.casaamp.ui.common.LocalWindowLayout
import com.skullpluggery.casaamp.ui.common.byTouch
import com.skullpluggery.casaamp.ui.common.theme.tryRequestFocus
import com.skullpluggery.casaamp.ui.tv.nav.PageChange
import com.skullpluggery.casaamp.ui.tv.nav.PageWay
import com.skullpluggery.casaamp.ui.tv.nav.transform

/** A username and a password, with the server's other ways to sign in on this device. One that is
 *  under way has the screen to itself. */
@Composable
internal fun PasswordSignIn(
    address: String,
    username: TextFieldState,
    password: TextFieldState,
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
    val waysFocus = remember { FocusRequester() }
    val signInFocus = remember { FocusRequester() }
    val serverFocus = remember { FocusRequester() }
    val motion = LocalEffects.current.motion
    /* A finger that corrects a field presses it; the focus would open the keyboard over what went wrong. */
    val touch = byTouch()
    val underWay = ways.shown != WaysShown.CHOICE
    val typed = !underWay && ways.offer.password
    val focusFirst: () -> Unit = {
        listOfNotNull(
            usernameFocus.takeIf { typed && username.text.isEmpty() },
            passwordFocus.takeIf { typed },
            waysFocus.takeIf { ways.hasButton },
            serverFocus,
        ).focusFirst()
    }
    PageFocusEffect(focusFirst)
    LaunchedEffect(ui.error) {
        /* Known while the user is still typing, and what it asks for stands under Sign in, or is explained over the screen: the focus stays where it is. */
        val error = ui.error?.takeUnless { it == SignInError.CLIENT_CERTIFICATE || it == SignInError.LOCAL_NETWORK } ?: return@LaunchedEffect
        if (!touch) (if (error.isAboutAddress()) serverFocus else passwordFocus).tryRequestFocus()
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
                    if (shown) {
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
                }
            }
        }
        FlowRow(
            modifier = Modifier.fillMaxWidth().padding(top = CasaSpace.medium),
            maxItemsInEachRow = if (beside) 2 else 1,
            horizontalArrangement = Arrangement.spacedBy(CasaSpace.medium),
            verticalArrangement = Arrangement.spacedBy(CasaSpace.medium),
        ) {
            if (typed) {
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
        Problem(ui.error, onChooseCertificate, leave = { (if (typed) signInFocus else waysFocus).tryRequestFocus() })
        if (!underWay) {
            Column(modifier = Modifier.padding(top = CasaSpace.medium, bottom = CasaSpace.small)) { SignInSafety(address, pageShown = false) }
            FlowRow(maxItemsInEachRow = if (beside) 2 else 1, horizontalArrangement = Arrangement.Center, modifier = Modifier.fillMaxWidth()) {
                if (onOtherDevice != null) FormButton(text = stringResource(R.string.other_device_title), onClick = onOtherDevice, quiet = true)
            }
        }
    }
}

private fun AnimatedContentTransitionScope<Boolean>.fieldsChange(motion: Boolean): ContentTransform =
    PageChange.Fade.transform(PageWay.Forward) using SizeTransform(clip = false) { _, _ -> if (motion) CasaMotion.rowMakesRoom else snap() }
