package com.skullpluggery.casaamp.ui.tv.settings

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.api.ServerInfo
import com.skullpluggery.casaamp.core.audio.StreamFormat
import com.skullpluggery.casaamp.core.model.detailsLine
import com.skullpluggery.casaamp.core.playback.ControlsStay
import com.skullpluggery.casaamp.core.server.ServerAddress
import com.skullpluggery.casaamp.core.server.ServerPickerState
import com.skullpluggery.casaamp.core.session.Account
import com.skullpluggery.casaamp.core.session.ChangeAddressError
import com.skullpluggery.casaamp.core.session.SessionState
import com.skullpluggery.casaamp.core.session.baseUrl
import com.skullpluggery.casaamp.core.theme.ColorSource
import com.skullpluggery.casaamp.core.theme.HomeLook
import com.skullpluggery.casaamp.core.theme.LibraryLook
import com.skullpluggery.casaamp.core.theme.LyricsLook
import com.skullpluggery.casaamp.core.theme.NowPlayingLook
import com.skullpluggery.casaamp.core.theme.Themes
import com.skullpluggery.casaamp.theme.AppIcon
import com.skullpluggery.casaamp.theme.AppIcons
import com.skullpluggery.casaamp.theme.CasaMotion
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaThemePreview
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.theme.LocalEffects
import com.skullpluggery.casaamp.ui.common.AccountsViewModel
import com.skullpluggery.casaamp.ui.common.AlignedScrolling
import com.skullpluggery.casaamp.ui.common.CasaSurface
import com.skullpluggery.casaamp.ui.common.CasaTextField
import com.skullpluggery.casaamp.ui.common.ChangingText
import com.skullpluggery.casaamp.ui.common.ComingRow
import com.skullpluggery.casaamp.ui.common.ComingRows
import com.skullpluggery.casaamp.ui.common.ExpandableRowHeight
import com.skullpluggery.casaamp.ui.common.KeyboardRoom
import com.skullpluggery.casaamp.ui.common.LocalLeaves
import com.skullpluggery.casaamp.ui.common.LocalUnderBars
import com.skullpluggery.casaamp.ui.common.LocalWindowLayout
import com.skullpluggery.casaamp.ui.common.ScrollRoom
import com.skullpluggery.casaamp.ui.common.ServerPicker
import com.skullpluggery.casaamp.ui.common.SettingsViewModel.AddressCheck
import com.skullpluggery.casaamp.ui.common.VoiceButton
import com.skullpluggery.casaamp.ui.common.bottomCut
import com.skullpluggery.casaamp.ui.common.byTouch
import com.skullpluggery.casaamp.ui.common.lastOf
import com.skullpluggery.casaamp.ui.common.reaching
import com.skullpluggery.casaamp.ui.common.rememberConfirming
import com.skullpluggery.casaamp.ui.common.rememberStrings
import com.skullpluggery.casaamp.ui.common.rememberVoiceInput
import com.skullpluggery.casaamp.ui.common.scrollEdges
import com.skullpluggery.casaamp.ui.common.theme.CasaAmpTheme
import com.skullpluggery.casaamp.ui.common.theme.CasaFocus
import com.skullpluggery.casaamp.ui.common.theme.tryRequestFocus
import com.skullpluggery.casaamp.ui.common.topCut
import com.skullpluggery.casaamp.ui.common.volumeKeysReachApps
import com.skullpluggery.casaamp.ui.tv.accounts.host
import com.skullpluggery.casaamp.ui.tv.connect.certificateMessage
import com.skullpluggery.casaamp.ui.tv.frame.LocalFrame
import com.skullpluggery.casaamp.ui.tv.frame.VolumePlace
import com.skullpluggery.casaamp.ui.tv.frame.barEntry
import com.skullpluggery.casaamp.ui.tv.frame.volumePlace
import com.skullpluggery.casaamp.ui.tv.library.requestOnceLaidOut
import com.skullpluggery.casaamp.ui.tv.nav.Destination
import com.skullpluggery.casaamp.ui.tv.nav.PageWay
import com.skullpluggery.casaamp.ui.tv.nav.pageChange
import com.skullpluggery.casaamp.ui.tv.nav.transform
import kotlin.math.roundToInt

private val headingGap = 4.dp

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
    val lyricsLook: LyricsLook,
    val libraryLook: LibraryLook,
    val openNowPlayingOnPlay: Boolean,
    val showNowPlayingWhenIdle: Boolean,
    val showVolumeInPlayer: Boolean,
    val controlsStay: ControlsStay,
    val showLyrics: Boolean,
    val reduceEffects: Boolean,
    val useAsSpeaker: Boolean,
    val matchOutput: Boolean,
    val streamFormat: StreamFormat,
    val prefer24Bit: Boolean,
    val canPlay24Bit: Boolean,
    val speakerDelayMs: Int,
    val autoSignIn: Boolean,
    val appVersion: String,
    val speakerNameFixed: Boolean = false,
    @StringRes val renameFailure: Int? = null,
    val clientCertificate: String? = null,
    val certificateWanted: Boolean = false,
    val releases: ReleaseChecks? = null,
    /* Null on a television, where the system shows no such controls. */
    val controlsForOtherSpeakers: Boolean? = null,
    /* Null on a television, which is not touched. */
    val recordTouches: Boolean? = null,
    /* Null where the system lets no app set the mixer of a USB DAC. */
    val highSampleRates: Boolean? = null,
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
    val setLyricsLook: (LyricsLook) -> Unit,
    val setLibraryLook: (LibraryLook) -> Unit,
    val setOpenNowPlayingOnPlay: (Boolean) -> Unit,
    val setShowNowPlayingWhenIdle: (Boolean) -> Unit,
    val setShowVolumeInPlayer: (Boolean) -> Unit,
    val setControlsForOtherSpeakers: (Boolean) -> Unit,
    val setControlsStay: (ControlsStay) -> Unit,
    val setShowLyrics: (Boolean) -> Unit,
    val setReduceEffects: (Boolean) -> Unit,
    val setUseAsSpeaker: (Boolean) -> Unit,
    val setMatchOutput: (Boolean) -> Unit,
    val setHighSampleRates: (Boolean) -> Unit,
    val setStreamFormat: (StreamFormat) -> Unit,
    val setPrefer24Bit: (Boolean) -> Unit,
    val stepSpeakerDelay: (up: Boolean) -> Unit,
    val switchAccount: () -> Unit,
    val setAutoSignIn: (Boolean) -> Unit,
    val openLicences: () -> Unit,
    val openDiagnostics: () -> Unit,
    val reportProblem: () -> Unit,
    val removeCertificate: () -> Unit,
    val chooseCertificate: (() -> Unit)?,
    val openHomeRows: () -> Unit,
    val openReleaseNotes: (() -> Unit)?,
    val setCheckForReleases: (Boolean) -> Unit,
    val checkNow: () -> Unit,
    val setRecordTouches: (Boolean) -> Unit,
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
    ChangeAddressError.CERTIFICATE_UNTRUSTED -> R.string.error_certificate_untrusted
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
    /* The rows travel no further than the room beside them, so they never come over the categories. */
    val paneWidth = with(LocalDensity.current) { (focusRoom.toPx() / CasaMotion.PAGE_TRAVEL).roundToInt() }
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
    /* The rows to go on into: a quick Right after Up or Down still found those of the category before. */
    var goesOnInto by remember { mutableStateOf<SettingsCategory?>(null) }
    LaunchedEffect(goesOnInto) {
        val category = goesOnInto ?: return@LaunchedEffect
        rowsFocus.requestOnceLaidOut { place.category == category && !rowsFocused }
        goesOnInto = null
    }
    /* One on its way out takes no focus, and gives back what it had: `inFront` is false. */
    val rows: @Composable (SettingsCategory, inFront: Boolean, Modifier) -> Unit = { category, inFront, modifier ->
        val held = remember { booleanArrayOf(false) }
        SideEffect {
            if (inFront || !held[0]) return@SideEffect
            held[0] = false
            categoriesFocus.tryRequestFocus()
            if (layout.settingsPanes) goesOnInto = place.category
        }
        Column(
            modifier = modifier
                .windowInsetsPadding(WindowInsets(bottom = bottom))
                .onFocusChanged {
                    rowsFocused = it.hasFocus
                    if (inFront) held[0] = it.hasFocus
                    if (it.hasFocus) place.leftFromRows = true
                }
                .leftOnlyUpOrAcross(focusBar),
        ) {
            Box(modifier = Modifier.weight(1f)) {
                CompositionLocalProvider(LocalLeaves provides !inFront) {
                    rowStates.SaveableStateProvider(category.name) {
                        CategoryRows(category, values, actions, place, if (inFront) Modifier.focusRequester(rowsFocus) else Modifier)
                    }
                }
            }
            KeyboardRoom()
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
                AnimatedContent(
                    targetState = place.category,
                    modifier = Modifier.weight(1f),
                    transitionSpec = { pageChange(motion, byFinger = false).transform(if (targetState < initialState) PageWay.Back else PageWay.Forward, paneWidth) using null },
                    label = "settingsPane",
                ) { category -> rows(category, isInFront, Modifier.fillMaxSize()) }
            } else {
                AnimatedContent(
                    targetState = place.category.takeIf { place.rowsShown },
                    transitionSpec = { pageChange(motion, byFinger = false).transform(if (targetState == null) PageWay.Back else PageWay.Forward) using null },
                    label = "settingsPages",
                ) { category ->
                    if (category == null) categories(Modifier.fillMaxWidth()) else rows(category, isInFront, Modifier.fillMaxSize())
                }
            }
        }
    }
}

private val AnimatedVisibilityScope.isInFront: Boolean get() = transition.targetState == EnterExitState.Visible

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
    val under = LocalUnderBars.current.copy(top = 0.dp)
    val scroll = rememberScrollState()
    val scrolling = Modifier.reaching(under).scrollEdges(ScrollRoom, topCut = { _, longest -> scroll.value.toFloat().coerceAtMost(longest) }, bottomCut = { 0f }).verticalScroll(scroll)
    Column(modifier = modifier.focusRestorer(selectedFocus).focusGroup().then(if (LocalWindowLayout.current.television) Modifier else scrolling).padding(top = ScrollRoom, bottom = under.bottom)) {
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
    val lit by animateFloatAsState(if (selected) 1f else 0f, if (LocalEffects.current.motion) CasaMotion.destinationLights() else snap(), label = "category")
    CasaSurface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().semantics { this.selected = selected },
        shape = ClickableSurfaceDefaults.shape(CasaTheme.shapes.card),
        colors = CasaFocus.colors(container = CasaTheme.colors.fill.let { it.copy(alpha = it.alpha * lit) }),
        border = CasaFocus.border(CasaTheme.shapes.card),
        scale = CasaFocus.wideScale,
    ) {
        Row(
            modifier = Modifier.heightIn(min = SettingRowHeight).padding(horizontal = CasaSpace.medium),
            horizontalArrangement = Arrangement.spacedBy(CasaSpace.medium),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SettingIcon(if (category == SettingsCategory.ThisDevice && !LocalWindowLayout.current.television) AppIcons.Devices else category.icon)
            Column {
                Text(text = stringResource(category.label), style = CasaType.caption, maxLines = 1, overflow = TextOverflow.Ellipsis)
                ChangingText(text = summary, style = CasaType.small, color = CasaTheme.colors.textSecondary, maxLines = 1)
            }
        }
    }
}

@Composable
private fun CategoryRows(category: SettingsCategory, values: SettingsValues, actions: SettingsActions, place: SettingsPlace, modifier: Modifier) {
    val rowFocus = remember { category.settings.associateWith { FocusRequester() } }
    val lastRow = place.lastRow(category)
    val lastRowShown = lastRow.isShown(values)
    val wasShown = remember { booleanArrayOf(lastRowShown) }
    /* At once, as a key in the next frame would find nothing under focus and start from the top bar. */
    SideEffect {
        if (wasShown[0] && !lastRowShown) lastRow.givesFocusTo(values)?.let { rowFocus.getValue(it).tryRequestFocus() }
        wasShown[0] = lastRowShown
    }
    val listState = rememberLazyListState()
    val longestFade = with(LocalDensity.current) { ExpandableRowHeight.toPx() }
    AlignedScrolling(listState) { room ->
        LazyColumn(
            state = listState,
            modifier = modifier
                .fillMaxSize()
                .focusRestorer(rowFocus.getValue(lastRow))
                .focusGroup()
                .scrollEdges(CasaSpace.medium, topCut = listState::topCut, bottomCut = { listState.bottomCut().coerceAtMost(longestFade) }),
            contentPadding = PaddingValues(start = focusRoom, top = room.top, end = focusRoom, bottom = room.end(ExpandableRowHeight)),
        ) {
            itemsIndexed(category.groups) { index, group ->
                val next = category.groups.getOrNull(index + 1)
                val shown = group.settings.any { it.isShown(values) }
                val shownValues = lastOf(values.takeIf { shown }) ?: values
                ComingRow(visible = shown) {
                    Column {
                        group.heading?.let { SettingsHeading(stringResource(it), Modifier.padding(bottom = headingGap)) }
                        SettingRowGroup {
                            group.settings.forEachIndexed { row, setting ->
                                ComingSetting(setting, above = group.settings.take(row), shownValues) { rowValues ->
                                    SettingItem(
                                        setting = setting,
                                        values = rowValues,
                                        actions = actions,
                                        modifier = Modifier
                                            .onFocusChanged { if (it.hasFocus) place.focused(setting) }
                                            .focusRequester(rowFocus.getValue(setting)),
                                    )
                                }
                            }
                        }
                    }
                }
                /* A part of the item above, not of the next one: at the top edge that would show the end of the group above over it. */
                ComingRow(visible = next?.settings.orEmpty().any { it.isShown(values) }) {
                    Spacer(Modifier.height(if (next?.heading == null) CasaSpace.medium * 2 else CasaSpace.medium))
                }
            }
        }
    }
}

/* A row that is on its way out says what it said last: what it shows can be gone already. */
@Composable
private fun ComingSetting(setting: Setting, above: List<Setting>, values: SettingsValues, row: @Composable (SettingsValues) -> Unit) {
    val shown = setting.isShown(values)
    val shownValues = lastOf(values.takeIf { shown }) ?: values
    var focused by remember { mutableStateOf(false) }
    /* A focused row and its ring stand over the line of the one under it. */
    ComingRow(visible = shown, modifier = Modifier.zIndex(if (focused) 1f else 0f).onFocusChanged { focused = it.hasFocus }) {
        Column {
            ComingRow(visible = above.any { it.isShown(values) }) { SettingDivider() }
            row(shownValues)
        }
    }
}

@StringRes
internal fun volumeHelp(byKeys: Boolean, place: VolumePlace): Int = if (byKeys) R.string.settings_volume_in_player_help else place.help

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
            toggle(if (LocalWindowLayout.current.television) R.string.settings_now_playing_when_idle_help_screensaver else R.string.settings_now_playing_when_idle_help, values.showNowPlayingWhenIdle, actions.setShowNowPlayingWhenIdle)
        Setting.HideButtons -> {
            val tip = stringResource(if (byTouch()) R.string.settings_hide_buttons_help else R.string.settings_hide_buttons_help_keys)
            LookSetting(icon, label, ControlsStay.entries, values.controlsStay, { it.words }, actions.setControlsStay, modifier, tip)
        }
        Setting.VolumeInPlayer -> toggle(volumeHelp(volumeKeysReachApps(LocalContext.current), volumePlace(values.showVolumeInPlayer, LocalWindowLayout.current)), values.showVolumeInPlayer, actions.setShowVolumeInPlayer)
        Setting.ControlsForOtherSpeakers ->
            toggle(R.string.settings_controls_other_speakers_help, values.controlsForOtherSpeakers == true, actions.setControlsForOtherSpeakers)
        Setting.ShowLyrics -> toggle(R.string.settings_show_lyrics_help, values.showLyrics, actions.setShowLyrics)
        Setting.Colors -> LookSetting(icon, label, ColorSource.entries, values.colorSource, { it.words }, actions.setColorSource, modifier)
        Setting.HomeLook -> LookSetting(icon, label, HomeLook.entries, values.homeLook, { it.words }, actions.setHomeLook, modifier)
        Setting.HomeRows -> SettingRow(icon = icon, label = label, detail = stringResource(R.string.home_rows_setting_help), onClick = actions.openHomeRows, modifier = modifier, end = { OpensScreen() })
        Setting.NowPlayingLook -> {
            val tip = stringResource(if (byTouch()) R.string.settings_look_tip else R.string.settings_look_tip_ok)
            LookSetting(icon, label, NowPlayingLook.entries, values.nowPlayingLook, { it.words }, actions.setNowPlayingLook, modifier, tip)
        }
        Setting.LyricsLook -> LookSetting(icon, label, LyricsLook.entries, values.lyricsLook, { it.words }, actions.setLyricsLook, modifier)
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
        Setting.Stream24Bit -> if (values.canPlay24Bit) {
            toggle(R.string.settings_stream_24_bit_help, values.prefer24Bit, actions.setPrefer24Bit)
        } else {
            shown(stringResource(R.string.settings_stream_24_bit_unavailable))
        }
        Setting.MatchOutput -> toggle(R.string.settings_match_output_help, values.matchOutput, actions.setMatchOutput)
        Setting.HighSampleRates -> toggle(R.string.settings_high_sample_rates_help, values.highSampleRates == true, actions.setHighSampleRates)
        Setting.SignedInAs -> shown(detailsLine(values.displayName.takeIf { it != values.session.username }, values.session.username))
        Setting.SwitchAccount -> opens(actions.switchAccount)
        Setting.AutoSignIn -> toggle(R.string.settings_auto_sign_in_help, values.autoSignIn, actions.setAutoSignIn)
        Setting.Server ->
            shown(values.session.server?.let { detailsLine(it.name, it.serverVersion) } ?: "–")
        Setting.ServerAddress -> ServerAddressRow(values, actions, modifier)
        Setting.ClientCertificate -> ClientCertificateRow(values.clientCertificate, values.certificateWanted, actions.chooseCertificate, actions.removeCertificate, modifier)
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
        Setting.ReportProblem -> opens(actions.reportProblem)
        Setting.RecordTouches -> toggle(R.string.settings_record_touches_help, values.recordTouches == true, actions.setRecordTouches)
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
        Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            CasaTextField(
                state = edit.text,
                focusRequester = edit.focus,
                placeholder = if (voice.listening) stringResource(R.string.voice_listening) else null,
                onImeAction = edit.confirm,
                textStyle = CasaType.caption,
                modifier = Modifier.weight(1f).typedIn(),
            )
            SaveButton(edit, gap = CasaSpace.control)
        }
        VoiceButton(voice, contentDescription = stringResource(R.string.settings_speaker_name_by_voice), fieldFocus = edit.focus)
    }
    edit.note()
}

@Composable
private fun SpeakerDelayRow(delayMs: Int, onStep: (up: Boolean) -> Unit, modifier: Modifier) = SettingStepRow(
    icon = Setting.SpeakerDelay.icon,
    label = stringResource(Setting.SpeakerDelay.label),
    help = stringResource(R.string.settings_speaker_delay_help),
    value = stringResource(R.string.settings_speaker_delay_value, delayMs),
    less = stringResource(R.string.settings_speaker_delay_less),
    more = stringResource(R.string.settings_speaker_delay_more),
    onStep = onStep,
    modifier = modifier,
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
                fieldModifier = Modifier.typedIn(),
                besideField = { SaveButton(edit, gap = CasaSpace.medium) },
                underField = edit.note,
            )
        },
        modifier = modifier,
    )
}

/* With no certificate yet, and a chooser to get one from, the row itself asks for it. */
@Composable
internal fun ClientCertificateRow(certificate: String?, wanted: Boolean, onChoose: (() -> Unit)?, onRemove: () -> Unit, modifier: Modifier = Modifier) {
    val refusal = RowNote(stringResource(certificateMessage(canChoose = onChoose != null)), isError = true).takeIf { wanted }
    val firstFocus = remember { FocusRequester() }
    SettingChoices(
        icon = Setting.ClientCertificate.icon,
        label = stringResource(Setting.ClientCertificate.label),
        firstFocus = firstFocus,
        modifier = modifier,
        detail = certificate,
        note = refusal,
        instead = (onChoose ?: {}).takeIf { certificate == null },
    ) { close ->
        onChoose?.let { choose ->
            SettingRow(
                icon = AppIcons.Certificate,
                label = stringResource(R.string.settings_client_certificate_change),
                onClick = {
                    close()
                    choose()
                },
                modifier = Modifier.focusRequester(firstFocus),
            )
        }
        SettingRow(
            icon = AppIcons.Remove,
            label = stringResource(R.string.settings_client_certificate_remove),
            onClick = {
                close()
                onRemove()
            },
            modifier = if (onChoose == null) Modifier.focusRequester(firstFocus) else Modifier,
        )
    }
}

/* The account in use is not among them: Sign out removes that one. */
@Composable
private fun RemoveAccountRow(accounts: AccountsViewModel.Ui, onRemove: (String) -> Unit, modifier: Modifier) {
    val firstFocus = remember { FocusRequester() }
    SettingChoices(Setting.RemoveAccount.icon, stringResource(Setting.RemoveAccount.label), firstFocus, modifier) { close ->
        ComingRows(accounts.removable, key = { it.id }, gap = 0.dp) { account ->
            ConfirmedRow(
                icon = AppIcons.Person,
                label = account.name,
                detail = account.host.takeIf { accounts.severalServers },
                question = stringResource(R.string.settings_remove_account_confirm, account.name),
                help = stringResource(R.string.settings_remove_account_confirm_help),
                onConfirmed = {
                    close()
                    onRemove(account.id)
                },
                modifier = if (account.id == accounts.removable.firstOrNull()?.id) Modifier.focusRequester(firstFocus) else Modifier,
            )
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
    icon: AppIcon,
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
    lyricsLook = LyricsLook.CLASSIC,
    libraryLook = LibraryLook.STANDARD,
    openNowPlayingOnPlay = true,
    showNowPlayingWhenIdle = false,
    showVolumeInPlayer = true,
    controlsStay = ControlsStay.SECONDS_3,
    showLyrics = true,
    reduceEffects = false,
    useAsSpeaker = true,
    matchOutput = true,
    streamFormat = StreamFormat.FLAC,
    prefer24Bit = true,
    canPlay24Bit = true,
    speakerDelayMs = 120,
    autoSignIn = true,
    appVersion = "0.1.0",
    releases = ReleaseChecks(daily = true, note = R.string.settings_check_up_to_date),
    controlsForOtherSpeakers = true,
    recordTouches = false,
    highSampleRates = false,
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
    setLyricsLook = {},
    setLibraryLook = {},
    setOpenNowPlayingOnPlay = {},
    setShowNowPlayingWhenIdle = {},
    setShowVolumeInPlayer = {},
    setControlsForOtherSpeakers = {},
    setControlsStay = {},
    setShowLyrics = {},
    setReduceEffects = {},
    setUseAsSpeaker = {},
    setMatchOutput = {},
    setHighSampleRates = {},
    setStreamFormat = {},
    setPrefer24Bit = {},
    stepSpeakerDelay = {},
    switchAccount = {},
    setAutoSignIn = {},
    openLicences = {},
    openDiagnostics = {},
    reportProblem = {},
    removeCertificate = {},
    chooseCertificate = {},
    openHomeRows = {},
    openReleaseNotes = {},
    setCheckForReleases = {},
    checkNow = {},
    setRecordTouches = {},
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
