package com.skullpluggery.casaamp.ui.tv.nowplaying

import androidx.annotation.StringRes
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.audio.FormatParts
import com.skullpluggery.casaamp.core.audio.QualityLine
import com.skullpluggery.casaamp.core.audio.QualityTier
import com.skullpluggery.casaamp.core.image.ArtSize
import com.skullpluggery.casaamp.core.library.PlayingLike
import com.skullpluggery.casaamp.core.image.placeholderOf
import com.skullpluggery.casaamp.core.lyrics.LyricLine
import com.skullpluggery.casaamp.core.lyrics.Lyrics
import com.skullpluggery.casaamp.core.model.Chapter
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType
import com.skullpluggery.casaamp.core.model.RepeatMode
import com.skullpluggery.casaamp.core.model.formatTime
import com.skullpluggery.casaamp.core.playback.ArmPlace
import com.skullpluggery.casaamp.core.playback.MoreAction
import com.skullpluggery.casaamp.core.playback.NORMAL_SPEED
import com.skullpluggery.casaamp.core.playback.NowPlaying
import com.skullpluggery.casaamp.core.playback.PlayerAction
import com.skullpluggery.casaamp.core.playback.PlayingFrom
import com.skullpluggery.casaamp.core.playback.SleepTimer
import com.skullpluggery.casaamp.core.playback.VolumeTarget
import com.skullpluggery.casaamp.core.playback.armPlace
import com.skullpluggery.casaamp.core.playback.moreActions
import com.skullpluggery.casaamp.core.playback.skipSeconds
import com.skullpluggery.casaamp.core.playback.transportActions
import com.skullpluggery.casaamp.core.providers.ProviderSource
import com.skullpluggery.casaamp.core.theme.NowPlayingLook
import com.skullpluggery.casaamp.core.theme.Themes
import com.skullpluggery.casaamp.theme.AppIcons
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaThemePreview
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.theme.CoverStage
import com.skullpluggery.casaamp.theme.ThemedBackdrop
import com.skullpluggery.casaamp.theme.Turntable
import com.skullpluggery.casaamp.theme.TurntableFit
import com.skullpluggery.casaamp.ui.common.Artwork
import com.skullpluggery.casaamp.ui.common.CasaPill
import com.skullpluggery.casaamp.ui.common.CasaSurface
import com.skullpluggery.casaamp.ui.common.FittedQualityMark
import com.skullpluggery.casaamp.ui.common.FittedText
import com.skullpluggery.casaamp.ui.common.FormatLevel
import com.skullpluggery.casaamp.ui.common.LinkRoom
import com.skullpluggery.casaamp.ui.common.LinkSeparator
import com.skullpluggery.casaamp.ui.common.LocalWindowLayout
import com.skullpluggery.casaamp.ui.common.PlaybackMessage
import com.skullpluggery.casaamp.ui.common.PlayingFromLine
import com.skullpluggery.casaamp.ui.common.PlaylistChoice
import com.skullpluggery.casaamp.ui.common.TextFit
import com.skullpluggery.casaamp.ui.common.TextLink
import com.skullpluggery.casaamp.ui.common.TextLinkRoom
import com.skullpluggery.casaamp.ui.common.besideDeck
import com.skullpluggery.casaamp.ui.common.previewItem
import com.skullpluggery.casaamp.ui.common.previewPlaylists
import com.skullpluggery.casaamp.ui.common.sharedWidths
import com.skullpluggery.casaamp.ui.common.showsPointerControls
import com.skullpluggery.casaamp.ui.common.textOf
import com.skullpluggery.casaamp.ui.common.theme.CasaAmpTheme
import com.skullpluggery.casaamp.ui.common.theme.CasaFocus
import com.skullpluggery.casaamp.ui.tv.frame.color
import com.skullpluggery.casaamp.ui.tv.frame.previewNowPlaying
import com.skullpluggery.casaamp.ui.tv.frame.pulledDown
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.roundToInt

private const val SECONDS_AN_HOUR = 3_600
private const val TITLE_MAX_LINES = 2
private val messageMaxWidth = 480.dp
private val placeholderArtSize = 200.dp

class NowPlayingActions(
    val playPause: () -> Unit,
    val next: () -> Unit,
    val previous: () -> Unit,
    val skip: (Int) -> Unit,
    val seek: (seconds: Int) -> Unit,
    val toggleShuffle: () -> Unit,
    val cycleRepeat: () -> Unit,
    val setSpeed: (Double) -> Unit,
    val stop: () -> Unit,
    val setSleepTimer: (SleepTimer) -> Unit,
    val openPage: (MediaItem) -> Unit,
    val toggleLike: (PlayingLike) -> Unit,
    val playlists: PlaylistChoice,
    val browse: () -> Unit,
    val moveVolume: (VolumeTarget, by: Int) -> Unit,
    val toggleMuted: (VolumeTarget) -> Unit,
) {
    fun act(action: PlayerAction, track: NowPlaying?) = when (action) {
        PlayerAction.PREVIOUS -> previous()
        PlayerAction.SKIP_BACK -> skip(-track.skipSeconds)
        PlayerAction.PLAY_PAUSE -> playPause()
        PlayerAction.SKIP_FORWARD -> skip(track.skipSeconds)
        PlayerAction.NEXT -> next()
    }
}

@Composable
fun NowPlayingScreen(
    look: NowPlayingLook,
    state: NowPlaying?,
    quality: QualityLine?,
    @StringRes noSpeaker: Int?,
    message: PlaybackMessage?,
    position: () -> Double,
    lyrics: LyricsShown,
    sleepTimer: SleepTimer,
    canStopAtEnd: Boolean,
    like: PlayingLike?,
    volume: VolumeTarget?,
    actions: NowPlayingActions,
    covered: Boolean,
    onOpenQueue: (returnFocus: List<FocusRequester>) -> Unit,
    onOpenSpeakers: (returnFocus: List<FocusRequester>) -> Unit,
    onOpenAudioPath: (returnFocus: List<FocusRequester>) -> Unit,
    partyOffered: Boolean,
    onOpenParty: (returnFocus: List<FocusRequester>) -> Unit,
    onHold: (() -> Unit)? = null,
) {
    val track = state?.takeIf { it.hasTrack }
    val playFocus = remember { FocusRequester() }
    val speakerFocus = remember { FocusRequester() }
    val browseFocus = remember { FocusRequester() }
    val qualityFocus = remember { FocusRequester() }
    val barFocus = remember { FocusRequester() }
    val likeFocus = remember { FocusRequester() }
    val layout = LocalWindowLayout.current
    val more = remember { MoreMenu() }
    /* With nothing playing the timer is offered only while one runs. It stays once it is off: it has focus then. */
    var timerSeen by remember { mutableStateOf(false) }
    LaunchedEffect(sleepTimer) { if (sleepTimer != SleepTimer.Off) timerSeen = true }

    val layers = LocalPlayerLayers.current
    layers.Holds(PlayerLayer.More, isOpen = { more.open }, close = more::close)
    val lyricsStage = LocalLyricsStage.current
    val cardEase = rememberCardEase()
    val scrub = remember(track?.speakerId, track?.trackRef, track?.title, track?.duration) { Scrub() }
    KeepsControls(more.open || scrub.held)
    /* The next track can have no page behind the name that had focus, another look has its own controls, and the end of the
       queue takes the transport away: all of them leave the focus nowhere. */
    var focused by remember { mutableStateOf(false) }
    KeepsFocus(focused, elsewhere = covered || more.open, target = lyricsStage?.takeIf { it.focusToCard && it.cardStands }?.cardFocus ?: if (track == null) browseFocus else playFocus)

    CompositionLocalProvider(LocalLookHold provides onHold.takeUnless { covered || more.open }) { Box(
        modifier = Modifier
            .fillMaxSize()
            .pulledDown { layers?.close(PlayerLayer.Sheet) == true }
            .then(if (lyricsStage == null) Modifier else Modifier.behindLyrics(lyricsStage))
            .then(if (onHold == null || more.open) Modifier else Modifier.heldStill(onHold))
            .onFocusChanged {
                focused = it.hasFocus
                if (it.hasFocus) lyricsStage?.focusToCard = false
            }
            .focusGroup(),
    ) {
        if (track == null) {
            NothingPlaying(
                title = stringResource(noSpeaker.takeIf { state == null } ?: R.string.mini_nothing_playing),
                look = look,
                onBrowse = actions.browse,
                browseModifier = Modifier.focusRequester(browseFocus).focusProperties { down = speakerFocus },
            )
        }
        val speakerName = state?.let { speakerLabel(it) } ?: stringResource(R.string.action_speakers)
        val speakerAvailable = state?.speakerAvailable != false
        val openSpeakers = { onOpenSpeakers(listOf(speakerFocus)) }
        val speakerLine: @Composable (Modifier, Boolean) -> Unit = { placed, glyph -> SpeakerLine(speakerName, speakerAvailable, openSpeakers, placed.focusRequester(speakerFocus), glyph) }
        if (track != null) {
            val qualityLine = QualityLineShown(quality, qualityFocus) { onOpenAudioPath(listOf(qualityFocus)) }
            TrackView(track, qualityLine, position, actions, playFocus, speakerFocus, message, barFocus, scrub, PlayerButtonState(track, like, actions, playFocus, likeFocus), more, speakerLine, volume).ColumnLayout(look, cardEase)
        } else {
            /* Beside a turntable in the window's half, under the words and not over its edge. */
            val besideArt = if (look == NowPlayingLook.VINYL && layout.deckInHalf) layout.width / 2 + besideDeck else 0.dp
            speakerLine(Modifier.align(Alignment.BottomCenter).padding(start = besideArt, bottom = layout.edges.bottom).focusProperties { up = browseFocus }, true)
            MoreButton(more, DpSize(MoreSize, MoreSize), Modifier.align(Alignment.BottomEnd).padding(end = layout.textEdges.end, bottom = layout.edges.bottom))
        }
        if (lyricsStage != null && layout.lyricsCard > 0.dp && lyrics.offeredFor(track)) Box(modifier = Modifier.fillMaxSize().cardComesIn(cardEase)) { LyricsCard(lyricsStage, lyrics.lyrics, lyrics.shiftMs, position) }
        SheetHandle(R.string.now_playing_close, { layers?.close(PlayerLayer.Sheet) }, Modifier.align(Alignment.TopCenter).padding(top = layout.handleTop))
        val back = listOf(more.focus)
        MoreActions(
            menu = more,
            actions = moreActions(
                playing = state,
                lyricsUseful = !lyrics.on || lyrics.present,
                timerOffered = track != null || timerSeen,
                streamKnown = quality != null,
                partyOffered = partyOffered,
                lookOffered = onHold != null && !showsPointerControls(),
            ),
            state = MoreState(speakerName, state?.stops, track?.takeIf { it.canReorder }?.let { PlaybackModes(it.shuffle, it.repeat) }, track?.speed ?: NORMAL_SPEED, actions.setSpeed, lyrics, sleepTimer, canStopAtEnd, actions.setSleepTimer, track?.playingItem, actions.playlists),
        ) { action ->
            when (action) {
                MoreAction.SPEAKER -> onOpenSpeakers(back)
                MoreAction.QUEUE -> onOpenQueue(back)
                MoreAction.SHUFFLE -> actions.toggleShuffle()
                MoreAction.REPEAT -> actions.cycleRepeat()
                MoreAction.LYRICS -> if (lyricsStage != null && lyrics.offeredFor(track) && layout.lyricsCard == 0.dp) {
                    more.close()
                    lyricsStage.show()
                } else {
                    lyrics.toggle()
                }
                MoreAction.STOP -> actions.stop()
                MoreAction.AUDIO_PATH -> onOpenAudioPath(back)
                MoreAction.PARTY -> onOpenParty(back)
                MoreAction.LOOK -> {
                    more.close()
                    onHold?.invoke()
                }
                MoreAction.SPEED, MoreAction.SLEEP_TIMER, MoreAction.ADD_TO_PLAYLIST -> Unit
            }
        }
    } }
}

/* The lyrics as now playing shows them. `present` is whether the track's lyrics exist once known: while
   they load it keeps the previous track's answer, so the arrangement does not change twice. */
@Immutable
class LyricsShown(
    val lyrics: Lyrics,
    val present: Boolean,
    val on: Boolean,
    val toggle: () -> Unit,
    val shiftMs: Int,
    val stepShift: (later: Boolean) -> Unit,
) {
    fun offeredFor(track: NowPlaying?): Boolean = track?.canHaveLyrics == true && on && present
}

/* What every look shows for a track. All of them place the same pieces, so the focus order is the same in all. */
private class TrackView(
    val track: NowPlaying,
    val quality: QualityLineShown,
    val position: () -> Double,
    val actions: NowPlayingActions,
    val playPauseFocus: FocusRequester,
    val speakerFocus: FocusRequester,
    val message: PlaybackMessage?,
    val barFocus: FocusRequester,
    val scrub: Scrub,
    val buttons: PlayerButtonState,
    val more: MoreMenu,
    val speakerLine: @Composable (Modifier, glyph: Boolean) -> Unit,
    val volume: VolumeTarget?,
) {
    val seekable: Boolean = track.seekable

    fun qualityFocus(plan: ColumnPlan): FocusRequester? = quality.focus.takeIf { plan.words.quality && quality.focusable(track) }

    fun belowWords(plan: ColumnPlan): FocusRequester = qualityFocus(plan) ?: belowQuality(plan)

    fun belowQuality(plan: ColumnPlan): FocusRequester = barFocus.takeIf { seekable } ?: speaker(plan)

    fun speaker(plan: ColumnPlan): FocusRequester = if (plan.speaker) speakerFocus else FocusRequester.Default
}

/* The artwork's place in the column arrangement: at the left, or above in an upright window. A cover is drawn behind the
   whole arrangement and leaves its place empty. */
@Composable
private fun ArtAndColumn(look: NowPlayingLook, art: @Composable (TurntableFit, Modifier) -> Unit, margins: Boolean = true, column: @Composable (Modifier) -> Unit) {
    val layout = LocalWindowLayout.current
    val (start, top, end, bottom) = layout.textEdges
    val vinyl = when (look) {
        NowPlayingLook.COVER -> null
        NowPlayingLook.VINYL -> layout.vinylPlace
    }
    val fit = vinyl?.fit ?: TurntableFit(textBelow = false)
    when {
        layout.laptop != null -> Column(modifier = Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(modifier = Modifier.height(layout.laptop.start), contentAlignment = Alignment.Center) {
                art(fit, vinyl?.modifier ?: Modifier.fillMaxSize())
            }
            column(Modifier.weight(1f).fillMaxWidth().padding(start = start, end = end, top = layout.laptop.end - layout.laptop.start + CasaSpace.medium, bottom = bottom))
        }
        layout.book != null -> Row(modifier = Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            Box(modifier = Modifier.width(layout.book.start).fillMaxHeight(), contentAlignment = Alignment.Center) {
                art(fit, vinyl?.modifier ?: Modifier.fillMaxSize())
            }
            column(Modifier.weight(1f).fillMaxHeight().padding(start = layout.book.end - layout.book.start + CasaSpace.large, end = end, top = top, bottom = bottom))
        }
        !(if (vinyl != null && layout.artAbove) layout.vinylAbove else layout.artShown) -> column(Modifier.fillMaxSize().padding(start = start, end = end, top = top, bottom = bottom))
        vinyl != null && layout.artAbove -> Box(modifier = Modifier.fillMaxSize()) {
            art(fit, vinyl.modifier)
            column(Modifier.fillMaxSize().padding(start = start, end = end, top = top, bottom = bottom))
        }
        layout.artAbove -> Column(modifier = Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            art(fit, Modifier.heightIn(max = layout.artMaxHeight + top).fillMaxSize())
            column(Modifier.weight(1f).fillMaxWidth().padding(start = start, end = end, top = CasaSpace.medium, bottom = bottom))
        }
        else -> Row(modifier = Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            art(fit, vinyl?.modifier ?: Modifier.fillMaxHeight().widthIn(max = layout.artMaxWidth))
            column(Modifier.weight(1f).fillMaxHeight().then(if (margins) Modifier.padding(start = CasaSpace.large, end = end, top = top, bottom = bottom) else Modifier))
        }
    }
}

@Composable
private fun TrackView.ColumnLayout(look: NowPlayingLook, cardEase: CardEase) {
    val artUrl = track.artUrl(ArtSize.S1024)
    val travel = LocalCoverTravel.current
    if (look == NowPlayingLook.COVER) LocalWindowLayout.current.let { CoverStage(artUrl = artUrl, missing = track.placeholder, place = coverPlace(it), statusBar = it.insets.top, pictures = travel.pictures, coverShows = { !travel.travels }) }
    ArtAndColumn(
        look = look,
        art = { fit, modifier ->
            when (look) {
                NowPlayingLook.COVER -> Spacer(modifier = modifier.fillMaxSize().lyricsArt(look))
                NowPlayingLook.VINYL -> Turntable(
                    artUrl = artUrl,
                    missing = track.placeholder,
                    playing = track.isHeard && !travel.travels,
                    fit = fit,
                    arm = track.armPlace,
                    drawnHeight = easedTurntableHeight(cardEase, LocalWindowLayout.current),
                    progress = { track.duration?.takeIf { it > 0 }?.let { (scrub.place ?: (position() / it)).toFloat() } ?: 0f },
                    drag = rememberArmSeek(track, scrub, actions.seek),
                    names = listOf(track.title, track.artist).filter { it.isNotEmpty() },
                    turned = LocalLyricsStage.current?.turned ?: remember { mutableFloatStateOf(0f) },
                    labelShows = { !travel.travels },
                    modifier = modifier.lyricsArt(look),
                )
            }
        },
    ) { modifier ->
        PlayerColumn(look, modifier.lyricsColumn().outsideGrowingCard().easedOverCard(cardEase, LocalWindowLayout.current))
    }
}

/* The column: all of it stands at the bottom, right over the lyrics' card, and what is left above is free
   for a message, which may reach over the artwork. */
@Composable
private fun TrackView.PlayerColumn(look: NowPlayingLook, modifier: Modifier) {
    val layout = LocalWindowLayout.current
    val plan = columnPlan(look, track.transportActions, layout, timed = (track.duration ?: 0) > 0)
    Column(modifier = modifier) {
        val free = Modifier.weight(1f).fillMaxWidth()
        when (plan.place) {
            /* The controls get their height first, however high the words turn out to be. */
            PrimaryPlace.Row -> Column(modifier = free) {
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) { ColumnMessage() }
                Column(modifier = Modifier.reachingUp()) {
                    if (plan.source) Source(plan)
                    TitleAndQuality(plan)
                }
            }
            PrimaryPlace.Stack -> {
                Box(modifier = free) {
                    ColumnMessage(Modifier.padding(end = PillsWidth + BesideGap))
                    buttons.Pills(more, Modifier.restsWhenUnused().align(Alignment.BottomEnd).wrapContentHeight(Alignment.Bottom, unbounded = true))
                }
                Spacer(modifier = Modifier.height(stackGap))
                WordsInTheirRoom(plan)
            }
            PrimaryPlace.PillRow -> {
                Box(modifier = free) { ColumnMessage() }
                buttons.PillRow(more, Modifier.restsWhenUnused())
                Spacer(modifier = Modifier.height(pillRowGap))
                WordsInTheirRoom(plan)
            }
            PrimaryPlace.StackBeside -> {
                Row(modifier = free, horizontalArrangement = Arrangement.spacedBy(BesideGap), verticalAlignment = Alignment.Bottom) {
                    Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                        Box(modifier = Modifier.weight(1f).fillMaxWidth()) { ColumnMessage() }
                        Column(modifier = Modifier.reachingUp()) {
                            if (plan.source) Source(plan)
                            TitleAndQuality(plan)
                        }
                    }
                    buttons.Pills(more, Modifier.restsWhenUnused())
                }
                if (plan.qualityBelow) ColumnQuality(plan)
            }
        }
        Column(modifier = Modifier.restsWhenUnused()) { ColumnPlayback(plan) }
    }
}

@Composable
private fun TrackView.ColumnMessage(modifier: Modifier = Modifier) =
    Message(modifier.fillMaxSize().wrapContentHeight(Alignment.Bottom, unbounded = true).padding(vertical = CasaSpace.small))

/* Words higher than their room pass its top, and none of them is cut. */
private fun Modifier.reachingUp() = wrapContentHeight(Alignment.Bottom, unbounded = true)

@Composable
private fun TrackView.TitleAndQuality(plan: ColumnPlan) {
    ColumnTitle(plan)
    if (plan.words.quality && !plan.qualityBelow) ColumnQuality(plan)
}

/* As high for a short title as for a long one: the pills above must not move from under a finger that presses Next again. */
@Composable
private fun TrackView.WordsInTheirRoom(plan: ColumnPlan) =
    Column(modifier = Modifier.height(LocalWindowLayout.current.heightOf(plan.words)).reachingUp()) { TitleAndQuality(plan) }

@Composable
private fun TrackView.ColumnTitle(plan: ColumnPlan) = Title(fits = plan.words.title, blockLines = minOf(plan.words.lines, TITLE_MAX_LINES + LocalWindowLayout.current.nameRows), withNames = plan.words.names, nameStyle = plan.words.nameStyle, titleGap = plan.words.titleGap, below = belowWords(plan), badge = if (plan.words.badge) ({ Quality(below = belowQuality(plan), alone = false, gap = 0.dp, badge = true) }) else null)

@Composable
private fun TrackView.ColumnQuality(plan: ColumnPlan) = Quality(below = belowQuality(plan), alone = plan.place == PrimaryPlace.Row, gap = plan.gap)

@Composable
private fun TrackView.ColumnPlayback(plan: ColumnPlan) {
    val row = plan.place == PrimaryPlace.Row
    val duration = track.duration?.takeIf { it > 0 }
    val elapsed = rememberPosition(position)
    if (duration != null) {
        ProgressBar(
            position = elapsed,
            duration = duration,
            seekable = seekable,
            skipSeconds = track.skipSeconds,
            onSkip = actions.skip,
            onSeek = actions.seek,
            scrub = scrub,
            down = speaker(plan),
            modifier = Modifier.padding(top = plan.gap).neverHeld().okOrLooks {}.focusRequester(barFocus).focusProperties { qualityFocus(plan)?.let { up = it } },
        )
    }
    TimesAndSpeaker(
        below = plan.speaker && LocalWindowLayout.current.speakerBelowTimes,
        centred = plan.times.centred,
        modifier = Modifier.padding(top = plan.times.gap),
        start = {
            when {
                duration != null -> ElapsedTime(position = elapsed, duration = duration, scrub = scrub)
                track.isRadio -> Text(text = stringResource(R.string.now_playing_live_radio), style = CasaType.caption, color = CasaTheme.colors.textSecondary)
            }
        },
        end = { if (duration != null) Text(text = formatTime(duration.toDouble()), style = CasaType.timecode, color = CasaTheme.colors.textSecondary) },
        speaker = {
            if (!plan.speaker) return@TimesAndSpeaker
            val placed = (if (row) Modifier else Modifier.aboveLyricsCard()).focusProperties {
                if (seekable) up = barFocus
                if (row) down = playPauseFocus
            }
            val bar = LocalWindowLayout.current.volumeBar(short = duration != null && duration < SECONDS_AN_HOUR)
            if (volume == null || bar == null) {
                speakerLine(placed, true)
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(modifier = Modifier.weight(1f, fill = false)) { speakerLine(placed, false) }
                    VolumeSlider(volume, bar, onMove = { actions.moveVolume(volume, it) }, onMute = { actions.toggleMuted(volume) }, modifier = placed)
                }
            }
        },
    )
    if (row) buttons.TransportRow(Modifier.padding(top = plan.gap).aboveLyricsCard().focusProperties { up = speakerFocus }, more, most = plan.transport)
}

/* The speaker in the middle of the line with the times, with all that the wider of the two leaves it, or under them. */
@Composable
private fun TimesAndSpeaker(below: Boolean, centred: Boolean, modifier: Modifier, start: @Composable () -> Unit, end: @Composable () -> Unit, speaker: @Composable () -> Unit) = Layout(
    contents = listOf(start, end, speaker),
    modifier = modifier.fillMaxWidth().graphicsLayer(),
) { (starts, ends, speakers), constraints ->
    val loose = constraints.copy(minWidth = 0, minHeight = 0)
    val left = starts.map { it.measure(loose) }
    val right = ends.map { it.measure(loose) }
    val times = left + right
    val room = if (below) loose.maxWidth else (loose.maxWidth - times.maxWidth() * 2).coerceAtLeast(0)
    val middle = speakers.map { it.measure(loose.copy(maxWidth = room)) }
    val timesHeight = if (below) times.maxHeight() else maxOf(times.maxHeight(), middle.maxHeight())
    layout(constraints.maxWidth, if (below) timesHeight + middle.maxHeight() else timesHeight) {
        left.forEach { it.place(if (centred) (constraints.maxWidth - it.width) / 2 else 0, (timesHeight - it.height) / 2) }
        right.forEach { it.place(constraints.maxWidth - it.width, (timesHeight - it.height) / 2) }
        middle.forEach { it.place((constraints.maxWidth - it.width) / 2, if (below) timesHeight else (timesHeight - it.height) / 2) }
    }
}

private fun List<Placeable>.maxWidth() = maxOfOrNull { it.width } ?: 0

private fun List<Placeable>.maxHeight() = maxOfOrNull { it.height } ?: 0

/* Down goes past the names where neither opens anything: a button can be nearer than the quality. */
@Composable
private fun TrackView.Source(plan: ColumnPlan) {
    val from = track.sourceBeyondTrack ?: return
    PlayingFromLine(
        from = from,
        onOpenPage = actions.openPage,
        modifier = Modifier
            .offset(x = -TextLinkRoom)
            .focusProperties { if (track.artistPage == null && track.albumPage == null) down = belowWords(plan) },
    )
}

/* The title and, under it, the artist and the album, on one line where both fit there whole, else each on its own. In a low
   column the title keeps to one line, and in a lower one the names share one, cut short. */
@Composable
private fun TrackView.Title(
    fits: List<TextFit>,
    blockLines: Int,
    withNames: Boolean,
    nameStyle: TextStyle,
    titleGap: Dp,
    below: FocusRequester,
    badge: (@Composable () -> Unit)?,
) {
    /* Written while measuring and read only when Down is pressed. */
    val stackedNames = remember { AtomicBoolean() }
    val names = listOf(track.chapter?.name.orEmpty() to track.chapterPage, track.artist to track.artistPage, track.album to track.albumPage).filter { (name, _) -> withNames && name.isNotEmpty() }
    Layout(
        content = {
            FittedText(
                text = track.title,
                fits = fits,
                color = CasaTheme.colors.text,
                explicit = track.isExplicit,
            )
            LinkSeparator(nameStyle)
            names.forEachIndexed { index, (name, page) ->
                val linkBelow = names.drop(index + 1).any { (_, below) -> below != null }
                TextLink(
                    text = name,
                    style = nameStyle,
                    onClick = page?.let { { actions.openPage(it) } },
                    modifier = Modifier
                        .then(if (page == null) Modifier else Modifier.okOrLooks { actions.openPage(page) })
                        .focusProperties { if (!(stackedNames.get() && linkBelow)) down = below },
                )
            }
            if (badge != null) Box(modifier = Modifier.padding(start = CasaSpace.small)) { badge() }
        },
    ) { measurables, constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val mark = if (badge == null) null else measurables.last().measure(loose)
        val markWidth = mark?.width ?: 0
        val ringRoom = TextLinkRoom.roundToPx()
        val lineRoom = loose.maxWidth + ringRoom
        val title = measurables[0].measure(loose)
        val titleLines = (title.height / CasaType.trackTitle.lineHeight.toPx()).roundToInt().coerceIn(1, TITLE_MAX_LINES)
        val dot = measurables[1].measure(loose)
        val links = measurables.drop(2).take(names.size)
        val widths = links.map { it.maxIntrinsicWidth(Constraints.Infinity) }
        val stacked = namesInRows(widths, dot.width, lineRoom - markWidth, free = blockLines - titleLines)
        stackedNames.set(stacked)
        val shares = if (links.size < 2 || stacked) widths.mapIndexed { i, it -> minOf(it, if (i == widths.lastIndex) lineRoom - markWidth else lineRoom) } else sharedWidths(lineRoom - markWidth - dot.width, widths[0], widths[1]).toList()
        val placed = links.zip(shares) { name, share -> name.measure(loose.copy(maxWidth = share)) }
        val rows = if (stacked) placed.map { listOf(it) } else listOf(if (placed.size == 2) listOf(placed[0], dot, placed[1]) else placed)
        val lines = (rows.dropLast(1) + listOf(rows.last() + listOfNotNull(mark))).filter { it.isNotEmpty() }
        val width = maxOf(title.width, lines.maxOfOrNull { line -> line.sumOf { it.width } - ringRoom } ?: 0).coerceAtMost(loose.maxWidth)
        val namesTop = title.height + titleGap.roundToPx()
        layout(width, namesTop + lines.sumOf { line -> line.maxOf { it.height } }) {
            title.place(0, 0)
            lines.fold(namesTop) { y, line ->
                val height = line.maxOf { it.height }
                line.fold(-ringRoom) { x, part ->
                    part.place(x, y + (height - part.height) / 2)
                    x + part.width
                }
                y + height
            }
        }
    }
}

@Immutable
class QualityLineShown(val line: QualityLine?, val focus: FocusRequester, val open: () -> Unit) {
    fun focusable(track: NowPlaying): Boolean = line != null || track.hasQueue
}

/* What really plays, under the title, shown at rest and never moving. It opens the audio path. For a queue its room is kept while the next stream is not known yet, so the title stays put. */
@Composable
private fun TrackView.Quality(below: FocusRequester, alone: Boolean, gap: Dp, badge: Boolean = false) {
    val line = quality.line
    if (!quality.focusable(track)) return
    CasaSurface(
        onClick = quality.open,
        modifier = Modifier
            .okOrLooks(quality.open)
            .padding(top = gap)
            .offset(x = if (badge) 0.dp else -CasaSpace.small)
            .height(LocalWindowLayout.current.run { if (badge) lineOf(CasaType.body) + LinkRoom else qualityHeight })
            .focusRequester(quality.focus)
            .focusProperties {
                if (alone) right = FocusRequester.Cancel
                down = below
            },
        shape = ClickableSurfaceDefaults.shape(CasaTheme.shapes.pill),
        colors = CasaFocus.colors(container = Color.Transparent),
        border = CasaFocus.border(CasaTheme.shapes.pill),
        scale = CasaFocus.scale,
    ) {
        Box(modifier = Modifier.fillMaxHeight().padding(horizontal = CasaSpace.small), contentAlignment = Alignment.CenterStart) {
            line?.let { FittedQualityMark(it, style = CasaType.body, from = if (badge) FormatLevel.NONE else FormatLevel.FULL) }
        }
    }
}

@Composable
private fun TrackView.Message(modifier: Modifier) {
    Box(modifier = modifier.semantics { liveRegion = LiveRegionMode.Polite }, contentAlignment = Alignment.CenterStart) {
        message?.let {
            Text(
                text = textOf(it),
                style = CasaType.body,
                color = it.tone.color,
                modifier = Modifier.widthIn(max = messageMaxWidth).labelBacking(),
            )
        }
    }
}

@Composable
private fun speakerLabel(state: NowPlaying): String =
    if (state.speakerAvailable) state.speakerName else stringResource(R.string.speaker_name_unavailable, state.speakerName)

/* The empty deck in vinyl, a placeholder cover otherwise. */
@Composable
private fun NothingPlaying(title: String, look: NowPlayingLook, onBrowse: () -> Unit, browseModifier: Modifier) {
    val words: @Composable () -> Unit = {
        Text(text = title, style = CasaType.screenTitle, color = CasaTheme.colors.text, textAlign = TextAlign.Center)
        CasaPill(text = stringResource(R.string.now_playing_browse), onClick = onBrowse, icon = AppIcons.Library, modifier = browseModifier)
    }
    when (look) {
        NowPlayingLook.VINYL -> ArtAndColumn(
            look = NowPlayingLook.VINYL,
            art = { fit, modifier -> Turntable(artUrl = null, names = emptyList(), playing = false, arm = ArmPlace.AT_REST, progress = { 0f }, fit = fit, modifier = modifier) },
            margins = false,
        ) { modifier ->
            Column(
                modifier = modifier,
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(CasaSpace.large, Alignment.CenterVertically),
            ) { words() }
        }
        NowPlayingLook.COVER -> Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(CasaSpace.large, Alignment.CenterVertically),
        ) {
            Artwork(url = null, missing = placeholderOf(null), modifier = Modifier.size(placeholderArtSize), shape = CasaTheme.shapes.art)
            words()
        }
    }
}

private val previewActions = NowPlayingActions({}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, previewPlaylists, {}, { _, _ -> }, {})

private val previewTrack = previewNowPlaying.copy(
    shuffle = true,
    repeat = RepeatMode.ALL,
    imageUrl = "https://music.example.com/cover.png",
    playingFrom = PlayingFrom("Night Drive", endless = false, page = null),
)

private val previewQuality = QualityLine(QualityTier.HI_RES, FormatParts("FLAC", lossless = true, bitDepth = 24, sampleRate = 48000), ProviderSource("Qobuz", null))

private val previewLyrics = Lyrics.Synced(
    listOf("Streetlights hum a quiet tune", "Paper moons above the wires", "We drift along the avenue", "Counting down the city's fires", "Hold the night a little longer")
        .mapIndexed { i, text -> LyricLine(timeMs = 47_000L + i * 4_000L, text = text) },
)

@Composable
private fun NowPlayingPreview(state: NowPlaying?, look: NowPlayingLook = NowPlayingLook.COVER, lyrics: Lyrics = previewLyrics) {
    CasaThemePreview(Themes.dynamic) {
        CasaAmpTheme {
            Box(modifier = Modifier.fillMaxSize()) {
                ThemedBackdrop()
                val shown = LyricsShown(lyrics, present = lyrics != Lyrics.None, on = true, toggle = {}, shiftMs = 0, stepShift = {})
                WithLyrics(look, state, shown, { 55.0 }, previewActions, panelOpen = false, startsOpen = false) {
                    NowPlayingScreen(
                        look = look,
                        state = state,
                        quality = previewQuality,
                        noSpeaker = R.string.mini_no_speaker_available,
                        message = null,
                        position = { 55.0 },
                        lyrics = shown,
                        sleepTimer = SleepTimer.Minutes(27),
                        canStopAtEnd = true,
                        like = state?.playingItem?.let { PlayingLike(state.speakerId, it) },
                        volume = VolumeTarget("living", "Living Room", followers = 0, grouped = false, level = 38, muted = false, canMute = true),
                        actions = previewActions,
                        covered = false,
                        onOpenQueue = {},
                        onOpenSpeakers = {},
                        onOpenAudioPath = {},
                        partyOffered = false,
                        onOpenParty = {},
                    )
                }
            }
        }
    }
}

@Preview(device = "id:tv_1080p")
@Composable
private fun NowPlayingCoverPreview() = NowPlayingPreview(previewTrack)

@Preview(device = "id:tv_1080p")
@Composable
private fun NowPlayingVinylPreview() = NowPlayingPreview(previewTrack, look = NowPlayingLook.VINYL)

@Preview(device = "id:tv_1080p")
@Composable
private fun NowPlayingNothingPreview() = NowPlayingPreview(previewTrack.copy(title = "", artist = "", album = "", isPlaying = false))

@Preview(device = "id:tv_1080p")
@Composable
private fun NowPlayingExternalPreview() = NowPlayingPreview(previewTrack.copy(hasQueue = false, canSeek = false, queueId = null))

@Preview(device = "id:tv_1080p")
@Composable
private fun NowPlayingAudiobookPreview() = NowPlayingPreview(
    previewTrack.copy(
        title = "The Lighthouse That Kept Its Own Hours",
        artist = "Petra Saltmarsh",
        album = "",
        duration = 34_200,
        playingItem = previewItem(MediaType.AUDIOBOOK, "The Lighthouse That Kept Its Own Hours"),
        chapter = Chapter(3, "Seventeen Steps", 0.0),
    ),
    lyrics = Lyrics.None,
)
