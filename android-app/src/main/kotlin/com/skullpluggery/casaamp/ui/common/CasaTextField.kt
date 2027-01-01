package com.skullpluggery.casaamp.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicSecureTextField
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldDecorator
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.theme.AppIcon
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.ui.common.theme.CasaFocus
import com.skullpluggery.casaamp.ui.common.theme.focusRing
import kotlinx.coroutines.launch

private val leadingIconSize = 24.dp
internal val focusMoves = mapOf(
    Key.DirectionDown to FocusDirection.Down,
    Key.DirectionUp to FocusDirection.Up,
    Key.DirectionLeft to FocusDirection.Left,
    Key.DirectionRight to FocusDirection.Right,
)
private val openKeyboardKeys = setOf(Key.DirectionCenter, Key.Enter, Key.NumPadEnter)

/* Told whenever a text field gains or loses focus: nothing may take the screen away from someone typing. */
val LocalTextFieldFocus = staticCompositionLocalOf<(Boolean) -> Unit> { {} }

/* The keyboard opens only on OK so that the D-pad moves between controls without it popping up. While
   the keyboard is closed a D-pad key moves focus, and moves the cursor only when there is nowhere to
   go that way; while it is open the keys are the keyboard's. A state-based text field shows the
   keyboard only when its input session starts with showKeyboardOnFocus, and the software keyboard
   controller cannot show it, so OK restarts the session by turning that option off and back on. After a Compose upgrade, re-check on a TV that OK on a
   focused field opens the keyboard and that moving focus with the D-pad does not.
   By touch a field that takes focus opens the keyboard, as touching it does,
   and the action key takes focus from it only with `doneWithAction`: an editor may refuse the text.
   With no onImeAction the keyboard's action key moves focus down; otherwise it closes the keyboard first. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CasaTextField(
    state: TextFieldState,
    focusRequester: FocusRequester,
    modifier: Modifier = Modifier,
    label: String? = null,
    placeholder: String? = null,
    shortPlaceholder: String? = null,
    leadingIcon: AppIcon? = null,
    keyboardType: KeyboardType = KeyboardType.Text,
    onImeAction: (() -> Unit)? = null,
    imeAction: ImeAction = if (onImeAction == null) ImeAction.Next else ImeAction.Done,
    doneWithAction: Boolean = false,
    revealed: Boolean = false,
    textStyle: TextStyle = CasaType.rowTitle,
) {
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    var typing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val interactions = remember { MutableInteractionSource() }
    val focused by interactions.collectIsFocusedAsState()
    val keyboardOpen = WindowInsets.isImeVisible
    val touch = byTouch()
    val keyboardOptions = KeyboardOptions(
        keyboardType = keyboardType,
        imeAction = imeAction,
        autoCorrectEnabled = false,
        showKeyboardOnFocus = typing || touch,
    )
    val onKeyboardAction = KeyboardActionHandler {
        if (onImeAction == null) {
            focusManager.moveFocus(FocusDirection.Down)
        } else {
            keyboard?.hide()
            onImeAction()
            if (touch && doneWithAction) focusManager.clearFocus()
        }
    }
    val reportFocus = LocalTextFieldFocus.current
    DisposableEffect(reportFocus) { onDispose { reportFocus(false) } }
    val leaves = LocalLeaves.current
    val opens = LocalOpens.current
    val fieldModifier = Modifier.fillMaxWidth().focusRequester(focusRequester).then(if (leaves) Modifier.focusProperties { canFocus = false } else Modifier).onFocusChanged {
        reportFocus(it.isFocused)
        if (!it.isFocused) typing = false
    }.onPreviewKeyEvent { event ->
        val direction = focusMoves[event.key]
        when {
            event.type != KeyEventType.KeyDown -> false
            direction != null -> !keyboardOpen && focusManager.moveFocus(direction.whileOpens(opens))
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
        .focusRing(CasaTheme.shapes.card, CasaFocus.FOCUSED_SCALE_WIDE)
        .background(if (focused) CasaTheme.colors.fillFocused else CasaTheme.colors.fill, CasaTheme.shapes.card)
    val decorator = TextFieldDecorator { innerTextField ->
        Row(
            modifier = Modifier.heightIn(min = FieldButtonSize).padding(horizontal = CasaSpace.large, vertical = CasaSpace.control),
            horizontalArrangement = Arrangement.spacedBy(CasaSpace.control),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (leadingIcon != null) {
                CasaIcon(
                    icon = leadingIcon,
                    contentDescription = null,
                    tint = if (focused) CasaTheme.colors.text else CasaTheme.colors.textSecondary,
                    modifier = Modifier.size(leadingIconSize),
                )
            }
            Box(modifier = Modifier.weight(1f)) {
                if (placeholder != null && state.text.isEmpty()) {
                    Placeholder(placeholder, shortPlaceholder, textStyle)
                }
                innerTextField()
            }
        }
    }
    val typedStyle = textStyle.copy(color = CasaTheme.colors.text)
    val cursor = SolidColor(CasaTheme.colors.text)
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(CasaSpace.small)) {
        if (label != null) Text(text = label, style = CasaType.caption, color = CasaTheme.colors.textSecondary)
        if (keyboardType == KeyboardType.Password) {
            BasicSecureTextField(
                state = state,
                modifier = fieldModifier,
                textStyle = typedStyle,
                keyboardOptions = keyboardOptions,
                onKeyboardAction = onKeyboardAction,
                textObfuscationMode = if (revealed) TextObfuscationMode.Visible else TextObfuscationMode.RevealLastTyped,
                interactionSource = interactions,
                cursorBrush = cursor,
                decorator = decorator,
            )
        } else {
            BasicTextField(
                state = state,
                modifier = fieldModifier,
                textStyle = typedStyle,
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

/* The hint whole, else the short one: cut in the middle of a list it would say something else. */
@Composable
private fun Placeholder(hint: String, short: String?, style: TextStyle) = BoxWithConstraints {
    val measurer = rememberTextMeasurer()
    val room = constraints.maxWidth
    val shown = remember(hint, short, room, measurer, style) { if (short == null || measurer.measure(hint, style, maxLines = 1, softWrap = false).size.width <= room) hint else short }
    Text(text = shown, style = style, color = CasaTheme.colors.textTertiary, maxLines = 1, overflow = TextOverflow.Ellipsis)
}
