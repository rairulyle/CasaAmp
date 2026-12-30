package com.skullpluggery.casaamp.ui.tv.connect

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Key
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.session.ApprovalSignIn
import com.skullpluggery.casaamp.core.session.BrowserMethod
import com.skullpluggery.casaamp.core.session.BrowserSignIn
import com.skullpluggery.casaamp.core.session.SignInStop
import com.skullpluggery.casaamp.theme.BrandIcons
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.ui.common.ConnectViewModel
import com.skullpluggery.casaamp.ui.common.QrCode
import com.skullpluggery.casaamp.ui.common.theme.tryRequestFocus

class OtherWaysActions(
    val signInWith: (BrowserMethod) -> Unit,
    val askForApproval: () -> Unit,
    val cancel: () -> Unit,
)

internal enum class WaysShown { CHOICE, BROWSER, APPROVAL }

internal val ConnectViewModel.WaysUi.shown: WaysShown
    get() = when {
        browser is BrowserSignIn.State.Starting || browser is BrowserSignIn.State.Waiting -> WaysShown.BROWSER
        approval is ApprovalSignIn.State.Starting || approval is ApprovalSignIn.State.Waiting -> WaysShown.APPROVAL
        else -> WaysShown.CHOICE
    }

internal val ConnectViewModel.WaysUi.hasButton: Boolean
    get() = shown != WaysShown.CHOICE || offer.inBrowser.isNotEmpty() || offer.approval

internal val ConnectViewModel.WaysUi.isEmpty: Boolean
    get() = !hasButton && stopped == null && !noWay

/* The server names an icon only from schema 142, and one of its web app's own set. */
private val BrowserMethod.mark: ImageVector get() = if (isHomeAssistant) BrandIcons.HomeAssistant else Icons.Rounded.Key

@StringRes
internal fun SignInStop.message(): Int = when (this) {
    SignInStop.REFUSED -> R.string.sign_in_refused
    SignInStop.EXPIRED -> R.string.sign_in_expired
    SignInStop.FAILED -> R.string.error_sign_in_failed
}

/* In two halves, as it is easier to read and to type; the server takes it with or without the dash. */
internal fun readableCode(code: String): String = if (code.length == 8) code.chunked(4).joinToString("-") else code

internal fun clockOf(seconds: Int): String = "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}"

/** The ways to sign in that need no password typed here: one button each, and in their place the one that is under way. */
@Composable
fun OtherWays(ways: ConnectViewModel.WaysUi, signingIn: Boolean, actions: OtherWaysActions, firstFocus: FocusRequester) {
    val shown = ways.shown
    var pressed by remember { mutableStateOf(false) }
    /* The button that was pressed gives way to another one, which then has the focus. */
    LaunchedEffect(shown) { if (pressed) firstFocus.tryRequestFocus() }
    val first = Modifier.focusRequester(firstFocus)
    val cancel: @Composable () -> Unit = { FormButton(text = stringResource(R.string.sign_in_cancel), onClick = actions.cancel, modifier = first) }
    /* It is taller than the button it takes the place of, which may stand at the window's lower edge. */
    val intoView = remember { BringIntoViewRequester() }
    val asked = ways.approval is ApprovalSignIn.State.Waiting
    LaunchedEffect(asked) { if (asked) intoView.bringIntoView() }
    Column(modifier = Modifier.bringIntoViewRequester(intoView), verticalArrangement = Arrangement.spacedBy(CasaSpace.control)) {
        when (shown) {
            WaysShown.CHOICE -> {
                val buttons = ways.offer.inBrowser.map { Triple(stringResource(R.string.sign_in_with, it.name), it.mark, { actions.signInWith(it) }) } +
                    listOfNotNull(Triple(stringResource(R.string.approve_elsewhere), null, actions.askForApproval).takeIf { ways.offer.approval })
                buttons.forEachIndexed { index, (label, mark, act) ->
                    FormButton(
                        text = label,
                        onClick = {
                            pressed = true
                            if (!signingIn) act()
                        },
                        modifier = if (index == 0) first else Modifier,
                        mark = mark,
                    )
                }
                val problem = ways.stopped?.message() ?: R.string.sign_in_no_way.takeIf { ways.noWay }
                problem?.let { Said(stringResource(it), isError = true) }
            }
            WaysShown.BROWSER -> {
                Said(stringResource(R.string.sign_in_in_browser))
                if (ways.browserKeepsSignIn) Said(stringResource(R.string.sign_in_browser_keeps))
                cancel()
            }
            WaysShown.APPROVAL -> {
                Text(text = stringResource(R.string.approve_elsewhere), style = CasaType.body, color = CasaTheme.colors.text)
                (ways.approval as? ApprovalSignIn.State.Waiting)?.let { Approval(it) }
                cancel()
            }
        }
    }
}

@Composable
private fun Approval(waiting: ApprovalSignIn.State.Waiting) {
    waiting.link?.let {
        QrCode(text = it, dark = CasaTheme.colors.background, light = CasaTheme.colors.text, modifier = Modifier.size(qrSize).clip(CasaTheme.shapes.card))
    }
    Text(text = readableCode(waiting.userCode), style = CasaType.screenTitle, color = CasaTheme.colors.text)
    Said(stringResource(R.string.approve_elsewhere_help))
    Text(text = stringResource(R.string.approve_elsewhere_left, clockOf(waiting.secondsLeft)), style = CasaType.caption, color = CasaTheme.colors.textSecondary)
}

@Composable
internal fun Said(text: String, isError: Boolean = false) = Text(
    text = text,
    style = CasaType.caption,
    color = if (isError) CasaTheme.colors.error else CasaTheme.colors.textSecondary,
    modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
)
