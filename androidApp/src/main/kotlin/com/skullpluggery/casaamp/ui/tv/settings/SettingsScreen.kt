package com.skullpluggery.casaamp.ui.tv.settings

import androidx.annotation.StringRes
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.api.ServerInfo
import com.skullpluggery.casaamp.core.model.detailsLine
import com.skullpluggery.casaamp.core.server.ServerAddress
import com.skullpluggery.casaamp.core.server.ServerPickerState
import com.skullpluggery.casaamp.core.session.ChangeAddressError
import com.skullpluggery.casaamp.core.session.SessionState
import com.skullpluggery.casaamp.core.session.baseUrl
import com.skullpluggery.casaamp.core.theme.ThemeSpec
import com.skullpluggery.casaamp.core.theme.Themes
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaThemePreview
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.ui.common.AlignedScrolling
import com.skullpluggery.casaamp.ui.common.ExpandableRowHeight
import com.skullpluggery.casaamp.ui.common.ReportScroll
import com.skullpluggery.casaamp.ui.common.ScrollRoom
import com.skullpluggery.casaamp.ui.common.ServerPicker
import com.skullpluggery.casaamp.ui.common.SettingsViewModel.AddressCheck
import com.skullpluggery.casaamp.ui.common.bottomCut
import com.skullpluggery.casaamp.ui.common.scrollEdges
import com.skullpluggery.casaamp.ui.common.theme.CasaAmpTheme
import com.skullpluggery.casaamp.ui.common.theme.tryRequestFocus

private val rowsMaxWidth = 640.dp

/* A focused 640 dp row grows by about 6 dp on each side (CasaFocus.FOCUSED_SCALE_WIDE) and draws its
   3 dp ring outside that; the list clips at its edges, so it keeps this much room on both sides. */
private val focusRoom = CasaSpace.medium

@Immutable
data class SettingsValues(
    val session: SessionState,
    val signingOut: Boolean,
    val addressCheck: AddressCheck,
    val servers: ServerPickerState.Ui,
    val speakerName: String,
    val themes: List<ThemeSpec>,
    val theme: String,
    val openNowPlayingOnPlay: Boolean,
    val showNowPlayingWhenIdle: Boolean,
    val showLyrics: Boolean,
    val reduceEffects: Boolean,
    val matchOutput: Boolean,
    val autoSignIn: Boolean,
    val appVersion: String,
)

class SettingsActions(
    val signOut: () -> Unit,
    val changeAddress: (String) -> Unit,
    val findServers: () -> Unit,
    val rename: (String) -> Boolean,
    val chooseTheme: (String) -> Unit,
    val setOpenNowPlayingOnPlay: (Boolean) -> Unit,
    val setShowNowPlayingWhenIdle: (Boolean) -> Unit,
    val setShowLyrics: (Boolean) -> Unit,
    val setReduceEffects: (Boolean) -> Unit,
    val setMatchOutput: (Boolean) -> Unit,
    val switchAccount: () -> Unit,
    val setAutoSignIn: (Boolean) -> Unit,
    val openLicences: () -> Unit,
)

private val SessionState.server: ServerInfo?
    get() = when (this) {
        is SessionState.Ready -> server
        is SessionState.Connecting -> server
        is SessionState.SignedOut -> null
    }

private val SessionState.username: String
    get() = when (this) {
        is SessionState.Ready -> username
        is SessionState.Connecting -> username
        is SessionState.SignedOut -> ""
    }

@StringRes
private fun reasonFor(error: ChangeAddressError): Int? = when (error) {
    ChangeAddressError.INVALID_ADDRESS -> R.string.error_invalid_address
    ChangeAddressError.UNREACHABLE -> R.string.error_unreachable
    ChangeAddressError.SERVER_TOO_OLD -> R.string.error_server_too_old
    ChangeAddressError.DIFFERENT_SERVER -> R.string.settings_address_different_server
    ChangeAddressError.NOT_ACCEPTED -> R.string.settings_address_not_accepted
    ChangeAddressError.BUSY -> R.string.settings_address_busy
    ChangeAddressError.NOT_SIGNED_IN -> null
}

@Composable
fun SettingsScreen(values: SettingsValues, actions: SettingsActions) {
    var themesOpen by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val row = Modifier.widthIn(max = rowsMaxWidth).fillMaxWidth()
    ReportScroll(listState)
    AlignedScrolling(listState) { endRoom ->
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().scrollEdges(CasaSpace.large, listState::bottomCut),
            contentPadding = PaddingValues(start = focusRoom, top = ScrollRoom, end = focusRoom, bottom = endRoom(ExpandableRowHeight)),
            verticalArrangement = Arrangement.spacedBy(CasaSpace.large),
        ) {
            item(key = "title") {
                Text(text = stringResource(R.string.settings_title), style = CasaType.screenTitle, color = CasaTheme.colors.text)
            }
            item(key = "server") {
                val server = values.session.server
                SettingRow(
                    label = stringResource(R.string.settings_server),
                    value = server?.let { detailsLine(it.name, it.serverVersion) }
                        ?: stringResource(R.string.speakers_connecting),
                    onClick = {},
                    modifier = row,
                )
            }
            item(key = "address") {
                val check = values.addressCheck
                SettingEditRow(
                    label = stringResource(R.string.settings_server_address),
                    value = values.session.baseUrl,
                    note = when (check) {
                        AddressCheck.Idle -> null
                        AddressCheck.Checking -> RowNote(stringResource(R.string.settings_address_checking))
                        is AddressCheck.Failed -> reasonFor(check.error)?.let { RowNote(stringResource(it), isError = true) }
                    },
                    onConfirm = { input ->
                        (ServerAddress.parse(input)?.baseUrl == values.session.baseUrl).also { same -> if (!same) actions.changeAddress(input) }
                    },
                    field = { text, focus, confirm ->
                        ServerPicker(
                            state = text,
                            focusRequester = focus,
                            ui = values.servers,
                            onRefresh = actions.findServers,
                            onPicked = { focus.tryRequestFocus() },
                            onImeAction = confirm,
                        )
                    },
                    modifier = row,
                )
            }
            item(key = "switchAccount") {
                SettingRow(label = stringResource(R.string.settings_switch_account), value = null, onClick = actions.switchAccount, modifier = row)
            }
            item(key = "signOut") {
                SignOutRow(username = values.session.username, signingOut = values.signingOut, onSignOut = actions.signOut, modifier = row)
            }
            item(key = "autoSignIn") {
                SettingToggle(
                    label = stringResource(R.string.settings_auto_sign_in),
                    help = stringResource(R.string.settings_auto_sign_in_help),
                    on = values.autoSignIn,
                    onToggle = actions.setAutoSignIn,
                    modifier = row,
                )
            }
            item(key = "speakerName") {
                SettingEditRow(
                    label = stringResource(R.string.settings_speaker_name),
                    value = values.speakerName,
                    note = RowNote(stringResource(R.string.settings_speaker_name_help)),
                    refused = stringResource(R.string.settings_speaker_name_empty),
                    onConfirm = actions.rename,
                    modifier = row,
                )
            }
            item(key = "theme") {
                ThemeSetting(
                    themes = values.themes,
                    current = values.theme,
                    onChoose = actions.chooseTheme,
                    open = themesOpen,
                    onOpenChange = { themesOpen = it },
                    modifier = row,
                )
            }
            item(key = "openOnPlay") {
                SettingToggle(
                    label = stringResource(R.string.settings_open_now_playing_on_play),
                    on = values.openNowPlayingOnPlay,
                    onToggle = actions.setOpenNowPlayingOnPlay,
                    modifier = row,
                )
            }
            item(key = "whenIdle") {
                SettingToggle(
                    label = stringResource(R.string.settings_now_playing_when_idle),
                    on = values.showNowPlayingWhenIdle,
                    onToggle = actions.setShowNowPlayingWhenIdle,
                    modifier = row,
                )
            }
            item(key = "showLyrics") {
                SettingToggle(
                    label = stringResource(R.string.settings_show_lyrics),
                    on = values.showLyrics,
                    onToggle = actions.setShowLyrics,
                    modifier = row,
                )
            }
            item(key = "reduceEffects") {
                SettingToggle(
                    label = stringResource(R.string.settings_reduce_effects),
                    help = stringResource(R.string.settings_reduce_effects_help),
                    on = values.reduceEffects,
                    onToggle = actions.setReduceEffects,
                    modifier = row,
                )
            }
            item(key = "matchOutput") {
                SettingToggle(
                    label = stringResource(R.string.settings_match_output),
                    help = stringResource(R.string.settings_match_output_help),
                    on = values.matchOutput,
                    onToggle = actions.setMatchOutput,
                    modifier = row,
                )
            }
            item(key = "licences") {
                SettingRow(label = stringResource(R.string.settings_licences), value = null, onClick = actions.openLicences, modifier = row)
            }
            item(key = "about") {
                SettingRow(
                    label = stringResource(R.string.settings_about),
                    value = stringResource(R.string.settings_about_version, values.appVersion),
                    onClick = {},
                    modifier = row,
                )
            }
        }
    }
}

/* Signing out is one press away from a row that reads like information, so the first OK only asks. */
@Composable
private fun SignOutRow(username: String, signingOut: Boolean, onSignOut: () -> Unit, modifier: Modifier = Modifier) {
    var confirming by remember { mutableStateOf(false) }
    BackHandler(enabled = confirming) { confirming = false }
    SettingRow(
        label = stringResource(R.string.settings_signed_in_as),
        value = username,
        action = stringResource(
            when {
                signingOut -> R.string.settings_signing_out
                confirming -> R.string.settings_sign_out_confirm
                else -> R.string.settings_sign_out
            },
        ),
        note = if (confirming && !signingOut) RowNote(stringResource(R.string.settings_sign_out_confirm_help)) else null,
        onClick = {
            if (confirming) onSignOut()
            confirming = !confirming
        },
        modifier = modifier.onFocusChanged { if (!it.hasFocus) confirming = false },
    )
}

private val previewServer =
    ServerInfo(serverId = "preview", serverVersion = "2.10.16", schemaVersion = 65, name = "Living Room Server")

private val previewReady =
    SessionState.Ready(previewServer, username = "listener", seq = 1, baseUrl = "https://music.example.com")

private val previewValues = SettingsValues(
    session = previewReady,
    signingOut = false,
    addressCheck = AddressCheck.Idle,
    servers = ServerPickerState.Ui(),
    speakerName = "Den",
    themes = Themes.all,
    theme = Themes.dynamic.id,
    openNowPlayingOnPlay = true,
    showNowPlayingWhenIdle = false,
    showLyrics = true,
    reduceEffects = false,
    matchOutput = true,
    autoSignIn = true,
    appVersion = "0.1.0",
)

private val previewActions = SettingsActions(
    signOut = {},
    changeAddress = {},
    findServers = {},
    rename = { true },
    chooseTheme = {},
    setOpenNowPlayingOnPlay = {},
    setShowNowPlayingWhenIdle = {},
    setShowLyrics = {},
    setReduceEffects = {},
    setMatchOutput = {},
    switchAccount = {},
    setAutoSignIn = {},
    openLicences = {},
)

@Composable
private fun SettingsPreview(values: SettingsValues, spec: ThemeSpec = Themes.dynamic) {
    CasaThemePreview(spec) {
        CasaAmpTheme {
            Column(modifier = Modifier.fillMaxSize().background(CasaTheme.colors.background).padding(CasaSpace.edgeHorizontal)) {
                SettingsScreen(values, previewActions)
            }
        }
    }
}

@Preview(device = "id:tv_1080p")
@Composable
private fun SettingsReadyPreview() = SettingsPreview(previewValues)

@Preview(device = "id:tv_1080p")
@Composable
private fun SettingsVinylPreview() = SettingsPreview(previewValues, Themes.vinyl)

@Preview(device = "id:tv_1080p")
@Composable
private fun SettingsReconnectingPreview() =
    SettingsPreview(previewValues.copy(session = SessionState.Connecting("https://music.example.com", "listener", previewServer)))

@Preview(device = "id:tv_1080p")
@Composable
private fun SettingsCheckingPreview() = SettingsPreview(previewValues.copy(addressCheck = AddressCheck.Checking))

@Preview(device = "id:tv_1080p")
@Composable
private fun SettingsAddressRefusedPreview() =
    SettingsPreview(previewValues.copy(addressCheck = AddressCheck.Failed(ChangeAddressError.NOT_ACCEPTED)))

@Preview(device = "id:tv_1080p")
@Composable
private fun SettingsSigningOutPreview() = SettingsPreview(previewValues.copy(signingOut = true))
