package com.skullpluggery.casaamp.ui.tv.connect

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.session.SignInError
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.ui.common.TextLink
import com.skullpluggery.casaamp.ui.tv.frame.LocalNetworkFixer

@StringRes
internal fun SignInError.message(canChooseCertificate: Boolean): Int? = when (this) {
    SignInError.INVALID_ADDRESS -> R.string.error_invalid_address
    SignInError.UNREACHABLE -> R.string.error_unreachable
    SignInError.CLIENT_CERTIFICATE -> certificateMessage(canChooseCertificate)
    SignInError.LOCAL_NETWORK -> R.string.error_local_network
    SignInError.CERTIFICATE_UNTRUSTED -> R.string.error_certificate_untrusted
    SignInError.SERVER_TOO_OLD -> R.string.error_server_too_old
    SignInError.WRONG_CREDENTIALS -> R.string.error_wrong_credentials
    SignInError.TOKEN_REJECTED -> R.string.error_token_rejected
    SignInError.FAILED -> R.string.error_sign_in_failed
    SignInError.BUSY -> null
}

/* Where the device has no certificate chooser, installing one is all that can be named. */
@StringRes
internal fun certificateMessage(canChoose: Boolean): Int =
    if (canChoose) R.string.error_client_certificate else R.string.error_client_certificate_install

internal fun SignInError.isAboutAddress(): Boolean = when (this) {
    SignInError.INVALID_ADDRESS, SignInError.UNREACHABLE, SignInError.CERTIFICATE_UNTRUSTED, SignInError.SERVER_TOO_OLD -> true
    SignInError.CLIENT_CERTIFICATE, SignInError.LOCAL_NETWORK, SignInError.WRONG_CREDENTIALS, SignInError.TOKEN_REJECTED, SignInError.FAILED, SignInError.BUSY -> false
}

/* Where the sign-in goes, by its address, as a server chooses its own name; and the way back to choose another. */
@Composable
internal fun ServerLink(address: String, onServer: () -> Unit, modifier: Modifier = Modifier) =
    TextLink(text = address, style = CasaType.caption, onClick = onServer, modifier = modifier.staysAs("server"))

@Composable
internal fun LocalNetworkButton(modifier: Modifier = Modifier) = FormButton(text = stringResource(R.string.local_network_allow), onClick = LocalNetworkFixer.current, modifier = modifier)
