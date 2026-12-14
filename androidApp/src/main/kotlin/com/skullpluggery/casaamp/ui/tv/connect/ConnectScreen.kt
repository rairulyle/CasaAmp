package com.skullpluggery.casaamp.ui.tv.connect

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextFieldLabelScope
import androidx.compose.material3.Text as M3Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Button
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.session.SignInError
import com.skullpluggery.casaamp.ui.common.ConnectViewModel
import com.skullpluggery.casaamp.ui.common.theme.CasaAmpTheme
import kotlinx.coroutines.launch

private val verticalFocusMoves = mapOf(Key.DirectionDown to FocusDirection.Down, Key.DirectionUp to FocusDirection.Up)
private val openKeyboardKeys = setOf(Key.DirectionCenter, Key.Enter, Key.NumPadEnter)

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
    onSignIn: () -> Unit,
) {
    val addressFocus = remember { FocusRequester() }
    val usernameFocus = remember { FocusRequester() }
    val passwordFocus = remember { FocusRequester() }
    val button = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        listOf(address to addressFocus, username to usernameFocus, password to passwordFocus)
            .firstOrNull { (state, _) -> state.text.isEmpty() }
            ?.second
            ?.requestFocus()
            ?: button.requestFocus()
    }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(text = stringResource(R.string.connect_title), style = MaterialTheme.typography.headlineMedium)
            Field(
                state = address,
                label = R.string.connect_address,
                placeholder = R.string.connect_address_hint,
                keyboardType = KeyboardType.Uri,
                focusRequester = addressFocus,
            )
            Field(state = username, label = R.string.connect_username, focusRequester = usernameFocus)
            Field(
                state = password,
                label = R.string.connect_password,
                keyboardType = KeyboardType.Password,
                onDone = onSignIn,
                focusRequester = passwordFocus,
            )
            ui.error?.message()?.let {
                Text(
                    text = stringResource(it),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
            Button(
                onClick = onSignIn,
                enabled = !ui.signingIn,
                modifier = Modifier.focusRequester(button),
            ) {
                Text(stringResource(if (ui.signingIn) R.string.connect_signing_in else R.string.connect_sign_in))
            }
        }
    }
}

/* The keyboard opens only on OK so that D-pad up and down move between fields without it popping
   up. A state-based text field shows the keyboard only when its input session starts with
   showKeyboardOnFocus, and the software keyboard controller cannot show it, so OK restarts the
   session by turning that option off and back on. After a Compose upgrade, re-check on a TV that
   OK on a focused field opens the keyboard and that moving focus with the D-pad does not. */
@Composable
private fun Field(
    state: TextFieldState,
    @StringRes label: Int,
    focusRequester: FocusRequester,
    @StringRes placeholder: Int? = null,
    keyboardType: KeyboardType = KeyboardType.Text,
    onDone: (() -> Unit)? = null,
) {
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    var typing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val keyboardOptions = KeyboardOptions(
        keyboardType = keyboardType,
        imeAction = if (onDone == null) ImeAction.Next else ImeAction.Done,
        autoCorrectEnabled = false,
        showKeyboardOnFocus = typing,
    )
    val onKeyboardAction = KeyboardActionHandler {
        if (onDone == null) {
            focusManager.moveFocus(FocusDirection.Down)
        } else {
            keyboard?.hide()
            onDone()
        }
    }
    val modifier = Modifier.fillMaxWidth().focusRequester(focusRequester).onFocusChanged {
        if (!it.isFocused) typing = false
    }.onPreviewKeyEvent { event ->
        val direction = verticalFocusMoves[event.key]
        when {
            event.type != KeyEventType.KeyDown -> false
            direction != null -> focusManager.moveFocus(direction)
            event.key in openKeyboardKeys -> true.also {
                scope.launch {
                    typing = false
                    withFrameNanos {}
                    typing = true
                }
            }
            else -> false
        }
    }
    val labelText: @Composable TextFieldLabelScope.() -> Unit = { M3Text(stringResource(label)) }
    val placeholderText: (@Composable () -> Unit)? = placeholder?.let { { M3Text(stringResource(it)) } }
    if (keyboardType == KeyboardType.Password) {
        OutlinedSecureTextField(
            state = state,
            modifier = modifier,
            label = labelText,
            keyboardOptions = keyboardOptions,
            onKeyboardAction = onKeyboardAction,
        )
    } else {
        OutlinedTextField(
            state = state,
            modifier = modifier,
            label = labelText,
            placeholder = placeholderText,
            keyboardOptions = keyboardOptions,
            onKeyboardAction = onKeyboardAction,
            lineLimits = TextFieldLineLimits.SingleLine,
        )
    }
}

@Composable
private fun ConnectPreview(
    ui: ConnectViewModel.UiState,
    address: String = "",
    username: String = "",
    password: String = "",
) {
    CasaAmpTheme {
        Surface(modifier = Modifier.fillMaxSize()) {
            ConnectScreen(
                address = TextFieldState(address),
                username = TextFieldState(username),
                password = TextFieldState(password),
                ui = ui,
                onSignIn = {},
            )
        }
    }
}

@Preview(device = "id:tv_1080p")
@Composable
private fun ConnectEmptyPreview() = ConnectPreview(ConnectViewModel.UiState())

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
