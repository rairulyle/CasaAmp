package com.skullpluggery.casaamp.ui.tv.settings

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Surface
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
import com.skullpluggery.casaamp.ui.common.ScrollRoom
import com.skullpluggery.casaamp.ui.common.ServerPicker
import com.skullpluggery.casaamp.ui.common.SettingsViewModel.AddressCheck
import com.skullpluggery.casaamp.ui.common.bottomCut
import com.skullpluggery.casaamp.ui.common.scrollEdges
import com.skullpluggery.casaamp.ui.common.theme.CasaAmpTheme
import com.skullpluggery.casaamp.ui.common.theme.CasaFocus
import com.skullpluggery.casaamp.ui.common.theme.tryRequestFocus

private val categoriesWidth = 240.dp
private const val HELP_LINES = 2

/* A focused row grows by about 6 dp on each side (CasaFocus.FOCUSED_SCALE_WIDE) and draws its 3 dp ring
   outside that; the list clips at its edges, so it keeps this much room on both sides. */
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
    val forgetAddressFailure: () -> Unit,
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
fun SettingsScreen(values: SettingsValues, actions: SettingsActions, startAt: SettingsCategory = SettingsCategory.entries.first()) {
    var category by rememberSaveable { mutableStateOf(startAt) }
    var leftFromRows by rememberSaveable { mutableStateOf(false) }
    var rowsFocused by remember { mutableStateOf(false) }
    val categoriesFocus = remember { FocusRequester() }
    val rowsFocus = remember { FocusRequester() }
    val rowStates = rememberSaveableStateHolder()
    BackHandler(enabled = rowsFocused) { categoriesFocus.tryRequestFocus() }
    Column(modifier = Modifier.fillMaxSize()) {
        /* The title spans both panes so that their first rows start level: a row starting above the first
           category would take Up from it, which belongs to the top bar. */
        Text(
            text = stringResource(R.string.settings_title),
            style = CasaType.screenTitle,
            color = CasaTheme.colors.text,
            modifier = Modifier.padding(top = ScrollRoom),
        )
        Row(
            modifier = Modifier
                .weight(1f)
                .focusRestorer(if (leftFromRows) rowsFocus else categoriesFocus)
                .focusGroup(),
            horizontalArrangement = Arrangement.spacedBy(CasaSpace.medium),
        ) {
            Categories(
                selected = category,
                onSelect = { category = it },
                onOpen = { rowsFocus.tryRequestFocus() },
                modifier = Modifier
                    .width(categoriesWidth)
                    .onFocusChanged { if (it.hasFocus) leftFromRows = false }
                    .focusRequester(categoriesFocus),
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .onFocusChanged {
                        rowsFocused = it.hasFocus
                        if (it.hasFocus) leftFromRows = true
                    }
                    .focusRequester(rowsFocus)
                    .focusGroup(),
            ) {
                rowStates.SaveableStateProvider(category.name) { CategoryRows(category, values, actions) }
            }
        }
    }
}

@Composable
private fun Categories(selected: SettingsCategory, onSelect: (SettingsCategory) -> Unit, onOpen: () -> Unit, modifier: Modifier) {
    val selectedFocus = remember { FocusRequester() }
    Column(
        modifier = modifier.focusRestorer(selectedFocus).focusGroup().padding(top = ScrollRoom),
        verticalArrangement = Arrangement.spacedBy(CasaSpace.small),
    ) {
        SettingsCategory.entries.forEach { category ->
            val current = category == selected
            Surface(
                onClick = onOpen,
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { if (it.isFocused) onSelect(category) }
                    .then(if (current) Modifier.focusRequester(selectedFocus) else Modifier)
                    .staysInList(last = category == SettingsCategory.entries.last())
                    .semantics { this.selected = current },
                shape = ClickableSurfaceDefaults.shape(CasaTheme.shapes.card),
                colors = if (current) CasaFocus.colors() else CasaFocus.colors(container = Color.Transparent, content = CasaTheme.colors.textSecondary),
                border = CasaFocus.border(CasaTheme.shapes.card),
                scale = CasaFocus.wideScale,
            ) {
                Box(
                    modifier = Modifier.heightIn(min = ExpandableRowHeight).padding(horizontal = CasaSpace.medium),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Text(text = stringResource(category.label), style = CasaType.body)
                }
            }
        }
    }
}

/* Down from the end of one pane would otherwise go to whatever is lower in the other one. */
private fun Modifier.staysInList(last: Boolean): Modifier = if (last) focusProperties { down = FocusRequester.Cancel } else this

@Composable
private fun CategoryRows(category: SettingsCategory, values: SettingsValues, actions: SettingsActions) {
    var lastRow by rememberSaveable { mutableStateOf(category.settings.first()) }
    var focused by remember { mutableStateOf(false) }
    var confirmingSignOut by remember { mutableStateOf(false) }
    val lastRowFocus = remember { FocusRequester() }
    val listState = rememberLazyListState()
    val help = when {
        !focused -> null
        lastRow == Setting.SignOut && confirmingSignOut && !values.signingOut -> R.string.settings_sign_out_confirm_help
        else -> lastRow.help
    }
    Column(modifier = Modifier.fillMaxSize()) {
        Box(modifier = Modifier.weight(1f)) {
            AlignedScrolling(listState) { endRoom ->
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .onFocusChanged { focused = it.hasFocus }
                        .focusRestorer(lastRowFocus)
                        .focusGroup()
                        .scrollEdges(CasaSpace.small, listState::bottomCut),
                    contentPadding = PaddingValues(start = focusRoom, top = ScrollRoom, end = focusRoom, bottom = endRoom(ExpandableRowHeight)),
                    verticalArrangement = Arrangement.spacedBy(CasaSpace.small),
                ) {
                    items(category.settings, key = { it.name }) { setting ->
                        SettingItem(
                            setting = setting,
                            values = values,
                            actions = actions,
                            confirmingSignOut = confirmingSignOut,
                            onConfirmingSignOut = { confirmingSignOut = it },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = if (setting == category.apart) CasaSpace.large else 0.dp)
                                .onFocusChanged { if (it.hasFocus) lastRow = setting }
                                .then(if (setting == lastRow) Modifier.focusRequester(lastRowFocus) else Modifier)
                                .staysInList(last = setting == category.settings.last()),
                        )
                    }
                }
            }
        }
        Text(
            text = help?.let { stringResource(it) }.orEmpty(),
            style = CasaType.caption,
            color = CasaTheme.colors.textSecondary,
            minLines = HELP_LINES,
            modifier = Modifier
                .padding(start = focusRoom + CasaSpace.large, end = focusRoom + CasaSpace.large, top = CasaSpace.small, bottom = CasaSpace.edgeVertical)
                .semantics { liveRegion = LiveRegionMode.Polite },
        )
    }
}

@Composable
private fun SettingItem(
    setting: Setting,
    values: SettingsValues,
    actions: SettingsActions,
    confirmingSignOut: Boolean,
    onConfirmingSignOut: (Boolean) -> Unit,
    modifier: Modifier,
) {
    when (setting) {
        Setting.OpenNowPlayingOnPlay -> SettingToggle(
            label = stringResource(R.string.settings_open_now_playing_on_play),
            on = values.openNowPlayingOnPlay,
            onToggle = actions.setOpenNowPlayingOnPlay,
            modifier = modifier,
        )
        Setting.NowPlayingWhenIdle -> SettingToggle(
            label = stringResource(R.string.settings_now_playing_when_idle),
            on = values.showNowPlayingWhenIdle,
            onToggle = actions.setShowNowPlayingWhenIdle,
            modifier = modifier,
        )
        Setting.ShowLyrics -> SettingToggle(
            label = stringResource(R.string.settings_show_lyrics),
            on = values.showLyrics,
            onToggle = actions.setShowLyrics,
            modifier = modifier,
        )
        Setting.Theme -> {
            var open by remember { mutableStateOf(false) }
            ThemeSetting(
                themes = values.themes,
                current = values.theme,
                onChoose = actions.chooseTheme,
                open = open,
                onOpenChange = { open = it },
                modifier = modifier,
            )
        }
        Setting.ReduceEffects -> SettingToggle(
            label = stringResource(R.string.settings_reduce_effects),
            on = values.reduceEffects,
            onToggle = actions.setReduceEffects,
            modifier = modifier,
        )
        Setting.SpeakerName -> SettingEditRow(
            label = stringResource(R.string.settings_speaker_name),
            value = values.speakerName,
            refused = stringResource(R.string.settings_speaker_name_empty),
            onConfirm = actions.rename,
            modifier = modifier,
        )
        Setting.MatchOutput -> SettingToggle(
            label = stringResource(R.string.settings_match_output),
            on = values.matchOutput,
            onToggle = actions.setMatchOutput,
            modifier = modifier,
        )
        Setting.SignedInAs ->
            SettingRow(label = stringResource(R.string.settings_signed_in_as), value = values.session.username, onClick = {}, modifier = modifier)
        Setting.SwitchAccount ->
            SettingRow(label = stringResource(R.string.settings_switch_account), value = null, onClick = actions.switchAccount, modifier = modifier)
        Setting.AutoSignIn -> SettingToggle(
            label = stringResource(R.string.settings_auto_sign_in),
            on = values.autoSignIn,
            onToggle = actions.setAutoSignIn,
            modifier = modifier,
        )
        Setting.Server -> SettingRow(
            label = stringResource(R.string.settings_server),
            value = values.session.server?.let { detailsLine(it.name, it.serverVersion) } ?: stringResource(R.string.speakers_connecting),
            onClick = {},
            modifier = modifier,
        )
        Setting.ServerAddress -> ServerAddressRow(values, actions, modifier)
        Setting.SignOut -> SignOutRow(
            confirming = confirmingSignOut,
            onConfirming = onConfirmingSignOut,
            signingOut = values.signingOut,
            onSignOut = actions.signOut,
            modifier = modifier,
        )
        Setting.Version ->
            SettingRow(label = stringResource(R.string.settings_version), value = values.appVersion, onClick = {}, modifier = modifier)
        Setting.Licences ->
            SettingRow(label = stringResource(R.string.settings_licences), value = null, onClick = actions.openLicences, modifier = modifier)
    }
}

@Composable
private fun ServerAddressRow(values: SettingsValues, actions: SettingsActions, modifier: Modifier) {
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
        onOpen = actions.forgetAddressFailure,
        field = { text, focus, confirm ->
            ServerPicker(
                state = text,
                focusRequester = focus,
                ui = values.servers,
                onRefresh = actions.findServers,
                onPicked = { focus.tryRequestFocus() },
                noneFound = stringResource(R.string.settings_address_none_found),
                onImeAction = confirm,
            )
        },
        modifier = modifier,
    )
}

/* Signing out is one press away from rows that only show or switch something, so the first OK only asks. */
@Composable
private fun SignOutRow(
    confirming: Boolean,
    onConfirming: (Boolean) -> Unit,
    signingOut: Boolean,
    onSignOut: () -> Unit,
    modifier: Modifier,
) {
    BackHandler(enabled = confirming) { onConfirming(false) }
    SettingRow(
        label = stringResource(
            when {
                signingOut -> R.string.settings_signing_out
                confirming -> R.string.settings_sign_out_confirm
                else -> R.string.settings_sign_out
            },
        ),
        value = null,
        onClick = {
            if (confirming) onSignOut()
            onConfirming(!confirming)
        },
        modifier = modifier.onFocusChanged { if (!it.hasFocus) onConfirming(false) },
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
    forgetAddressFailure = {},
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
private fun SettingsPreview(category: SettingsCategory, values: SettingsValues = previewValues) {
    CasaThemePreview(Themes.dynamic) {
        CasaAmpTheme {
            Column(modifier = Modifier.fillMaxSize().background(CasaTheme.colors.background).padding(horizontal = CasaSpace.edgeHorizontal)) {
                SettingsScreen(values, previewActions, startAt = category)
            }
        }
    }
}

@Preview(device = "id:tv_1080p")
@Composable
private fun SettingsPlaybackPreview() = SettingsPreview(SettingsCategory.Playback)

@Preview(device = "id:tv_1080p")
@Composable
private fun SettingsAppearancePreview() = SettingsPreview(SettingsCategory.Appearance)

@Preview(device = "id:tv_1080p")
@Composable
private fun SettingsThisDevicePreview() = SettingsPreview(SettingsCategory.ThisDevice)

@Preview(device = "id:tv_1080p")
@Composable
private fun SettingsAccountPreview() = SettingsPreview(SettingsCategory.Account)

@Preview(device = "id:tv_1080p")
@Composable
private fun SettingsAboutPreview() = SettingsPreview(SettingsCategory.About)

@Preview(device = "id:tv_1080p")
@Composable
private fun SettingsLongValuesPreview() = SettingsPreview(
    SettingsCategory.Account,
    previewValues.copy(
        session = previewReady.copy(
            username = "the.very.patient.listener.in.the.living.room.upstairs",
            baseUrl = "https://a-long-name-for-a-music-server.living-room.music.example.com:8095",
        ),
    ),
)

@Preview(device = "id:tv_1080p")
@Composable
private fun SettingsReconnectingPreview() = SettingsPreview(
    SettingsCategory.Account,
    previewValues.copy(session = SessionState.Connecting("https://music.example.com", "listener", previewServer)),
)

@Preview(device = "id:tv_1080p")
@Composable
private fun SettingsCheckingPreview() =
    SettingsPreview(SettingsCategory.Account, previewValues.copy(addressCheck = AddressCheck.Checking))

@Preview(device = "id:tv_1080p")
@Composable
private fun SettingsAddressRefusedPreview() =
    SettingsPreview(SettingsCategory.Account, previewValues.copy(addressCheck = AddressCheck.Failed(ChangeAddressError.NOT_ACCEPTED)))

@Preview(device = "id:tv_1080p")
@Composable
private fun SettingsSigningOutPreview() = SettingsPreview(SettingsCategory.Account, previewValues.copy(signingOut = true))
