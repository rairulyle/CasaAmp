package com.skullpluggery.casaamp.ui.tv.connect

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.BasicSecureTextField
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldDecorator
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.session.SignInError
import com.skullpluggery.casaamp.ui.common.ConnectViewModel
import com.skullpluggery.casaamp.ui.common.theme.CasaAmpTheme
import com.skullpluggery.casaamp.ui.common.theme.CasaColors
import com.skullpluggery.casaamp.ui.common.theme.CasaFocus
import com.skullpluggery.casaamp.ui.common.theme.CasaSpace
import com.skullpluggery.casaamp.ui.common.theme.CasaType
import com.skullpluggery.casaamp.ui.common.theme.InitialFocusEffect
import com.skullpluggery.casaamp.ui.common.theme.focusRing
import kotlinx.coroutines.launch

private val formMaxWidth = 560.dp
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

    InitialFocusEffect {
        listOf(address to addressFocus, username to usernameFocus, password to passwordFocus)
            .firstOrNull { (state, _) -> state.text.isEmpty() }
            ?.second
            ?.requestFocus()
            ?: button.requestFocus()
    }
    LaunchedEffect(ui.error) {
        if (ui.error != null) passwordFocus.requestFocus()
    }

    Box(modifier = Modifier.fillMaxSize().background(CasaColors.background), contentAlignment = Alignment.Center) {
        Column(
            modifier = Modifier.widthIn(max = formMaxWidth).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(CasaSpace.large),
        ) {
            Text(text = stringResource(R.string.connect_title), style = CasaType.screenTitle, color = CasaColors.text)
            Field(
                state = address,
                label = R.string.connect_address,
                placeholder = R.string.connect_address_hint,
                keyboardType = KeyboardType.Uri,
                focusRequester = addressFocus,
            )
            Field(state = username, label = R.string.connect_username, focusRequester = usernameFocus)
            Column {
                Field(
                    state = password,
                    label = R.string.connect_password,
                    keyboardType = KeyboardType.Password,
                    onDone = onSignIn,
                    focusRequester = passwordFocus,
                )
                Box(modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
                    ui.error?.message()?.let {
                        Text(
                            text = stringResource(it),
                            style = CasaType.body,
                            color = CasaColors.error,
                            modifier = Modifier.padding(top = CasaSpace.large),
                        )
                    }
                }
            }
            Surface(
                onClick = onSignIn,
                modifier = Modifier.focusRequester(button),
                shape = ClickableSurfaceDefaults.shape(CasaSpace.pillShape),
                colors = CasaFocus.colors(),
                border = CasaFocus.border(CasaSpace.pillShape),
                scale = CasaFocus.scale,
            ) {
                Text(
                    text = stringResource(if (ui.signingIn) R.string.connect_signing_in else R.string.connect_sign_in),
                    style = CasaType.body,
                    modifier = Modifier.padding(horizontal = CasaSpace.large, vertical = CasaSpace.control),
                )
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
    val interactions = remember { MutableInteractionSource() }
    val focused by interactions.collectIsFocusedAsState()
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
        .focusRing(CasaSpace.cardShape, CasaFocus.FOCUSED_SCALE_WIDE)
        .background(if (focused) CasaColors.glassFocused else CasaColors.glass, CasaSpace.cardShape)
    val placeholderText = placeholder?.let { stringResource(it) }
    val decorator = TextFieldDecorator { innerTextField ->
        Box(modifier = Modifier.padding(horizontal = CasaSpace.large, vertical = CasaSpace.control)) {
            if (placeholderText != null && state.text.isEmpty()) {
                Text(text = placeholderText, style = CasaType.rowTitle, color = CasaColors.textTertiary)
            }
            innerTextField()
        }
    }
    val textStyle = CasaType.rowTitle.copy(color = CasaColors.text)
    val cursor = SolidColor(CasaColors.text)
    Column(verticalArrangement = Arrangement.spacedBy(CasaSpace.small)) {
        Text(text = stringResource(label), style = CasaType.caption, color = CasaColors.textSecondary)
        if (keyboardType == KeyboardType.Password) {
            BasicSecureTextField(
                state = state,
                modifier = modifier,
                textStyle = textStyle,
                keyboardOptions = keyboardOptions,
                onKeyboardAction = onKeyboardAction,
                interactionSource = interactions,
                cursorBrush = cursor,
                decorator = decorator,
            )
        } else {
            BasicTextField(
                state = state,
                modifier = modifier,
                textStyle = textStyle,
                keyboardOptions = keyboardOptions,
                onKeyboardAction = onKeyboardAction,
                lineLimits = TextFieldLineLimits.SingleLine,
                interactionSource = interactions,
                cursorBrush = cursor,
                decorator = decorator,
            )
        }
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
        ConnectScreen(
            address = TextFieldState(address),
            username = TextFieldState(username),
            password = TextFieldState(password),
            ui = ui,
            onSignIn = {},
        )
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
