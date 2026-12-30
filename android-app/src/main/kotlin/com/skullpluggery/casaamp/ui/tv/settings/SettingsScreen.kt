package com.skullpluggery.casaamp.ui.tv.settings

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.api.ServerInfo
import com.skullpluggery.casaamp.core.audio.StreamFormat
import com.skullpluggery.casaamp.core.model.detailsLine
import com.skullpluggery.casaamp.core.server.ServerAddress
import com.skullpluggery.casaamp.core.server.ServerPickerState
import com.skullpluggery.casaamp.core.session.Account
import com.skullpluggery.casaamp.core.session.ChangeAddressError
import com.skullpluggery.casaamp.core.session.SessionState
import com.skullpluggery.casaamp.core.session.baseUrl
import com.skullpluggery.casaamp.core.theme.ColorSource
import com.skullpluggery.casaamp.core.theme.HomeLook
import com.skullpluggery.casaamp.core.theme.LibraryLook
import com.skullpluggery.casaamp.core.theme.NowPlayingLook
import com.skullpluggery.casaamp.core.theme.Themes
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaThemePreview
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.theme.LocalEffects
import com.skullpluggery.casaamp.ui.common.AccountsViewModel
import com.skullpluggery.casaamp.ui.common.AlignedScrolling
import com.skullpluggery.casaamp.ui.common.CasaIconButton
import com.skullpluggery.casaamp.ui.common.CasaSurface
import com.skullpluggery.casaamp.ui.common.CasaTextField
import com.skullpluggery.casaamp.ui.common.ExpandableRowHeight
import com.skullpluggery.casaamp.ui.common.FieldButtonIconSize
import com.skullpluggery.casaamp.ui.common.FieldButtonSize
import com.skullpluggery.casaamp.ui.common.LocalWindowLayout
import com.skullpluggery.casaamp.ui.common.ScrollRoom
import com.skullpluggery.casaamp.ui.common.ServerPicker
import com.skullpluggery.casaamp.ui.common.SettingsViewModel.AddressCheck
import com.skullpluggery.casaamp.ui.common.VoiceButton
import com.skullpluggery.casaamp.ui.common.bottomCut
import com.skullpluggery.casaamp.ui.common.rememberConfirming
import com.skullpluggery.casaamp.ui.common.rememberStrings
import com.skullpluggery.casaamp.ui.common.rememberVoiceInput
import com.skullpluggery.casaamp.ui.common.scrollEdges
import com.skullpluggery.casaamp.ui.common.theme.CasaAmpTheme
import com.skullpluggery.casaamp.ui.common.theme.CasaFocus
import com.skullpluggery.casaamp.ui.common.theme.tryRequestFocus
import com.skullpluggery.casaamp.ui.tv.accounts.host
import com.skullpluggery.casaamp.ui.tv.connect.certificateMessage
import com.skullpluggery.casaamp.ui.tv.frame.LocalFrame
import com.skullpluggery.casaamp.ui.tv.frame.barEntry
import com.skullpluggery.casaamp.ui.tv.nav.Destination
import com.skullpluggery.casaamp.ui.tv.nav.PageWay
import com.skullpluggery.casaamp.ui.tv.nav.pageChange
import com.skullpluggery.casaamp.ui.tv.nav.transform

private val categoryHeight = 56.dp
private val headingGap = 4.dp
private val delayWidth = 64.dp
private const val DELAY_REPEAT_MILLIS = 150L

/* A focused row grows by about 6 dp on each side (CasaFocus.FOCUSED_SCALE_WIDE) and draws its 3 dp ring
   outside that; the list clips at its edges, so it keeps this much room on both sides. */
private val focusRoom = CasaSpace.medium

@Immutable
data class SettingsValues(
    val session: SessionState,
    val displayName: String?,
    val accounts: AccountsViewModel.Ui,
    val signingOut: Boolean,
    val addressCheck: AddressCheck,
    val servers: ServerPickerState.Ui,
    val speakerName: String,
    val speakerCannotConnect: Boolean,
    val colorSource: ColorSource,
    val homeLook: HomeLook,
    val nowPlayingLook: NowPlayingLook,
    val libraryLook: LibraryLook,
    val openNowPlayingOnPlay: Boolean,
    val showNowPlayingWhenIdle: Boolean,
    val showVolumeInPlayer: Boolean,
    val showLyrics: Boolean,
    val reduceEffects: Boolean,
    val useAsSpeaker: Boolean,
    val matchOutput: Boolean,
    val streamFormat: StreamFormat,
    val speakerDelayMs: Int,
    val autoSignIn: Boolean,
    val appVersion: String,
    val speakerNameFixed: Boolean = false,
    @StringRes val renameFailure: Int? = null,
    val clientCertificate: String? = null,
    val certificateWanted: Boolean = false,
    val releases: ReleaseChecks? = null,
)

/* Null where this build does not look for releases. `note` is what the last check on request came to. */
@Immutable
data class ReleaseChecks(val daily: Boolean, @StringRes val note: Int? = null)

class SettingsActions(
    val signOut: () -> Unit,
    val removeAccount: (String) -> Unit,
    val changeAddress: (String, confirmed: Boolean) -> Unit,
    val forgetAddressFailure: () -> Unit,
    val findServers: () -> Unit,
    val rename: (String) -> Boolean,
    val setColorSource: (ColorSource) -> Unit,
    val setHomeLook: (HomeLook) -> Unit,
    val setNowPlayingLook: (NowPlayingLook) -> Unit,
    val setLibraryLook: (LibraryLook) -> Unit,
    val setOpenNowPlayingOnPlay: (Boolean) -> Unit,
    val setShowNowPlayingWhenIdle: (Boolean) -> Unit,
    val setShowVolumeInPlayer: (Boolean) -> Unit,
    val setShowLyrics: (Boolean) -> Unit,
    val setReduceEffects: (Boolean) -> Unit,
    val setUseAsSpeaker: (Boolean) -> Unit,
    val setMatchOutput: (Boolean) -> Unit,
    val setStreamFormat: (StreamFormat) -> Unit,
    val stepSpeakerDelay: (up: Boolean) -> Unit,
    val switchAccount: () -> Unit,
    val setAutoSignIn: (Boolean) -> Unit,
    val openLicences: () -> Unit,
    val openDiagnostics: () -> Unit,
    val removeCertificate: () -> Unit,
    val chooseCertificate: (() -> Unit)?,
    val openReleaseNotes: (() -> Unit)?,
    val setCheckForReleases: (Boolean) -> Unit,
    val checkNow: () -> Unit,
)

internal val SessionState.server: ServerInfo?
    get() = when (this) {
        is SessionState.Ready -> server
        is SessionState.Connecting -> server
        is SessionState.SignedOut -> null
    }

internal val SessionState.username: String
    get() = when (this) {
        is SessionState.Ready -> username
        is SessionState.Connecting -> username
        is SessionState.SignedOut -> ""
    }

@StringRes
internal fun reasonFor(error: ChangeAddressError, canChooseCertificate: Boolean = true): Int? = when (error) {
    ChangeAddressError.INVALID_ADDRESS -> R.string.error_invalid_address
    ChangeAddressError.UNREACHABLE -> R.string.error_unreachable
    ChangeAddressError.CLIENT_CERTIFICATE -> certificateMessage(canChooseCertificate)
    ChangeAddressError.LOCAL_NETWORK -> R.string.error_local_network
    ChangeAddressError.SERVER_TOO_OLD -> R.string.error_server_too_old
    ChangeAddressError.NOT_ENCRYPTED -> R.string.settings_address_confirm_unencrypted
    ChangeAddressError.DIFFERENT_SERVER -> R.string.settings_address_different_server
    ChangeAddressError.NOT_ACCEPTED -> R.string.settings_address_not_accepted
    ChangeAddressError.BUSY -> R.string.settings_address_busy
    ChangeAddressError.NOT_SIGNED_IN -> null
}

@Composable
fun SettingsScreen(values: SettingsValues, actions: SettingsActions, startAt: Setting? = null) {
    val place = rememberSettingsPlace(startAt)
    var rowsFocused by remember { mutableStateOf(false) }
    val categoriesFocus = remember { FocusRequester() }
    val rowsFocus = remember { FocusRequester() }
    val rowStates = rememberSaveableStateHolder()
    val frame = LocalFrame.current
    val focusBar = { frame.focusBar(barEntry(Destination.Settings)) }
    val layout = LocalWindowLayout.current
    val bottom = if (layout.television) CasaSpace.edgeVertical else 0.dp
    val innerPage = place.category.label.takeIf { place.rowsShown && !layout.settingsPanes }
    DisposableEffect(frame, innerPage) {
        frame.innerPage = innerPage
        onDispose { frame.innerPage = null }
    }
    BackHandler(enabled = rowsFocused || (place.rowsShown && !layout.settingsPanes)) {
        place.rowsShown = false
        categoriesFocus.tryRequestFocus()
    }
    val motion = LocalEffects.current.motion
    val categories: @Composable (Modifier) -> Unit = { modifier ->
        Categories(
            selected = place.category.takeIf { layout.settingsPanes },
            values = values,
            onSelect = { place.category = it },
            onOpen = {
                place.category = it
                place.rowsShown = true
                rowsFocus.tryRequestFocus()
            },
            modifier = modifier
                .onFocusChanged { if (it.hasFocus) place.leftFromRows = false }
                .leftOnlyUpOrAcross(focusBar)
                .focusRequester(categoriesFocus),
        )
    }
    val rows: @Composable (SettingsCategory, Modifier) -> Unit = { category, modifier ->
        Box(
            modifier = modifier
                .padding(bottom = bottom)
                .onFocusChanged {
                    rowsFocused = it.hasFocus
                    if (it.hasFocus) place.leftFromRows = true
                }
                .leftOnlyUpOrAcross(focusBar),
        ) {
            rowStates.SaveableStateProvider(category.name) { CategoryRows(category, values, actions, place, focus = rowsFocus) }
        }
    }
    Column(modifier = Modifier.fillMaxSize().padding(start = if (layout.settingsPanes) CasaSpace.control else 0.dp)) {
        if (!layout.sectionsBelow) Text(
            text = stringResource(R.string.settings_title),
            style = CasaType.screenTitle,
            color = CasaTheme.colors.text,
            modifier = Modifier.padding(top = ScrollRoom),
        )
        Row(
            modifier = Modifier
                .weight(1f)
                .focusRestorer(if (place.leftFromRows) rowsFocus else categoriesFocus)
                .focusGroup(),
            horizontalArrangement = Arrangement.spacedBy(layout.settingsPanesGap),
        ) {
            if (layout.settingsPanes) {
                categories(Modifier.width(layout.settingsCategoriesWidth))
                rows(place.category, Modifier.weight(1f))
            } else {
                AnimatedContent(
                    targetState = place.category.takeIf { place.rowsShown },
                    transitionSpec = { pageChange(motion, byFinger = false).transform(if (targetState == null) PageWay.Back else PageWay.Forward) using null },
                    label = "settingsPages",
                ) { category ->
                    if (category == null) categories(Modifier.fillMaxWidth()) else rows(category, Modifier.fillMaxSize())
                }
            }
        }
    }
}

/* The panes start and end at different heights, so Up from the top of one or Down from its end would otherwise
   go to whatever is higher or lower in the other. */
private fun Modifier.leftOnlyUpOrAcross(focusBar: () -> Boolean): Modifier = this
    .focusProperties {
        onExit = {
            when (requestedFocusDirection) {
                FocusDirection.Up -> focusBar()
                FocusDirection.Down -> cancelFocusChange()
            }
        }
    }
    .focusGroup()

@Composable
private fun Categories(
    selected: SettingsCategory?,
    values: SettingsValues,
    onSelect: (SettingsCategory) -> Unit,
    onOpen: (SettingsCategory) -> Unit,
    modifier: Modifier,
) {
    val selectedFocus = remember { FocusRequester() }
    val strings = rememberStrings()
    Column(modifier = modifier.focusRestorer(selectedFocus).focusGroup().then(if (LocalWindowLayout.current.television) Modifier else Modifier.verticalScroll(rememberScrollState())).padding(top = ScrollRoom)) {
        SettingsCategory.entries.groupBy { it.section }.forEach { (section, categories) ->
            section.heading?.let { SettingsHeading(stringResource(it), Modifier.padding(top = CasaSpace.control, bottom = headingGap)) }
            categories.forEach { category ->
                val current = category == selected
                CategoryRow(
                    category = category,
                    summary = category.summary(values, strings),
                    selected = current,
                    onClick = { onOpen(category) },
                    modifier = Modifier
                        .onFocusChanged { if (it.isFocused) onSelect(category) }
                        .then(if (current) Modifier.focusRequester(selectedFocus) else Modifier),
                )
            }
        }
    }
}

@Composable
private fun CategoryRow(category: SettingsCategory, summary: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier) {
    CasaSurface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().semantics { this.selected = selected },
        shape = ClickableSurfaceDefaults.shape(CasaTheme.shapes.card),
        colors = CasaFocus.colors(container = if (selected) CasaTheme.colors.fill else Color.Transparent),
        border = CasaFocus.border(CasaTheme.shapes.card),
        scale = CasaFocus.wideScale,
    ) {
        Row(
            modifier = Modifier.heightIn(min = categoryHeight).padding(horizontal = CasaSpace.medium),
            horizontalArrangement = Arrangement.spacedBy(CasaSpace.medium),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SettingIcon(if (category == SettingsCategory.ThisDevice && !LocalWindowLayout.current.television) Icons.Rounded.Devices else category.icon)
            Column {
                Text(text = stringResource(category.label), style = CasaType.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    text = summary,
                    style = CasaType.caption,
                    color = CasaTheme.colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/* Where the focus goes from a row that leaves because of what was done on it. */
private val Setting.focusedOnceGone: Setting?
    get() = when (this) {
        Setting.RemoveAccount -> Setting.SignOut
        Setting.ClientCertificate -> Setting.ServerAddress
        else -> null
    }

@Composable
private fun CategoryRows(category: SettingsCategory, values: SettingsValues, actions: SettingsActions, place: SettingsPlace, focus: FocusRequester) {
    val lastRowFocus = remember { FocusRequester() }
    LaunchedEffect(Setting.RemoveAccount.isShown(values), Setting.ClientCertificate.isShown(values)) {
        val next = place.lastRow(category).takeUnless { it.isShown(values) }?.focusedOnceGone ?: return@LaunchedEffect
        place.focused(next)
        withFrameNanos {}
        lastRowFocus.tryRequestFocus()
    }
    val listState = rememberLazyListState()
    val longestFade = with(LocalDensity.current) { ExpandableRowHeight.toPx() }
    AlignedScrolling(listState) { endRoom ->
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .focusRequester(focus)
                .focusRestorer(lastRowFocus)
                .focusGroup()
                .scrollEdges(CasaSpace.medium, bottomCut = { listState.bottomCut().coerceAtMost(longestFade) }),
            contentPadding = PaddingValues(start = focusRoom, top = ScrollRoom, end = focusRoom, bottom = endRoom(ExpandableRowHeight)),
            verticalArrangement = Arrangement.spacedBy(CasaSpace.medium),
        ) {
            items(category.groups.filter { group -> group.settings.any { it.isShown(values) } }) { group ->
                val apart = group.heading == null && group != category.groups.first()
                Column(modifier = Modifier.padding(top = if (apart) CasaSpace.medium else 0.dp)) {
                    group.heading?.let { SettingsHeading(stringResource(it), Modifier.padding(bottom = headingGap)) }
                    SettingRowGroup {
                        group.settings.filter { it.isShown(values) }.forEachIndexed { index, setting ->
                            if (index > 0) SettingDivider()
                            SettingItem(
                                setting = setting,
                                values = values,
                                actions = actions,
                                modifier = Modifier
                                    .onFocusChanged { if (it.hasFocus) place.focused(setting) }
                                    .then(if (setting == place.lastRow(category)) Modifier.focusRequester(lastRowFocus) else Modifier),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingItem(setting: Setting, values: SettingsValues, actions: SettingsActions, modifier: Modifier) {
    val icon = setting.icon
    val label = stringResource(setting.label)
    val toggle: @Composable (Int, Boolean, (Boolean) -> Unit) -> Unit = { help, on, onToggle ->
        SettingToggle(icon = icon, label = label, help = stringResource(help), on = on, onToggle = onToggle, modifier = modifier)
    }
    val shown: @Composable (String) -> Unit = { SettingRow(icon = icon, label = label, detail = it, onClick = {}, modifier = modifier) }
    val opens: @Composable (() -> Unit) -> Unit = { open ->
        SettingRow(icon = icon, label = label, onClick = open, modifier = modifier, end = { OpensScreen() })
    }
    when (setting) {
        Setting.OpenNowPlayingOnPlay ->
            toggle(R.string.settings_open_now_playing_on_play_help, values.openNowPlayingOnPlay, actions.setOpenNowPlayingOnPlay)
        Setting.NowPlayingWhenIdle ->
            toggle(R.string.settings_now_playing_when_idle_help, values.showNowPlayingWhenIdle, actions.setShowNowPlayingWhenIdle)
        Setting.VolumeInPlayer -> toggle(R.string.settings_volume_in_player_help, values.showVolumeInPlayer, actions.setShowVolumeInPlayer)
        Setting.ShowLyrics -> toggle(R.string.settings_show_lyrics_help, values.showLyrics, actions.setShowLyrics)
        Setting.Colors -> LookSetting(icon, label, ColorSource.entries, values.colorSource, { it.words }, actions.setColorSource, modifier)
        Setting.HomeLook -> LookSetting(icon, label, HomeLook.entries, values.homeLook, { it.words }, actions.setHomeLook, modifier)
        Setting.NowPlayingLook ->
            LookSetting(icon, label, NowPlayingLook.entries, values.nowPlayingLook, { it.words }, actions.setNowPlayingLook, modifier)
        Setting.LibraryLook -> LookSetting(icon, label, LibraryLook.entries, values.libraryLook, { it.words }, actions.setLibraryLook, modifier)
        Setting.ReduceEffects -> toggle(R.string.settings_reduce_effects_help, values.reduceEffects, actions.setReduceEffects)
        Setting.UseAsSpeaker -> toggle(R.string.settings_use_as_speaker_help, values.useAsSpeaker, actions.setUseAsSpeaker)
        Setting.SpeakerName -> SettingEditRow(
            icon = icon,
            label = label,
            value = values.speakerName,
            help = stringResource(R.string.settings_speaker_name_help),
            note = speakerNameNote(values)?.let { (text, isError) -> RowNote(stringResource(text), isError) },
            refused = stringResource(R.string.settings_speaker_name_empty),
            onConfirm = actions.rename,
            field = { SpeakerNameField(it) },
            modifier = modifier,
        )
        Setting.SpeakerDelay -> SpeakerDelayRow(values.speakerDelayMs, actions.stepSpeakerDelay, modifier)
        Setting.StreamFormat -> LookSetting(icon, label, StreamFormat.entries, values.streamFormat, { it.words }, actions.setStreamFormat, modifier)
        Setting.MatchOutput -> toggle(R.string.settings_match_output_help, values.matchOutput, actions.setMatchOutput)
        Setting.SignedInAs -> shown(detailsLine(values.displayName.takeIf { it != values.session.username }, values.session.username))
        Setting.SwitchAccount -> opens(actions.switchAccount)
        Setting.AutoSignIn -> toggle(R.string.settings_auto_sign_in_help, values.autoSignIn, actions.setAutoSignIn)
        Setting.Server ->
            shown(values.session.server?.let { detailsLine(it.name, it.serverVersion) } ?: "–")
        Setting.ServerAddress -> ServerAddressRow(values, actions, modifier)
        Setting.ClientCertificate -> ClientCertificateRow(values, actions, modifier)
        Setting.RemoveAccount -> RemoveAccountRow(values.accounts, onRemove = actions.removeAccount, modifier = modifier)
        Setting.SignOut -> SignOutRow(signingOut = values.signingOut, onSignOut = actions.signOut, modifier = modifier)
        Setting.Version -> actions.openReleaseNotes?.let { open ->
            SettingRow(
                icon = icon,
                label = stringResource(R.string.release_whats_new),
                detail = stringResource(R.string.settings_summary_version, values.appVersion),
                onClick = open,
                modifier = modifier,
                end = { OpensScreen() },
            )
        } ?: shown(values.appVersion)
        Setting.CheckForReleases -> toggle(R.string.settings_check_releases_help, values.releases?.daily == true, actions.setCheckForReleases)
        Setting.CheckNow ->
            SettingRow(icon = icon, label = label, note = values.releases?.note?.let { RowNote(stringResource(it)) }, onClick = actions.checkNow, modifier = modifier)
        Setting.Licences -> opens(actions.openLicences)
        Setting.Diagnostics -> opens(actions.openDiagnostics)
    }
}

internal fun speakerNameNote(values: SettingsValues): Pair<Int, Boolean>? = when {
    values.speakerCannotConnect -> R.string.settings_speaker_cannot_connect to true
    values.renameFailure != null -> values.renameFailure to true
    values.speakerNameFixed -> R.string.audio_fix_not_allowed to false
    else -> null
}

/* What was said only fills the field: a rename stops the music, so a misheard name must not go through by itself. */
@Composable
private fun SpeakerNameField(edit: SettingEdit) {
    val voice = rememberVoiceInput(prompt = stringResource(R.string.settings_speaker_name_voice_prompt), field = edit.text) { edit.text.setTextAndPlaceCursorAtEnd(it) }
    Row(horizontalArrangement = Arrangement.spacedBy(CasaSpace.control), verticalAlignment = Alignment.CenterVertically) {
        CasaTextField(
            state = edit.text,
            focusRequester = edit.focus,
            placeholder = if (voice.listening) stringResource(R.string.voice_listening) else null,
            onImeAction = edit.confirm,
            modifier = Modifier.weight(1f),
        )
        SaveButton(edit)
        VoiceButton(voice, contentDescription = stringResource(R.string.settings_speaker_name_by_voice), fieldFocus = edit.focus)
    }
    edit.note()
}

/* Not a SettingRow, whose whole surface is one button: this one holds two. */
@Composable
private fun SpeakerDelayRow(delayMs: Int, onStep: (up: Boolean) -> Unit, modifier: Modifier) {
    Row(
        modifier = modifier
            .focusGroup()
            .fillMaxWidth()
            .heightIn(min = ExpandableRowHeight)
            .padding(horizontal = CasaSpace.medium, vertical = CasaSpace.small),
        horizontalArrangement = Arrangement.spacedBy(CasaSpace.medium),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SettingIcon(Setting.SpeakerDelay.icon)
        Column(modifier = Modifier.weight(1f)) {
            Text(text = stringResource(Setting.SpeakerDelay.label), style = CasaType.body, color = CasaTheme.colors.text)
            Text(text = stringResource(R.string.settings_speaker_delay_help), style = CasaType.caption, color = CasaTheme.colors.textSecondary)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(CasaSpace.small), verticalAlignment = Alignment.CenterVertically) {
            DelayButton(Icons.Rounded.Remove, R.string.settings_speaker_delay_less, onClick = { onStep(false) })
            Text(
                text = stringResource(R.string.settings_speaker_delay_value, delayMs),
                style = CasaType.timecode,
                color = CasaTheme.colors.text,
                textAlign = TextAlign.Center,
                maxLines = 1,
                modifier = Modifier.widthIn(min = delayWidth),
            )
            DelayButton(Icons.Rounded.Add, R.string.settings_speaker_delay_more, onClick = { onStep(true) })
        }
    }
}

@Composable
private fun DelayButton(icon: ImageVector, @StringRes label: Int, onClick: () -> Unit) = CasaIconButton(
    icon = icon,
    contentDescription = stringResource(label),
    onClick = onClick,
    size = FieldButtonSize,
    iconSize = FieldButtonIconSize,
    repeatIntervalMillis = DELAY_REPEAT_MILLIS,
)

@Composable
private fun ServerAddressRow(values: SettingsValues, actions: SettingsActions, modifier: Modifier) {
    val check = values.addressCheck
    val confirming = rememberConfirming()
    val unencrypted = check == AddressCheck.Failed(ChangeAddressError.NOT_ENCRYPTED)
    SettingEditRow(
        icon = Setting.ServerAddress.icon,
        label = stringResource(Setting.ServerAddress.label),
        value = values.session.baseUrl,
        note = when (check) {
            AddressCheck.Idle -> null
            AddressCheck.Checking -> RowNote(stringResource(R.string.settings_address_checking))
            is AddressCheck.Failed -> reasonFor(check.error, canChooseCertificate = actions.chooseCertificate != null)
                ?.takeIf { !unencrypted || confirming.asking }
                ?.let { RowNote(stringResource(it), isError = true) }
        },
        onConfirm = { input ->
            val same = ServerAddress.parse(input)?.baseUrl == values.session.baseUrl
            if (!same) {
                if (!unencrypted) confirming.drop()
                actions.changeAddress(input, confirming.press())
            }
            same
        },
        onOpen = actions.forgetAddressFailure,
        field = { edit ->
            /* The question is taken back by another address, and by Back or moving away, which close the field. */
            DisposableEffect(edit.text.text.toString()) { onDispose { confirming.drop() } }
            ServerPicker(
                state = edit.text,
                focusRequester = edit.focus,
                ui = values.servers,
                onRefresh = actions.findServers,
                onPicked = { edit.focus.tryRequestFocus() },
                noneFound = stringResource(R.string.settings_address_none_found),
                onImeAction = edit.confirm,
                besideField = { SaveButton(edit) },
                underField = edit.note,
            )
        },
        modifier = modifier,
    )
}

/* With no certificate yet, and a chooser to get one from, the row itself asks for it. */
@Composable
private fun ClientCertificateRow(values: SettingsValues, actions: SettingsActions, modifier: Modifier) {
    val icon = Setting.ClientCertificate.icon
    val label = stringResource(Setting.ClientCertificate.label)
    val refusal = RowNote(stringResource(certificateMessage(canChoose = actions.chooseCertificate != null)), isError = true)
        .takeIf { values.certificateWanted }
    if (values.clientCertificate == null) {
        SettingRow(icon = icon, label = label, note = refusal, onClick = actions.chooseCertificate ?: {}, modifier = modifier)
        return
    }
    val firstFocus = remember { FocusRequester() }
    SettingChoices(icon, label, firstFocus, modifier, detail = values.clientCertificate, note = refusal) { close ->
        actions.chooseCertificate?.let { choose ->
            SettingRow(
                icon = Icons.Rounded.VerifiedUser,
                label = stringResource(R.string.settings_client_certificate_change),
                onClick = {
                    close()
                    choose()
                },
                modifier = Modifier.focusRequester(firstFocus),
            )
        }
        SettingRow(
            icon = Icons.Rounded.Remove,
            label = stringResource(R.string.settings_client_certificate_remove),
            onClick = {
                close()
                actions.removeCertificate()
            },
            modifier = if (actions.chooseCertificate == null) Modifier.focusRequester(firstFocus) else Modifier,
        )
    }
}

/* The account in use is not among them: Sign out removes that one. */
@Composable
private fun RemoveAccountRow(accounts: AccountsViewModel.Ui, onRemove: (String) -> Unit, modifier: Modifier) {
    val firstFocus = remember { FocusRequester() }
    SettingChoices(Setting.RemoveAccount.icon, stringResource(Setting.RemoveAccount.label), firstFocus, modifier) { close ->
        accounts.removable.forEachIndexed { index, account ->
            key(account.id) {
                ConfirmedRow(
                    icon = Icons.Rounded.Person,
                    label = account.name,
                    detail = account.host.takeIf { accounts.severalServers },
                    question = stringResource(R.string.settings_remove_account_confirm, account.name),
                    help = stringResource(R.string.settings_remove_account_confirm_help),
                    onConfirmed = {
                        close()
                        onRemove(account.id)
                    },
                    modifier = if (index == 0) Modifier.focusRequester(firstFocus) else Modifier,
                )
            }
        }
    }
}

@Composable
private fun SignOutRow(signingOut: Boolean, onSignOut: () -> Unit, modifier: Modifier) = ConfirmedRow(
    icon = Setting.SignOut.icon,
    label = stringResource(Setting.SignOut.label),
    question = stringResource(R.string.settings_sign_out_confirm),
    help = stringResource(R.string.settings_sign_out_confirm_help),
    onConfirmed = onSignOut,
    modifier = modifier,
    running = stringResource(R.string.settings_signing_out).takeIf { signingOut },
)

/* These are one press away from rows that only show or switch something, so the first press only asks. */
@Composable
private fun ConfirmedRow(
    icon: ImageVector,
    label: String,
    question: String,
    help: String,
    onConfirmed: () -> Unit,
    modifier: Modifier,
    detail: String? = null,
    running: String? = null,
) {
    val confirming = rememberConfirming()
    val asking = confirming.asking && running == null
    BackHandler(enabled = confirming.asking) { confirming.drop() }
    SettingRow(
        icon = icon,
        label = running ?: if (asking) question else label,
        detail = if (asking) help else detail,
        onClick = { if (confirming.press()) onConfirmed() },
        modifier = modifier.onFocusChanged { if (!it.hasFocus) confirming.drop() },
    )
}

private val previewServer =
    ServerInfo(serverId = "preview", serverVersion = "2.10.16", schemaVersion = 65, name = "Living Room Server")

private val previewReady =
    SessionState.Ready(previewServer, username = "listener", seq = 1, baseUrl = "https://music.example.com")

private fun previewAccount(name: String, active: Boolean = false) =
    Account(id = name, baseUrl = "https://music.example.com", username = name, displayName = null, avatarUrl = null, signedIn = true, active = active)

private val previewValues = SettingsValues(
    session = previewReady,
    displayName = "Quiet Listener",
    accounts = AccountsViewModel.Ui(listOf(previewAccount("Quiet Listener", active = true), previewAccount("Marlo Quist"))),
    signingOut = false,
    addressCheck = AddressCheck.Idle,
    servers = ServerPickerState.Ui(),
    speakerName = "Den",
    speakerCannotConnect = true,
    colorSource = ColorSource.DYNAMIC,
    homeLook = HomeLook.STANDARD,
    nowPlayingLook = NowPlayingLook.VINYL,
    libraryLook = LibraryLook.STANDARD,
    openNowPlayingOnPlay = true,
    showNowPlayingWhenIdle = false,
    showVolumeInPlayer = true,
    showLyrics = true,
    reduceEffects = false,
    useAsSpeaker = true,
    matchOutput = true,
    streamFormat = StreamFormat.AUTOMATIC,
    speakerDelayMs = 120,
    autoSignIn = true,
    appVersion = "0.1.0",
    releases = ReleaseChecks(daily = true, note = R.string.settings_check_up_to_date),
)

private val previewActions = SettingsActions(
    signOut = {},
    removeAccount = {},
    changeAddress = { _, _ -> },
    forgetAddressFailure = {},
    findServers = {},
    rename = { true },
    setColorSource = {},
    setHomeLook = {},
    setNowPlayingLook = {},
    setLibraryLook = {},
    setOpenNowPlayingOnPlay = {},
    setShowNowPlayingWhenIdle = {},
    setShowVolumeInPlayer = {},
    setShowLyrics = {},
    setReduceEffects = {},
    setUseAsSpeaker = {},
    setMatchOutput = {},
    setStreamFormat = {},
    stepSpeakerDelay = {},
    switchAccount = {},
    setAutoSignIn = {},
    openLicences = {},
    openDiagnostics = {},
    removeCertificate = {},
    chooseCertificate = {},
    openReleaseNotes = {},
    setCheckForReleases = {},
    checkNow = {},
)

@Composable
private fun SettingsPreview(category: SettingsCategory, values: SettingsValues = previewValues) {
    CasaThemePreview(Themes.dynamic) {
        CasaAmpTheme {
            Column(modifier = Modifier.fillMaxSize().background(CasaTheme.colors.background).padding(horizontal = CasaSpace.edgeHorizontal)) {
                SettingsScreen(values, previewActions, startAt = category.settings.first())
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

@Preview(device = "id:tv_1080p")
@Composable
private fun SettingsClientCertificatePreview() =
    SettingsPreview(SettingsCategory.Account, previewValues.copy(clientCertificate = "listener", certificateWanted = true))
