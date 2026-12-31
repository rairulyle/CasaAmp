package com.skullpluggery.casaamp.ui.tv.connect

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.signin.DeviceSignIn
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.ui.common.ConnectViewModel
import com.skullpluggery.casaamp.ui.common.EntryOrWidth
import com.skullpluggery.casaamp.ui.common.EntryReportLine
import com.skullpluggery.casaamp.ui.common.LoadingRing
import com.skullpluggery.casaamp.ui.common.LocalWindowLayout
import com.skullpluggery.casaamp.ui.common.QrCode
import com.skullpluggery.casaamp.ui.common.theme.tryRequestFocus
import com.skullpluggery.casaamp.ui.tv.nav.PageChange
import com.skullpluggery.casaamp.ui.tv.nav.PageWay
import com.skullpluggery.casaamp.ui.tv.nav.transform

/** Two halves with a rule between them: the code to scan, and an address with a code to type. In one column the first stands over
 *  the second. */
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

    val toScan = @Composable {
        ToScan(state, codeFocus) {
            /* The button goes with the code that has expired, and the focus with it. */
            leaveCode()
            onNewCode()
        }
    }
    val password = @Composable {
        if (onPassword != null) Box(modifier = Modifier.padding(top = CasaSpace.large)) {
            FormButton(text = stringResource(R.string.sign_in_by_password), onClick = onPassword, modifier = Modifier.focusRequester(passwordFocus))
        }
    }
    EntryFrame(title = stringResource(R.string.other_device_title), width = if (layout.entryHalves) layout.entryHalvesWidth else entryWidth) {
        Column(
            modifier = Modifier.onFocusChanged { inUse = it.hasFocus }.padding(bottom = if (layout.entryBeside) EntryReportLine else 0.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            ServerLink(address, onServer, Modifier.focusRequester(serverFocus))
            if (layout.entryHalves) {
                Row(modifier = Modifier.padding(top = CasaSpace.medium), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        ToType(state)
                        if (layout.entryBeside) password()
                    }
                    Column(modifier = Modifier.size(EntryOrWidth, layout.codeSize), horizontalAlignment = Alignment.CenterHorizontally) {
                        val line = Modifier.weight(1f).width(CasaSpace.hairline)
                        Rule(line)
                        Or(state, Modifier.padding(vertical = CasaSpace.small))
                        Rule(line)
                    }
                    Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) { toScan() }
                }
            } else {
                Box(modifier = Modifier.padding(top = CasaSpace.medium)) { toScan() }
                Row(modifier = Modifier.padding(vertical = CasaSpace.medium), verticalAlignment = Alignment.CenterVertically) {
                    val line = Modifier.weight(1f).height(CasaSpace.hairline)
                    Rule(line)
                    Or(state, Modifier.padding(horizontal = CasaSpace.medium))
                    Rule(line)
                }
                ToType(state)
            }
            Problem(ui.error, onChooseCertificate = null, leave = leaveCode)
            if (!layout.entryBeside) password()
        }
    }
}

@Composable
private fun Rule(modifier: Modifier) = Box(modifier = modifier.background(CasaTheme.colors.outline))

@Composable
private fun Or(state: DeviceSignIn.State, modifier: Modifier) =
    Text(text = stringResource(R.string.other_device_or), style = CasaType.caption, color = CasaTheme.colors.textSecondary, modifier = modifier.shownIf(state is DeviceSignIn.State.Waiting))

@Composable
private fun Instruction(text: String, modifier: Modifier = Modifier) =
    Text(text = text, style = CasaType.body, color = CasaTheme.colors.textSecondary, textAlign = TextAlign.Center, modifier = modifier)

/* It keeps its room, so nothing around it moves. */
private fun Modifier.shownIf(shown: Boolean): Modifier = if (shown) this else alpha(0f).clearAndSetSemantics {}

@Composable
private fun CodeChange(state: DeviceSignIn.State, modifier: Modifier = Modifier, content: @Composable (DeviceSignIn.State) -> Unit) = AnimatedContent(
    targetState = state,
    modifier = modifier,
    transitionSpec = { PageChange.Fade.transform(PageWay.Forward) using null },
    contentAlignment = Alignment.Center,
    contentKey = { (it as? DeviceSignIn.State.Waiting)?.url ?: it::class },
    label = "code",
) { shown -> Box(contentAlignment = Alignment.Center) { content(shown) } }

@Composable
private fun ToScan(state: DeviceSignIn.State, focus: FocusRequester, onNewCode: () -> Unit) = Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(CasaSpace.control)) {
    Instruction(stringResource(R.string.other_device_scan), Modifier.shownIf(state is DeviceSignIn.State.Waiting))
    CodeChange(state, Modifier.size(LocalWindowLayout.current.codeSize)) { shown ->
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
            DeviceSignIn.State.Expired -> Box(
                modifier = Modifier.fillMaxSize().background(CasaTheme.colors.surface, CasaTheme.shapes.card).border(CasaSpace.hairline, CasaTheme.colors.outline, CasaTheme.shapes.card),
                contentAlignment = Alignment.Center,
            ) {
                FormButton(text = stringResource(R.string.other_device_new_code), onClick = onNewCode, modifier = Modifier.focusRequester(focus))
            }
        }
    }
}

@Composable
private fun ToType(state: DeviceSignIn.State) = CodeChange(state) { shown ->
    val waiting = shown as? DeviceSignIn.State.Waiting
    Column(modifier = Modifier.shownIf(waiting != null), horizontalAlignment = Alignment.CenterHorizontally) {
        Instruction(stringResource(R.string.other_device_open))
        ToRead(waiting?.address.orEmpty(), CasaType.screenTitle)
        Instruction(stringResource(R.string.other_device_enter), Modifier.padding(top = CasaSpace.medium))
        ToRead(readableCode(waiting?.code.orEmpty()), CasaType.hero.copy(letterSpacing = codeSpacing))
    }
    if (shown == DeviceSignIn.State.Expired) {
        Text(
            text = stringResource(R.string.other_device_expired),
            style = CasaType.rowTitle,
            color = CasaTheme.colors.text,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
    }
}

private val codeSpacing = 4.sp
private val leastToRead = 14.sp

/* As large as its line lets it be, but always whole: a part of an address or of a code is of no use. */
@Composable
private fun ToRead(text: String, style: TextStyle) = Box(modifier = Modifier.height(with(LocalDensity.current) { style.lineHeight.toDp() }), contentAlignment = Alignment.Center) {
    BasicText(
        text = text,
        style = style.copy(color = CasaTheme.colors.text),
        maxLines = 1,
        softWrap = false,
        autoSize = TextAutoSize.StepBased(minFontSize = leastToRead, maxFontSize = style.fontSize, stepSize = 1.sp),
    )
}
