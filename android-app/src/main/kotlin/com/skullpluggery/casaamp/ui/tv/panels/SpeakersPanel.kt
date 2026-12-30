package com.skullpluggery.casaamp.ui.tv.panels

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.model.PlaybackState
import com.skullpluggery.casaamp.core.model.Player
import com.skullpluggery.casaamp.core.party.PartyCode
import com.skullpluggery.casaamp.core.playback.GroupChoice
import com.skullpluggery.casaamp.core.playback.Membership
import com.skullpluggery.casaamp.core.playback.SpeakerGroup
import com.skullpluggery.casaamp.core.playback.SpeakerRow
import com.skullpluggery.casaamp.core.playback.SpeakerStatus
import com.skullpluggery.casaamp.core.players.ChannelSetting
import com.skullpluggery.casaamp.core.players.CrossfadeLength
import com.skullpluggery.casaamp.core.players.OutputChannels
import com.skullpluggery.casaamp.core.players.SettingsOffer
import com.skullpluggery.casaamp.core.players.SoundSettings
import com.skullpluggery.casaamp.core.tags.PlayTag
import com.skullpluggery.casaamp.core.tags.encodePlayTag
import com.skullpluggery.casaamp.theme.AppIcon
import com.skullpluggery.casaamp.theme.AppIcons
import com.skullpluggery.casaamp.theme.CasaMotion
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.theme.LocalEffects
import com.skullpluggery.casaamp.ui.common.CasaIcon
import com.skullpluggery.casaamp.ui.common.CasaIconButton
import com.skullpluggery.casaamp.ui.common.CasaPill
import com.skullpluggery.casaamp.ui.common.CasaSurface
import com.skullpluggery.casaamp.ui.common.ComingBeside
import com.skullpluggery.casaamp.ui.common.ComingRows
import com.skullpluggery.casaamp.ui.common.ExpandableRow
import com.skullpluggery.casaamp.ui.common.ExpandableRowHeight
import com.skullpluggery.casaamp.ui.common.LocalWindowLayout
import com.skullpluggery.casaamp.ui.common.MarqueeText
import com.skullpluggery.casaamp.ui.common.OpenSpeakerSettings
import com.skullpluggery.casaamp.ui.common.PlaybackMessage
import com.skullpluggery.casaamp.ui.common.ThisTvRow
import com.skullpluggery.casaamp.ui.common.TouchTarget
import com.skullpluggery.casaamp.ui.common.WindowLayout
import com.skullpluggery.casaamp.ui.common.lastOf
import com.skullpluggery.casaamp.ui.common.playPauseFace
import com.skullpluggery.casaamp.ui.common.rememberMarqueeGroup
import com.skullpluggery.casaamp.ui.common.showsPointerControls
import com.skullpluggery.casaamp.ui.common.stopLabel
import com.skullpluggery.casaamp.ui.common.theme.CasaAmpTheme
import com.skullpluggery.casaamp.ui.common.theme.CasaFocus
import com.skullpluggery.casaamp.ui.common.theme.tryRequestFocus
import com.skullpluggery.casaamp.ui.tv.nav.PageChange
import com.skullpluggery.casaamp.ui.tv.nav.PageWay
import com.skullpluggery.casaamp.ui.tv.nav.transform
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNotNull

internal const val VOLUME_STEP = 5
internal const val VOLUME_REPEAT_MILLIS = 150L
private const val MAX_VOLUME = 100f
private const val GROUP = "group"
private const val GROUP_VOLUME = "group-volume"
private const val THIS_DEVICE = "this-device"

/* A speaker stands in the list and again among the choices. */
private fun choiceKey(choice: GroupChoice) = "choice:${choice.player.playerId}"
private val rowGap = CasaSpace.small
private val partGap = CasaSpace.small
private val speakerIconSize = 28.dp
private val controlSize = 40.dp
private val controlIconSize = 20.dp
private val pillIconSize = 18.dp
private val touchIconSize = 24.dp
private val levelTrackHeight = 4.dp
private val levelTrackHeightDragged = 12.dp

/* A second for the length of a panel. Slower than this a finger means the level. */
private val swipeSpeed = 600.dp
private val levelNumberWidth = 32.dp
private val levelBesideButtonFrom = 480.dp

class SpeakerActions(
    val select: (String) -> Unit,
    val changeVolume: (String, Int) -> Unit,
    val stepGroupVolume: (up: Boolean) -> Unit,
    val toggleMuted: (String) -> Unit,
    val toggleGroup: (leaderId: String, choice: GroupChoice) -> Unit,
    val moveQueueTo: (String) -> Unit,
    val retryThisTv: () -> Unit,
    val playPause: (String) -> Unit,
    val stop: (String) -> Unit,
    val openSettings: (String) -> Unit,
    val closeSettings: () -> Unit,
    val rename: (String, String) -> Boolean,
    val setChannels: (String, OutputChannels) -> Unit,
    val setNormalization: (String, Boolean) -> Unit,
    val setCrossfade: (String, Boolean) -> Unit,
    val stepCrossfadeLength: (String, longer: Boolean) -> Unit,
    val showParty: (Boolean) -> Unit,
    /* Null where no tag can be written. */
    val writeTag: ((Player) -> Unit)? = null,
)

/* The speaker whose settings show in place of the list; null where it is gone or the settings are not offered any more. */
internal fun settingsShownFor(speakers: List<SpeakerRow>, offer: SettingsOffer, open: OpenSpeakerSettings?): SpeakerRow? =
    speakers.firstOrNull { it.player.playerId == open?.playerId && offer.isFor(it.player.playerId) }

/* Whether closed rows show their level: all of them or none. In a narrow panel the button to play and pause has its room; a
   row with nothing to play has no button and still goes without, as its neighbors do. */
internal fun rowsShowLevel(layout: WindowLayout): Boolean = layout.panelWidth >= levelBesideButtonFrom

/* Whether a change of the selected speaker's or its group's volume shows in the list itself. */
internal fun showsSelectedLevel(rowsShowIt: Boolean, expandedId: String?, speakers: List<SpeakerRow>, group: SpeakerGroup?): Boolean =
    rowsShowIt || group?.volume != null || speakers.any { it.selected && it.player.playerId == expandedId }

internal sealed interface SpeakersPage {
    data object List : SpeakersPage
    data object Party : SpeakersPage
    data class Settings(val playerId: String) : SpeakersPage
}

internal fun speakersPage(party: PartyCode?, configured: SpeakerRow?): SpeakersPage = when {
    party != null -> SpeakersPage.Party
    configured != null -> SpeakersPage.Settings(configured.player.playerId)
    else -> SpeakersPage.List
}

@Composable
fun SpeakersPanel(
    visible: Boolean,
    loaded: Boolean,
    speakers: List<SpeakerRow>,
    thisTv: ThisTvRow?,
    group: SpeakerGroup?,
    settingsOffer: SettingsOffer,
    openSettings: OpenSpeakerSettings?,
    partyOffered: Boolean,
    party: PartyCode?,
    message: PlaybackMessage?,
    actions: SpeakerActions,
    onClose: () -> Unit,
    onLevelShown: (Boolean) -> Unit = {},
) {
    val configured = settingsShownFor(speakers, settingsOffer, openSettings)
    val partyFocus = remember { FocusRequester() }
    val page = speakersPage(party, configured)
    val pages = updateTransition(page, label = "speakersPages")
    /* A page on its way out still shows what it had. */
    val shownParty = lastOf(party)
    val shownRow = lastOf(configured)
    val shownSettings = lastOf(openSettings)
    val title: @Composable (SpeakersPage) -> String = {
        stringResource(
            when (it) {
                SpeakersPage.Party -> R.string.party_title
                is SpeakersPage.Settings -> R.string.nav_settings
                SpeakersPage.List -> R.string.action_speakers
            },
        )
    }
    val back = { if (page == SpeakersPage.Party) actions.showParty(false) else actions.closeSettings() }
    SidePanel(
        visible = visible,
        title = title(page),
        words = {
            pages.PanelPages(SpeakersPage.List) { shown, _ ->
                PanelWords(
                    title = title(shown),
                    subtitle = when (shown) {
                        SpeakersPage.Party -> (shownParty as? PartyCode.Ready)?.speakerName
                        is SpeakersPage.Settings -> shownRow?.player?.name
                        SpeakersPage.List -> null
                    },
                )
            }
        },
        message = message,
        onClose = onClose,
        action = {
            pages.PanelPageButtons { shown ->
                when {
                    shown != SpeakersPage.List -> if (showsPointerControls()) CasaIconButton(AppIcons.Back, stringResource(R.string.action_back), back, TouchTarget, touchIconSize)
                    partyOffered -> CasaPill(
                        text = stringResource(R.string.party_title),
                        onClick = { actions.showParty(true) },
                        modifier = Modifier.focusRequester(partyFocus).heightIn(min = if (LocalWindowLayout.current.television) Dp.Unspecified else TouchTarget),
                    )
                }
            }
        },
    ) {
        DisposableEffect(actions) {
            onDispose {
                actions.closeSettings()
                actions.showParty(false)
            }
        }
        BackHandler(enabled = page != SpeakersPage.List, onBack = back)
        var lastConfigured by remember { mutableStateOf<String?>(null) }
        var fromParty by remember { mutableStateOf(false) }
        LaunchedEffect(page) {
            if (page is SpeakersPage.Settings) lastConfigured = page.playerId
            if (page != SpeakersPage.List) fromParty = page == SpeakersPage.Party
        }
        pages.PanelPages(SpeakersPage.List, Modifier.weight(1f, fill = false)) { shown, inFront ->
            Column {
                when (shown) {
                    SpeakersPage.Party -> shownParty?.let { PartyContent(it, inFront) }
                    SpeakersPage.List -> SpeakersContent(
                        inFront = inFront,
                        loaded = loaded,
                        speakers = speakers,
                        thisTv = thisTv,
                        group = group,
                        settingsOffer = settingsOffer,
                        startAt = lastConfigured,
                        takeFocus = { fromParty && partyFocus.tryRequestFocus() },
                        actions = actions,
                        onLevelShown = onLevelShown,
                    )
                    is SpeakersPage.Settings -> shownRow?.let { row ->
                        val id = shown.playerId
                        SpeakerSettingsContent(
                            inFront = inFront,
                            name = row.player.name,
                            all = settingsOffer.all,
                            channels = shownSettings?.channels,
                            sound = SoundRows(
                                settings = shownSettings?.sound,
                                crossfades = shownSettings?.crossfades,
                                leader = (row.status as? SpeakerStatus.Grouped)?.leaderName,
                                normalize = { actions.setNormalization(id, it) },
                                crossfade = { actions.setCrossfade(id, it) },
                                stepLength = { actions.stepCrossfadeLength(id, it) },
                            ),
                            onRename = { actions.rename(id, it) },
                            onChannels = { actions.setChannels(id, it) },
                        )
                    }
                }
            }
        }
    }
}

private enum class ListPhase { Loading, Empty, Rows }

@Composable
private fun ColumnScope.SpeakersContent(
    inFront: Boolean,
    loaded: Boolean,
    speakers: List<SpeakerRow>,
    thisTv: ThisTvRow?,
    group: SpeakerGroup?,
    settingsOffer: SettingsOffer,
    startAt: String?,
    takeFocus: () -> Boolean,
    actions: SpeakerActions,
    onLevelShown: (Boolean) -> Unit,
) {
    val latest by rememberUpdatedState(speakers)
    val messageFocus = remember { FocusRequester() }
    val thisTvFocus = remember { FocusRequester() }
    val rowFocus = remember { mutableMapOf<String, FocusRequester>() }
    val focusOf = { id: String -> rowFocus.getOrPut(id) { FocusRequester() } }
    var expandedId by remember { mutableStateOf<String?>(null) }
    var focusedRow by remember { mutableStateOf<String?>(null) }
    val empty = speakers.isEmpty() && thisTv == null
    val phase = when {
        !empty -> ListPhase.Rows
        loaded -> ListPhase.Empty
        else -> ListPhase.Loading
    }
    val levelShown = showsSelectedLevel(rowsShowLevel(LocalWindowLayout.current), expandedId, speakers, group)
    DisposableEffect(levelShown) {
        onLevelShown(levelShown)
        onDispose { onLevelShown(false) }
    }
    val focusSelected = {
        val target = latest.firstOrNull { it.selected } ?: latest.firstOrNull()
        when {
            target != null -> focusOf(target.player.playerId).requestFocus()
            empty -> messageFocus.requestFocus()
            else -> thisTvFocus.requestFocus()
        }
    }

    LaunchedEffect(phase, inFront) {
        if (!inFront || takeFocus()) return@LaunchedEffect
        if (startAt != null && latest.any { it.player.playerId == startAt }) focusOf(startAt).requestFocus() else focusSelected()
    }

    /* A row goes while it has focus when the selected speaker takes itself out of the group, another app regroups, or the speaker
       is gone from the server. */
    val rowKeys = listOfNotNull(THIS_DEVICE.takeIf { thisTv != null }, GROUP_VOLUME.takeIf { group?.volume != null }) +
        speakers.map { it.player.playerId } + group?.choices.orEmpty().map { choiceKey(it) }
    LaunchedEffect(rowKeys) {
        if (inFront && focusedRow != null && focusedRow !in rowKeys) focusSelected()
    }
    val watched = { key: String -> Modifier.onFocusChanged { if (it.hasFocus) focusedRow = key } }

    AnimatedContent(
        targetState = phase,
        modifier = Modifier.weight(1f, fill = false),
        transitionSpec = { PageChange.Fade.transform(PageWay.Forward) using null },
        label = "speakersList",
    ) { shown ->
        val focus = if (shown == phase) messageFocus else remember { FocusRequester() }
        when (shown) {
            ListPhase.Loading -> PanelLoading(focus)
            ListPhase.Empty -> PanelMessage(text = stringResource(R.string.speakers_none), focus = focus)
            ListPhase.Rows -> {
                val scroll = rememberScrollState()
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .fadingEdges(top = scroll.canScrollBackward, bottom = scroll.canScrollForward)
                        .verticalScroll(scroll)
                        .padding(start = CasaSpace.small, end = CasaSpace.small, bottom = CasaSpace.small),
                ) {
                    ComingRows(listOfNotNull(thisTv), key = { THIS_DEVICE }, gap = rowGap) { row ->
                        ThisTvCard(row = row, rowFocus = thisTvFocus, onRetry = actions.retryThisTv, modifier = watched(THIS_DEVICE))
                    }
                    ComingRows(speakers, key = { it.player.playerId }, gap = rowGap, rowModifier = { Modifier.staysShown() }) { entry ->
                        val id = entry.player.playerId
                        SpeakerCard(
                            entry = entry,
                            rowFocus = focusOf(id),
                            expanded = expandedId == id,
                            onExpandedChange = { open ->
                                if (open) expandedId = id else if (expandedId == id) expandedId = null
                            },
                            inFront = inFront,
                            settingsOffer = settingsOffer,
                            actions = actions,
                            modifier = watched(id),
                        )
                    }
                    ComingRows(listOfNotNull(group), key = { GROUP }, gap = rowGap) { GroupTitle(leaderName = it.leader.name) }
                    ComingRows(listOfNotNull(group?.volume), key = { GROUP_VOLUME }, gap = rowGap, rowModifier = { Modifier.staysShown() }) { level ->
                        GroupVolume(level = level, onStep = actions.stepGroupVolume, modifier = watched(GROUP_VOLUME))
                    }
                    val leader = lastOf(group?.leader)
                    ComingRows(group?.choices.orEmpty(), key = { it.player.playerId }, gap = rowGap, rowModifier = { Modifier.staysShown() }) { choice ->
                        leader?.let {
                            GroupChoiceCard(
                                choice = choice,
                                leaderName = it.name,
                                onToggle = { actions.toggleGroup(it.playerId, choice) },
                                modifier = watched(choiceKey(choice)),
                            )
                        }
                    }
                }
            }
        }
    }
}

/* For a row of the list: what appears or goes above it moves it, and opening makes it larger. While it has focus the list
   then follows, so that all of it shows, clear of the fade at the edges. A scroll itself does not count: it moves the list,
   not the row in it. */
@Composable
private fun Modifier.staysShown(): Modifier {
    val requester = remember { BringIntoViewRequester() }
    val edge = with(LocalDensity.current) { fadeLength.toPx() }
    var focused by remember { mutableStateOf(false) }
    var size by remember { mutableStateOf(IntSize.Zero) }
    var top by remember { mutableStateOf<Float?>(null) }
    LaunchedEffect(requester, edge) {
        snapshotFlow { top?.to(size) }.filterNotNull().drop(1).collectLatest {
            if (focused) requester.bringIntoView(Rect(0f, -edge, size.width.toFloat(), size.height + edge))
        }
    }
    return this
        .onFocusChanged { focused = it.hasFocus }
        .bringIntoViewRequester(requester)
        .onPlaced {
            size = it.size
            top = it.positionInParent().y
        }
}

@Composable
private fun SpeakerCard(
    entry: SpeakerRow,
    rowFocus: FocusRequester,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    inFront: Boolean,
    settingsOffer: SettingsOffer,
    actions: SpeakerActions,
    modifier: Modifier = Modifier,
) {
    val player = entry.player
    val id = player.playerId
    val volumeDownFocus = remember { FocusRequester() }
    val controls = remember { RowControls(rowFocus) }
    /* The server stops a speaker by itself once it has been paused for a while: Stop then stays until the row has its focus. */
    var stopFocused by remember { mutableStateOf(false) }
    val showsStop = entry.stops != null || stopFocused
    LaunchedEffect(entry.stops) { if (entry.stops == null && stopFocused) rowFocus.requestFocus() }
    val writeTag = actions.writeTag?.takeIf { encodePlayTag(PlayTag(speaker = id)) != null }

    ExpandableRow(
        expanded = expanded,
        onExpandedChange = onExpandedChange,
        canExpand = player.available,
        onClick = { if (player.available) actions.select(id) },
        rowFocus = rowFocus,
        firstActionFocus = volumeDownFocus,
        inFront = inFront,
        modifier = modifier,
        rowModifier = Modifier.focusProperties { right = controls.first(entry) },
        actions = {
            Column(
                modifier = Modifier.padding(CasaSpace.small),
                verticalArrangement = Arrangement.spacedBy(CasaSpace.small),
            ) {
                VolumeControls(
                    level = player.volumeLevel,
                    muted = player.volumeMuted == true,
                    onStep = { up -> actions.changeVolume(id, if (up) VOLUME_STEP else -VOLUME_STEP) },
                    onToggleMuted = { actions.toggleMuted(id) },
                    onChange = { by -> actions.changeVolume(id, by) },
                    firstModifier = Modifier.focusRequester(volumeDownFocus).focusProperties { left = rowFocus },
                )
                if (showsStop || entry.canReceiveQueue || settingsOffer.isFor(id) || writeTag != null) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(CasaSpace.small),
                        verticalArrangement = Arrangement.spacedBy(CasaSpace.small),
                    ) {
                        if (showsStop) {
                            SpeakerAction(stopLabel(entry.stops), AppIcons.Stop, rowFocus, Modifier.onFocusChanged { stopFocused = it.isFocused }) {
                                rowFocus.requestFocus()
                                actions.stop(id)
                            }
                        }
                        if (entry.canReceiveQueue) {
                            SpeakerAction(R.string.speaker_move_here, AppIcons.MoveHere, rowFocus) {
                                rowFocus.requestFocus()
                                actions.moveQueueTo(id)
                            }
                        }
                        if (settingsOffer.isFor(id)) {
                            SpeakerAction(R.string.nav_settings, AppIcons.Settings, rowFocus) { actions.openSettings(id) }
                        }
                        writeTag?.let { write ->
                            SpeakerAction(R.string.action_write_tag, AppIcons.Tag, rowFocus) { write(player) }
                        }
                    }
                }
            }
        },
    ) { rowFocused ->
        SpeakerRowContent(
            entry = entry,
            expanded = expanded,
            focused = rowFocused,
            controls = controls,
            onPlayPause = { actions.playPause(id) },
            onExpand = { onExpandedChange(!expanded) },
        )
    }
}

/* The buttons in a speaker's row, with a remote: Right goes from the row to the first of them and on, Left back. Set by hand:
   they stand within the row, where a search to the right does not look. */
private class RowControls(val row: FocusRequester) {
    val playPause = FocusRequester()
    val expand = FocusRequester()

    fun first(entry: SpeakerRow): FocusRequester = when {
        entry.canPlayPause -> playPause
        entry.player.available -> expand
        else -> FocusRequester.Cancel
    }
}

/* One that goes while it has focus stays until the row has taken that. */
@Composable
private fun RowControl(shown: Boolean, icon: AppIcon, label: String, rowFocus: FocusRequester, onClick: () -> Unit, modifier: Modifier = Modifier) {
    var focused by remember { mutableStateOf(false) }
    LaunchedEffect(shown) { if (!shown && focused) rowFocus.requestFocus() }
    val face = lastOf(icon.takeIf { shown }) ?: icon
    ComingBeside(visible = shown || focused, gap = partGap) {
        CasaSurface(
            onClick = { if (shown) onClick() },
            modifier = modifier.onFocusChanged { focused = it.isFocused }.size(volumeButtonSize(LocalWindowLayout.current)),
            shape = ClickableSurfaceDefaults.shape(CasaTheme.shapes.pill),
            colors = CasaFocus.colors(container = Color.Transparent),
            border = CasaFocus.border(CasaTheme.shapes.pill),
            scale = CasaFocus.scale,
        ) {
            CasaIcon(icon = face, contentDescription = label, modifier = Modifier.size(touchIconSize).align(Alignment.Center))
        }
    }
}

@StringRes
private fun playPauseLabel(entry: SpeakerRow): Int = playPauseFace(entry.isPlaying, entry.showsStarting).second

private fun playPauseIcon(entry: SpeakerRow): AppIcon = playPauseFace(entry.isPlaying, entry.showsStarting).first

@Composable
private fun SpeakerAction(@StringRes label: Int, icon: AppIcon, rowFocus: FocusRequester, modifier: Modifier = Modifier, onClick: () -> Unit) = CasaPill(
    text = stringResource(label),
    onClick = onClick,
    modifier = modifier.leftOr(rowFocus).heightIn(min = if (LocalWindowLayout.current.television) Dp.Unspecified else TouchTarget),
    style = CasaType.caption,
    icon = icon,
)

@Composable
private fun GroupTitle(leaderName: String) {
    Column(modifier = Modifier.padding(start = CasaSpace.small, end = CasaSpace.small, top = CasaSpace.medium)) {
        Text(text = stringResource(R.string.speaker_group_title), style = CasaType.rowTitle, color = CasaTheme.colors.text, maxLines = 1)
        Text(
            text = stringResource(R.string.speaker_group_with, leaderName),
            style = CasaType.caption,
            color = CasaTheme.colors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun GroupVolume(level: Int, onStep: (up: Boolean) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier = modifier.padding(CasaSpace.small), verticalArrangement = Arrangement.spacedBy(CasaSpace.small)) {
        Text(text = stringResource(R.string.speaker_group_volume), style = CasaType.body, color = CasaTheme.colors.text)
        VolumeControls(level = level, muted = false, onStep = onStep)
    }
}

@Composable
private fun GroupChoiceCard(choice: GroupChoice, leaderName: String, onToggle: () -> Unit, modifier: Modifier = Modifier) {
    val player = choice.player
    var focused by remember { mutableStateOf(false) }
    CasaSurface(
        onClick = onToggle,
        modifier = modifier.onFocusChanged { focused = it.isFocused }.fillMaxWidth().height(ExpandableRowHeight),
        shape = ClickableSurfaceDefaults.shape(CasaTheme.shapes.card),
        colors = CasaFocus.colors(container = Color.Transparent),
        border = CasaFocus.border(CasaTheme.shapes.card),
        scale = CasaFocus.wideScale,
    ) {
        Row(
            modifier = Modifier.fillMaxSize().padding(horizontal = CasaSpace.small),
            horizontalArrangement = Arrangement.spacedBy(CasaSpace.control),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Crossfade(choice.membership, animationSpec = CasaMotion.pageFades, label = "membership") { membership ->
                CasaIcon(
                    icon = when (membership) {
                        Membership.IN, Membership.FIXED -> AppIcons.Checked
                        Membership.OUT -> AppIcons.Unchecked
                        Membership.JOINING, Membership.LEAVING -> AppIcons.Changing
                    },
                    contentDescription = null,
                    tint = when (membership) {
                        Membership.IN -> CasaTheme.colors.accent
                        Membership.OUT -> LocalContentColor.current
                        Membership.FIXED, Membership.JOINING, Membership.LEAVING -> CasaTheme.colors.textTertiary
                    },
                    modifier = Modifier.size(speakerIconSize),
                )
            }
            SpeakerLabels(name = player.name, status = membershipText(choice, leaderName), available = player.available, isOwn = choice.isOwn, focused = focused)
        }
    }
}

@Composable
private fun membershipText(choice: GroupChoice, leaderName: String): String = when (choice.membership) {
    Membership.JOINING -> stringResource(R.string.speaker_group_adding)
    Membership.LEAVING -> stringResource(R.string.speaker_group_removing)
    Membership.FIXED -> stringResource(R.string.speaker_group_fixed)
    Membership.IN -> if (choice.player.available && choice.status != SpeakerStatus.SilentHere) stringResource(R.string.speaker_grouped_with, leaderName) else speakerStatus(choice.status)
    Membership.OUT -> speakerStatus(choice.status)
}

/* This TV before the server lists its player, or when it cannot be one: shown dimmed with its state,
   never selected or expanded; OK retries its connection. Its reason can run to a few lines, so the
   row grows with it. */
@Composable
private fun ThisTvCard(row: ThisTvRow, rowFocus: FocusRequester, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    var focused by remember { mutableStateOf(false) }
    CasaSurface(
        onClick = onRetry,
        modifier = modifier
            .onFocusChanged { focused = it.isFocused }
            .fillMaxWidth()
            .focusRequester(rowFocus),
        shape = ClickableSurfaceDefaults.shape(CasaTheme.shapes.card),
        colors = CasaFocus.colors(container = Color.Transparent),
        border = CasaFocus.border(CasaTheme.shapes.card),
        scale = CasaFocus.wideScale,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = ExpandableRowHeight)
                .padding(CasaSpace.small),
            horizontalArrangement = Arrangement.spacedBy(CasaSpace.control),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SpeakerIcon(group = false, selected = false, tint = CasaTheme.colors.textTertiary)
            SpeakerLabels(name = row.name, status = stringResource(row.status), available = false, isOwn = true, focused = focused, statusLines = Int.MAX_VALUE)
        }
    }
}

@Composable
private fun SpeakerIcon(group: Boolean, selected: Boolean, tint: Color) {
    CasaIcon(
        icon = when {
            group -> if (selected) AppIcons.SpeakerGroupSelected else AppIcons.SpeakerGroup
            else -> if (selected) AppIcons.SpeakerSelected else AppIcons.Speaker
        },
        contentDescription = null,
        tint = tint,
        modifier = Modifier.size(speakerIconSize),
    )
}

@Composable
private fun RowScope.SpeakerLabels(name: String, status: String, available: Boolean, isOwn: Boolean, focused: Boolean, modifier: Modifier = Modifier, statusLines: Int = 1, followerCount: Int = 0) {
    val marquee = rememberMarqueeGroup(round = name.takeIf { focused })
    Column(modifier = modifier.weight(1f)) {
        MarqueeText(
            text = name,
            style = CasaType.body,
            group = marquee,
            color = if (available) CasaTheme.colors.text else CasaTheme.colors.textTertiary,
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(CasaSpace.small),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = if (isOwn) stringResource(R.string.speaker_own_status, status) else status,
                style = CasaType.caption,
                color = if (available) CasaTheme.colors.textSecondary else CasaTheme.colors.textTertiary,
                maxLines = statusLines,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            if (followerCount > 0) FollowersTag(followerCount, available)
        }
    }
}

@Composable
internal fun FollowersTag(count: Int, available: Boolean) {
    val description = pluralStringResource(R.plurals.speaker_followers, count, count)
    SpeakerTag(
        text = stringResource(R.string.speaker_followers_short, count),
        available = available,
        modifier = Modifier.semantics { contentDescription = description },
    )
}

@Composable
private fun SpeakerTag(text: String, available: Boolean, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = CasaType.badge,
        color = if (available) CasaTheme.colors.textSecondary else CasaTheme.colors.textTertiary,
        maxLines = 1,
        modifier = modifier
            .background(CasaTheme.colors.track, CasaTheme.shapes.pill)
            .padding(horizontal = CasaSpace.small),
    )
}

@Composable
private fun SpeakerRowContent(
    entry: SpeakerRow,
    expanded: Boolean,
    focused: Boolean,
    controls: RowControls,
    onPlayPause: () -> Unit,
    onExpand: () -> Unit,
) {
    val player = entry.player
    Row(modifier = Modifier.fillMaxSize().padding(horizontal = CasaSpace.small), verticalAlignment = Alignment.CenterVertically) {
        SpeakerIcon(
            group = entry.followerCount > 0,
            selected = entry.selected,
            tint = when {
                !player.available -> CasaTheme.colors.textTertiary
                entry.selected -> CasaTheme.colors.accent
                else -> LocalContentColor.current
            },
        )
        SpeakerLabels(name = player.name, status = speakerStatus(entry.status), available = player.available, isOwn = entry.isOwn, focused = focused, followerCount = entry.followerCount, modifier = Modifier.padding(start = CasaSpace.control, end = CasaSpace.control - partGap))
        Row(verticalAlignment = Alignment.CenterVertically) {
            /* First, so that it takes room from this row's name alone and the levels stay under each other. */
            ComingBeside(visible = entry.selected, gap = partGap) {
                CasaIcon(
                    icon = AppIcons.Check,
                    contentDescription = stringResource(R.string.speaker_selected),
                    tint = CasaTheme.colors.accent,
                    modifier = Modifier.size(controlIconSize),
                )
            }
            RowControl(
                shown = entry.canPlayPause,
                icon = playPauseIcon(entry),
                label = stringResource(playPauseLabel(entry)),
                rowFocus = controls.row,
                onClick = onPlayPause,
                modifier = Modifier.focusRequester(controls.playPause).focusProperties {
                    left = controls.row
                    right = if (player.available) controls.expand else FocusRequester.Cancel
                },
            )
            ComingBeside(visible = player.available && !expanded && rowsShowLevel(LocalWindowLayout.current), gap = partGap) {
                CompactVolume(level = player.volumeLevel, muted = player.volumeMuted == true)
            }
            RowControl(
                shown = player.available,
                icon = if (expanded) AppIcons.Collapse else AppIcons.Expand,
                label = stringResource(R.string.action_more),
                rowFocus = controls.row,
                onClick = onExpand,
                modifier = Modifier.focusRequester(controls.expand).focusProperties {
                    left = if (entry.canPlayPause) controls.playPause else controls.row
                    right = FocusRequester.Cancel
                },
            )
        }
    }
}

@Composable
internal fun CompactVolume(level: Int?, muted: Boolean, style: TextStyle = CasaType.timecode) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(CasaSpace.small),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CasaIcon(
            icon = if (muted) AppIcons.Muted else AppIcons.Volume,
            contentDescription = stringResource(if (muted) R.string.speaker_muted else R.string.speaker_volume),
            tint = if (muted) CasaTheme.colors.error else CasaTheme.colors.textTertiary,
            modifier = Modifier.size(pillIconSize),
        )
        Text(
            text = level?.toString() ?: "–",
            style = style,
            color = if (muted) CasaTheme.colors.textTertiary else CasaTheme.colors.textSecondary,
        )
    }
}

@Composable
private fun speakerStatus(status: SpeakerStatus): String = when (status) {
    is SpeakerStatus.Playing -> status.title ?: stringResource(R.string.speaker_playing)
    SpeakerStatus.Starting -> stringResource(R.string.playback_starting)
    SpeakerStatus.Paused -> stringResource(R.string.speaker_paused)
    SpeakerStatus.Idle -> stringResource(R.string.speaker_idle)
    SpeakerStatus.Unavailable -> stringResource(R.string.speaker_unavailable)
    SpeakerStatus.SilentHere -> stringResource(R.string.speaker_silent_here)
    is SpeakerStatus.Grouped -> stringResource(R.string.speaker_grouped_with, status.leaderName)
}

@Composable
private fun VolumeControls(
    level: Int?,
    muted: Boolean,
    onStep: (up: Boolean) -> Unit,
    onToggleMuted: (() -> Unit)? = null,
    onChange: ((by: Int) -> Unit)? = null,
    firstModifier: Modifier = Modifier,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(CasaSpace.small),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ControlButton(
            icon = AppIcons.Remove,
            label = R.string.speaker_volume_down,
            onClick = { onStep(false) },
            repeats = true,
            modifier = firstModifier,
        )
        VolumeLevel(level = level, muted = muted, onChange = onChange, modifier = Modifier.weight(1f))
        ControlButton(
            icon = AppIcons.Add,
            label = R.string.speaker_volume_up,
            onClick = { onStep(true) },
            repeats = true,
        )
        onToggleMuted?.let {
            ControlButton(
                icon = if (muted) AppIcons.Muted else AppIcons.Volume,
                label = if (muted) R.string.speaker_unmute else R.string.speaker_mute,
                onClick = it,
                tint = if (muted) CasaTheme.colors.error else null,
            )
        }
    }
}

/* A finger drags the level up or down from where it is, wherever on the bar it starts, and a tap sends it toward where that
   was. How much either can raise it is said beside `LevelDrag`. A quick swipe to the right is not for the bar: it closes the
   panel. */
@Composable
internal fun Modifier.dragsLevel(level: Int?, wholeRange: Dp = Dp.Unspecified, onChange: ((by: Int) -> Unit)?): Modifier {
    if (level == null || onChange == null || LocalWindowLayout.current.television) return this
    val latest by rememberUpdatedState(level)
    val change by rememberUpdatedState(onChange)
    return pointerInput(Unit) {
        val swipe = swipeSpeed.toPx() / 1_000
        awaitEachGesture {
            val down = awaitFirstDown()
            val start = awaitHorizontalTouchSlopOrCancellation(down.id) { moved, _ ->
                val speed = (moved.position.x - down.position.x) / (moved.uptimeMillis - down.uptimeMillis).coerceAtLeast(1)
                if (speed < swipe) moved.consume()
            }
            if (start == null) {
                val up = currentEvent.changes.firstOrNull { it.id == down.id }
                val tapped = up != null && up.changedToUp() && (up.position - down.position).getDistance() <= viewConfiguration.touchSlop
                if (tapped) levelTap(latest, down.position.x / size.width)?.let(change)
                return@awaitEachGesture
            }
            val drag = LevelDrag(latest)
            val length = if (wholeRange == Dp.Unspecified) size.width.toFloat() else wholeRange.toPx()
            horizontalDrag(start.id) { moved ->
                /* Read before it is consumed: a consumed change has none. */
                val by = moved.positionChange().x
                moved.consume()
                drag.move(by / length, moved.uptimeMillis)?.let(change)
            }
            drag.end()?.let(change)
        }
    }
}

@Composable
internal fun LevelBar(level: Int?, muted: Boolean, modifier: Modifier = Modifier, height: Dp = levelTrackHeight) {
    val filled by animateFloatAsState(((level ?: 0) / MAX_VOLUME).coerceIn(0f, 1f), if (LocalEffects.current.motion) CasaMotion.switchMoves else snap(), label = "level")
    Box(modifier = modifier.height(height).background(CasaTheme.colors.track, CasaTheme.shapes.pill)) {
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .fillMaxWidth(filled)
                .background(if (muted) CasaTheme.colors.textTertiary else CasaTheme.colors.text, CasaTheme.shapes.pill),
        )
    }
}

@Composable
private fun VolumeLevel(level: Int?, muted: Boolean, onChange: ((by: Int) -> Unit)? = null, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(CasaSpace.small),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val trackHeight = if (LocalWindowLayout.current.television || onChange == null) levelTrackHeight else levelTrackHeightDragged
        Box(modifier = Modifier.weight(1f).dragsLevel(level, onChange = onChange).heightIn(min = volumeButtonSize(LocalWindowLayout.current)), contentAlignment = Alignment.CenterStart) {
            LevelBar(level, muted, Modifier.fillMaxWidth(), trackHeight)
        }
        Text(
            text = level?.toString() ?: "–",
            style = CasaType.timecode,
            color = if (muted) CasaTheme.colors.textTertiary else CasaTheme.colors.textSecondary,
            textAlign = TextAlign.End,
            modifier = Modifier.widthIn(min = levelNumberWidth),
        )
    }
}

@Composable
private fun Modifier.leftOr(fallback: FocusRequester): Modifier {
    val focusManager = LocalFocusManager.current
    return onPreviewKeyEvent { event ->
        if (event.key != Key.DirectionLeft) return@onPreviewKeyEvent false
        if (event.type == KeyEventType.KeyDown && !focusManager.moveFocus(FocusDirection.Left)) fallback.requestFocus()
        true
    }
}

internal fun volumeButtonSize(layout: WindowLayout): Dp = if (layout.television) controlSize else TouchTarget

@Composable
private fun ControlButton(
    icon: AppIcon,
    @StringRes label: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    repeats: Boolean = false,
    tint: Color? = null,
) = CasaIconButton(
    icon = icon,
    contentDescription = stringResource(label),
    onClick = onClick,
    size = volumeButtonSize(LocalWindowLayout.current),
    iconSize = controlIconSize,
    modifier = modifier,
    tint = tint,
    repeatIntervalMillis = VOLUME_REPEAT_MILLIS.takeIf { repeats },
)

private val previewSpeakers = listOf(
    SpeakerRow(
        player = Player(playerId = "bedroom", name = "Bedroom", playbackState = PlaybackState.PAUSED, volumeLevel = 30),
        selected = false,
        followerCount = 0,
        canReceiveQueue = true,
        status = SpeakerStatus.Paused,
        isOwn = false,
    ),
    SpeakerRow(
        player = Player(
            playerId = "kitchen",
            name = "Kitchen",
            playbackState = PlaybackState.PLAYING,
            volumeLevel = 45,
            volumeMuted = true,
            syncedTo = "living",
        ),
        selected = false,
        followerCount = 0,
        canReceiveQueue = true,
        status = SpeakerStatus.Grouped("Living Room"),
        isOwn = false,
    ),
    SpeakerRow(
        player = Player(
            playerId = "living",
            name = "Living Room",
            playbackState = PlaybackState.PLAYING,
            volumeLevel = 60,
            groupMembers = listOf("living", "kitchen"),
        ),
        selected = true,
        followerCount = 1,
        canReceiveQueue = false,
        status = SpeakerStatus.Playing("Northern Lights"),
        isOwn = false,
    ),
    SpeakerRow(
        player = Player(playerId = "office", name = "Office", available = false),
        selected = false,
        followerCount = 0,
        canReceiveQueue = false,
        status = SpeakerStatus.Unavailable,
        isOwn = false,
    ),
)

private val previewActions = SpeakerActions({}, { _, _ -> }, {}, {}, { _, _ -> }, {}, {}, {}, {}, {}, {}, { _, _ -> true }, { _, _ -> }, { _, _ -> }, { _, _ -> }, { _, _ -> }, {})

@Composable
private fun SpeakersPanelPreview(speakers: List<SpeakerRow>, thisTv: ThisTvRow? = null, group: SpeakerGroup? = null, openSettings: OpenSpeakerSettings? = null) {
    CasaAmpTheme {
        Box(modifier = Modifier.fillMaxSize().background(CasaTheme.colors.background)) {
            SpeakersPanel(visible = true, loaded = true, speakers = speakers, thisTv = thisTv, group = group, settingsOffer = SettingsOffer(all = true), openSettings = openSettings, partyOffered = true, party = null, message = null, actions = previewActions, onClose = {})
        }
    }
}

@Preview(device = "id:tv_1080p")
@Composable
private fun SpeakersPanelGroupedPreview() = SpeakersPanelPreview(
    speakers = previewSpeakers.drop(1),
    group = SpeakerGroup(
        leader = previewSpeakers[2].player,
        volume = 35,
        choices = listOf(Membership.OUT, Membership.IN).zip(previewSpeakers) { membership, row -> GroupChoice(row.player, membership, row.status, row.isOwn) },
    ),
)

@Preview(device = "id:tv_1080p")
@Composable
private fun SpeakersPanelSettingsPreview() =
    SpeakersPanelPreview(previewSpeakers, openSettings = OpenSpeakerSettings("living", ChannelSetting(OutputChannels.LEFT), SoundSettings(normalizes = true, CrossfadeLength.Fixed(8, 1..15)), crossfades = true))

@Preview(device = "id:tv_1080p")
@Composable
private fun SpeakersPanelEmptyPreview() = SpeakersPanelPreview(emptyList())

@Preview(device = "id:tv_1080p")
@Composable
private fun SpeakersPanelThisTvConnectingPreview() =
    SpeakersPanelPreview(previewSpeakers, ThisTvRow("Living Room TV", R.string.speakers_connecting))

@Preview(device = "id:tv_1080p")
@Composable
private fun SpeakersPanelThisTvListedPreview() =
    SpeakersPanelPreview(listOf(previewSpeakers.last().copy(player = Player(playerId = "tv", name = "Living Room TV"), status = SpeakerStatus.Idle, isOwn = true)) + previewSpeakers)
