package com.skullpluggery.casaamp.ui.tv.nowplaying

import androidx.annotation.StringRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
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
import androidx.compose.ui.keepScreenOn
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.audio.FormatParts
import com.skullpluggery.casaamp.core.audio.QualityLine
import com.skullpluggery.casaamp.core.audio.QualityTier
import com.skullpluggery.casaamp.core.image.ArtSize
import com.skullpluggery.casaamp.core.image.placeholderOf
import com.skullpluggery.casaamp.core.library.PlayingLike
import com.skullpluggery.casaamp.core.lyrics.LyricLine
import com.skullpluggery.casaamp.core.lyrics.Lyrics
import com.skullpluggery.casaamp.core.lyrics.style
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
import com.skullpluggery.casaamp.core.playback.keepsScreenOn
import com.skullpluggery.casaamp.core.playback.lineShowsVolume
import com.skullpluggery.casaamp.core.playback.moreActions
import com.skullpluggery.casaamp.core.playback.skipSeconds
import com.skullpluggery.casaamp.core.playback.transportActions
import com.skullpluggery.casaamp.core.providers.ProviderSource
import com.skullpluggery.casaamp.core.theme.LyricsLook
import com.skullpluggery.casaamp.core.theme.NowPlayingLook
import com.skullpluggery.casaamp.core.theme.Themes
import com.skullpluggery.casaamp.theme.AppIcons
import com.skullpluggery.casaamp.theme.CasaMotion
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaThemePreview
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.theme.CoverStage
import com.skullpluggery.casaamp.theme.LocalEffects
import com.skullpluggery.casaamp.theme.ThemedBackdrop
import com.skullpluggery.casaamp.theme.Turntable
import com.skullpluggery.casaamp.ui.common.Artwork
import com.skullpluggery.casaamp.ui.common.CasaPill
import com.skullpluggery.casaamp.ui.common.CasaSurface
import com.skullpluggery.casaamp.ui.common.FittedQualityMark
import com.skullpluggery.casaamp.ui.common.FittedText
import com.skullpluggery.casaamp.ui.common.FormatLevel
import com.skullpluggery.casaamp.ui.common.LinkRoom
import com.skullpluggery.casaamp.ui.common.LinkSeparator
import com.skullpluggery.casaamp.ui.common.LocalWindowLayout
import com.skullpluggery.casaamp.ui.common.PlayingFromLine
import com.skullpluggery.casaamp.ui.common.PlaylistChoice
import com.skullpluggery.casaamp.ui.common.TextFit
import com.skullpluggery.casaamp.ui.common.TextLink
import com.skullpluggery.casaamp.ui.common.TextLinkRoom
import com.skullpluggery.casaamp.ui.common.TrackTitleFitsOneLine
import com.skullpluggery.casaamp.ui.common.besideDeck
import com.skullpluggery.casaamp.ui.common.previewItem
import com.skullpluggery.casaamp.ui.common.previewPlaylists
import com.skullpluggery.casaamp.ui.common.sharedWidths
import com.skullpluggery.casaamp.ui.common.theme.CasaAmpTheme
import com.skullpluggery.casaamp.ui.common.theme.CasaFocus
import com.skullpluggery.casaamp.ui.common.theme.tryRequestFocus
import com.skullpluggery.casaamp.ui.tv.frame.LocalPlayerGrowth
import com.skullpluggery.casaamp.ui.tv.frame.color
import com.skullpluggery.casaamp.ui.tv.frame.playerHandleBend
import com.skullpluggery.casaamp.ui.tv.frame.previewNowPlaying
import com.skullpluggery.casaamp.ui.tv.frame.pulledDown
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.roundToInt

private const val TITLE_MAX_LINES = 2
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
    val volumeInLine: (Boolean) -> Unit,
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
    atVolume: Boolean = false,
) {
    val track = state?.takeIf { it.hasTrack }
    val playFocus = remember { FocusRequester() }
    val speakerFocus = remember { FocusRequester() }
    val browseFocus = remember { FocusRequester() }
    val qualityFocus = remember { FocusRequester() }
    val barFocus = remember { FocusRequester() }
    val volumeFocus = remember { FocusRequester() }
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
    val screenOn = keepsScreenOn(track, nowPlayingInFront = LocalPlayerGrowth.current?.inFront == true, layout.television)
    /* The next track can have no page behind the name that had focus, another look has its own controls, and the end of the
       queue takes the transport away: all of them leave the focus nowhere. */
    var focused by remember { mutableStateOf(false) }
    /* What opened the looks' cards has the focus again once they are gone, as what opened a panel has. */
    val controls = remember { FocusRequester() }
    var backFromLooks by remember { mutableStateOf<(() -> Boolean)?>(null) }
    val openLooks = remember(onHold) {
        onHold?.let { open ->
            {
                backFromLooks = controls::restoreFocusedChild.takeIf { controls.saveFocusedChild() }
                open()
            }
        }
    }
    KeepsFocus(focused, elsewhere = covered || more.open, target = lyricsStage?.takeIf { it.focusToCard && it.cardStands }?.cardFocus ?: if (track == null) browseFocus else if (atVolume && volume != null) volumeFocus else playFocus)
    LaunchedEffect(covered) {
        if (covered) return@LaunchedEffect
        backFromLooks?.invoke()
        backFromLooks = null
    }

    CompositionLocalProvider(LocalLookHold provides openLooks.takeUnless { covered || more.open }) { Box(
        modifier = Modifier
            .fillMaxSize()
            .pulledDown { layers?.close(PlayerLayer.Sheet) == true }
            .then(if (screenOn) Modifier.keepScreenOn() else Modifier)
            .then(if (lyricsStage == null) Modifier else Modifier.behindLyrics(lyricsStage))
            .then(if (openLooks == null || more.open) Modifier else Modifier.heldStill(openLooks))
            .onFocusChanged {
                focused = it.hasFocus
                if (it.hasFocus) lyricsStage?.focusToCard = false
            }
            .focusRequester(controls)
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
        val speakerLine: @Composable (Modifier, Boolean, Modifier) -> Unit = { placed, glyph, name -> SpeakerLine(speakerName, speakerAvailable, openSpeakers, placed.focusRequester(speakerFocus), glyph, name) }
        if (track != null) {
            val qualityLine = QualityLineShown(quality, qualityFocus) { onOpenAudioPath(listOf(qualityFocus)) }
            val carded = lyricsStage != null && layout.lyricsCard > 0.dp && lyrics.offeredFor(track)
            val taken = LocalPlayerControls.current.onceLeftAlone(carded)
            TrackView(track, qualityLine, position, actions, playFocus, speakerFocus, barFocus, scrub, PlayerButtonState(track, like, actions, playFocus, likeFocus), more, speakerLine, volume, volumeFocus, covered)
                .ColumnLayout(look, cardEase, withLyrics = taken) { places, linesHigh, comes ->
                    if (lyricsStage != null && carded && taken) Box(modifier = Modifier.fillMaxSize().cardComesIn(comes)) {
                        LyricsCard(lyricsStage, look, lyrics.look.style, lyrics.lyrics, lyrics.shiftMs, position, linesHigh = linesHigh, place = places)
                    }
                }
        } else {
            /* Beside a turntable in the window's half, under the words and not over its edge. */
            val besideArt = if (look == NowPlayingLook.VINYL && layout.deckInHalf) layout.width / 2 + besideDeck else 0.dp
            speakerLine(Modifier.align(Alignment.BottomCenter).padding(start = besideArt, bottom = layout.edges.bottom).focusProperties { up = browseFocus }, true, Modifier)
            MoreButton(more, DpSize(MoreSize, MoreSize), Modifier.align(Alignment.BottomEnd).padding(end = layout.textEdges.end, bottom = layout.edges.bottom))
        }
        SheetHandle(R.string.now_playing_close, { layers?.close(PlayerLayer.Sheet) }, Modifier.align(Alignment.TopCenter).padding(top = layout.handleTop), playerHandleBend())
        val back = listOf(more.focus)
        MoreActions(
            menu = more,
            actions = moreActions(
                playing = state,
                lyricsUseful = !lyrics.on || lyrics.present,
                timerOffered = track != null || timerSeen,
                streamKnown = quality != null,
                partyOffered = partyOffered,
                lookOffered = onHold != null,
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
                    backFromLooks = more.focus::tryRequestFocus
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
    val resetShift: () -> Unit = {},
    val look: LyricsLook = LyricsLook.CLASSIC,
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
    val barFocus: FocusRequester,
    val scrub: Scrub,
    val buttons: PlayerButtonState,
    val more: MoreMenu,
    val speakerLine: @Composable (Modifier, glyph: Boolean, name: Modifier) -> Unit,
    val volume: VolumeTarget?,
    val volumeFocus: FocusRequester,
    val covered: Boolean,
) {
    val seekable: Boolean = track.seekable

    fun qualityFocus(plan: ColumnPlan): FocusRequester? = quality.focus.takeIf { plan.words.quality && quality.focusable(track) }

    fun belowWords(plan: ColumnPlan): FocusRequester = qualityFocus(plan) ?: belowQuality(plan)

    fun belowQuality(plan: ColumnPlan): FocusRequester = barFocus.takeIf { seekable } ?: speaker(plan)

    fun speaker(plan: ColumnPlan): FocusRequester = if (plan.speaker) speakerFocus else FocusRequester.Default
}

/* The artwork, and over the whole window the column with the text and the controls (`ColumnStand`). A cover is drawn behind
   both and leaves its place empty. `card` stands with the column: it gets its place for how far the lyrics have come. */
@Composable
private fun TrackView.ColumnLayout(look: NowPlayingLook, cardEase: CardEase, withLyrics: Boolean, card: @Composable (place: () -> DpRect, linesHigh: (() -> Dp)?, State<Float>) -> Unit) {
    val layout = LocalWindowLayout.current
    val density = LocalDensity.current
    val travel = LocalCoverTravel.current
    val controls = LocalPlayerControls.current
    val rest = { controls?.rests ?: 0f }
    val plan = columnPlan(look, track.transportActions, layout, timed = (track.duration ?: 0) > 0)
    val deck = when (look) {
        NowPlayingLook.COVER -> null
        NowPlayingLook.VINYL -> remember(layout) { layout.vinylDeck }.takeIf { layout.vinylShown }
    }
    val artUrl = track.artUrl(ArtSize.S1024)
    when (look) {
        NowPlayingLook.COVER -> {
            CoverStage(artUrl = artUrl, missing = track.placeholder, place = coverPlace(layout), statusBar = layout.insets.top, pictures = travel.pictures, coverShows = { !travel.travels })
            Spacer(modifier = Modifier.fillMaxSize().lyricsArt(look))
        }
        NowPlayingLook.VINYL -> if (deck != null) {
            val ways = remember(layout, density) { layout.turntableWays(density) }
            Turntable(
                artUrl = artUrl,
                missing = track.placeholder,
                playing = track.isHeard && !travel.travels,
                fit = deck.grown.fit,
                arm = track.armPlace,
                drawn = { ways.at(rest(), cardEase.taken) },
                reaches = ways.all,
                progress = { track.duration?.takeIf { it > 0 }?.let { (scrub.place ?: (position() / it)).toFloat() } ?: 0f },
                drag = rememberArmSeek(track, scrub, actions.seek),
                names = listOf(track.title, track.artist).filter { it.isNotEmpty() },
                turned = LocalLyricsStage.current?.turned ?: remember { mutableFloatStateOf(0f) },
                labelShows = { !travel.travels },
                modifier = Modifier.size(deck.grown.section).lyricsArt(look),
            )
        }
    }
    val stand = remember(layout, plan, look, deck) { ColumnStand(layout, plan, look, deck) }
    val taken = animateFloatAsState(if (withLyrics) 1f else 0f, if (LocalEffects.current.motion) CasaMotion.cardMakesRoom else snap(), label = "lyricsTaken")
    val words = rememberWordsRoom(follows = stand.buttonsFollowWords(withLyrics))
    val wordsHigh = { with(density) { words.height.toDp() } }
    CompositionLocalProvider(LocalWindowLayout provides layout.columnIn(plan.place)) {
        PlayerColumn(plan, words, start = layout.columnStart, places = { stand.at(rest(), taken.value, wordsHigh()) }, modifier = Modifier.fillMaxSize().outsideGrowingCard())
    }
    card({ stand.card(rest(), taken.value, wordsHigh()) }, if (stand.lyricsFill) ({ stand.card(1f, 1f, wordsHigh()).height }) else null, taken)
}

private enum class ColumnPart { Buttons, Playback, Words }

/* The words come last: once the buttons are gone they have the touches where these stood. */
@Composable
private fun TrackView.PlayerColumn(plan: ColumnPlan, words: WordsRoom, start: Dp, places: () -> ColumnPlaces, modifier: Modifier) {
    val column = LocalWindowLayout.current
    Layout(
        modifier = modifier,
        content = {
            Box(modifier = Modifier.layoutId(ColumnPart.Buttons)) {
                when (plan.place) {
                    PrimaryPlace.Row -> Unit
                    PrimaryPlace.PillRow -> buttons.PillRow(more, Modifier.restsWhenUnused())
                    PrimaryPlace.Stack, PrimaryPlace.StackBeside -> buttons.Pills(more, Modifier.restsWhenUnused())
                }
            }
            Column(modifier = Modifier.layoutId(ColumnPart.Playback).restsWhenUnused()) { ColumnPlayback(plan) }
            Column(modifier = Modifier.layoutId(ColumnPart.Words)) {
                val beside = Modifier.widthIn(max = if (plan.place == PrimaryPlace.StackBeside) column.besidePillsWidth else Dp.Unspecified)
                if (plan.source) Box(modifier = beside) { Source(plan) }
                ColumnTitle(plan, words, beside)
                if (plan.words.quality) ColumnQuality(plan)
            }
        },
    ) { measurables, constraints ->
        val wide = Constraints(maxWidth = column.columnWidth.roundToPx())
        val (pills, playback, text) = ColumnPart.entries.map { part ->
            measurables.first { it.layoutId == part }.measure(if (part == ColumnPart.Playback) wide.copy(minWidth = wide.maxWidth) else wide)
        }
        words.around = text.height - words.shown
        layout(constraints.maxWidth, constraints.maxHeight) {
            val at = places()
            val left = start.roundToPx()
            val end = left + (column.columnWidth + column.pillsTake).roundToPx()
            /* Fewer pills than the most stand at the end of their room, by the words under them. */
            val spare = if (plan.place == PrimaryPlace.Stack || plan.place == PrimaryPlace.StackBeside && column.artAbove) stackHeight(MOST_PILLS).roundToPx() - pills.height else 0
            pills.place(if (plan.place == PrimaryPlace.PillRow) left else end - pills.width, at.buttons.roundToPx() + spare)
            playback.place(left, at.playback.roundToPx())
            text.place(left, at.words.roundToPx())
        }
    }
}

@Composable
private fun TrackView.ColumnTitle(plan: ColumnPlan, room: WordsRoom, modifier: Modifier) = Title(modifier = modifier, room = room, fits = plan.words.title, blockLines = minOf(plan.words.lines, TITLE_MAX_LINES + LocalWindowLayout.current.nameRows), withNames = plan.words.names, nameStyle = plan.words.nameStyle, titleGap = plan.words.titleGap, below = belowWords(plan), badge = if (plan.words.badge) ({ Quality(below = belowQuality(plan), alone = false, gap = 0.dp, badge = true) }) else null)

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
            val bar = LocalWindowLayout.current.volumeBar(duration)
            TellsOfVolume(hasRoom = bar != null)
            SpeakerAndVolume(
                volume = volume,
                bar = bar,
                onMove = actions.moveVolume,
                onMute = actions.toggleMuted,
                modifier = placed.focusRequester(volumeFocus),
            ) { glyph, name -> speakerLine(placed, glyph, name) }
        },
    )
    if (row) buttons.TransportRow(Modifier.padding(top = plan.gap).aboveLyricsCard().focusProperties { up = speakerFocus }, more, most = plan.transport)
}

@Composable
private fun TrackView.TellsOfVolume(hasRoom: Boolean) {
    if (LocalStillPlayer.current) return
    val shows = lineShowsVolume(wanted = volume != null, hasTrack = true, hasRoom, playerOpen = LocalPlayerGrowth.current?.inFront != false, covered, controlsShown = LocalPlayerControls.current?.shown != false)
    DisposableEffect(shows) {
        actions.volumeInLine(shows)
        onDispose { actions.volumeInLine(false) }
    }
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
    modifier: Modifier,
    room: WordsRoom,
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
        modifier = modifier,
        content = {
            FittedText(
                text = track.title,
                fits = fits,
                color = CasaTheme.colors.text,
                explicit = track.isExplicit,
            )
            FittedText(text = track.title, fits = TrackTitleFitsOneLine, color = CasaTheme.colors.text, explicit = track.isExplicit, modifier = Modifier.clearAndSetSemantics {})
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
        val dot = measurables[2].measure(loose)
        val links = measurables.drop(3).take(names.size)
        val widths = links.map { it.maxIntrinsicWidth(Constraints.Infinity) }
        fun stacks(titleLines: Int, rows: Int) = namesInRows(widths, dot.width, lineRoom - markWidth, free = rows - titleLines)
        val whole = measurables[0].measure(loose)
        val wholeLines = (whole.height / CasaType.trackTitle.lineHeight.toPx()).roundToInt().coerceIn(1, TITLE_MAX_LINES)
        val row = maxOf(links.maxOfOrNull { it.maxIntrinsicHeight(lineRoom) } ?: 0, mark?.height ?: 0)
        fun height(title: Int, stacked: Boolean) = title + titleGap.roundToPx() + row * (if (stacked) links.size else minOf(1, links.size + if (mark == null) 0 else 1))
        room.wanted = height(whole.height, stacks(wholeLines, blockLines))
        /* While a finger may press the buttons over it again, a longer title does with the room of the one before. */
        val cut = room.isShort
        val title = if (cut && wholeLines > 1) measurables[1].measure(loose) else whole
        val titleLines = if (title === whole) wholeLines else 1
        val stacked = stacks(titleLines, blockLines) && !(cut && height(title.height, stacked = true) > room.now)
        stackedNames.set(stacked)
        val shares = if (links.size < 2 || stacked) widths.mapIndexed { i, it -> minOf(it, if (i == widths.lastIndex) lineRoom - markWidth else lineRoom) } else sharedWidths(lineRoom - markWidth - dot.width, widths[0], widths[1]).toList()
        val placed = links.zip(shares) { name, share -> name.measure(loose.copy(maxWidth = share)) }
        val rows = if (stacked) placed.map { listOf(it) } else listOf(if (placed.size == 2) listOf(placed[0], dot, placed[1]) else placed)
        val lines = (rows.dropLast(1) + listOf(rows.last() + listOfNotNull(mark))).filter { it.isNotEmpty() }
        val width = maxOf(title.width, lines.maxOfOrNull { line -> line.sumOf { it.width } - ringRoom } ?: 0).coerceAtMost(loose.maxWidth)
        val namesTop = title.height + titleGap.roundToPx()
        val high = namesTop + lines.sumOf { line -> line.maxOf { it.height } }
        room.shown = high
        layout(width, high) {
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
        NowPlayingLook.VINYL -> {
            val layout = LocalWindowLayout.current
            val deck = layout.vinylPlace.takeIf { layout.vinylShown }
            if (deck != null) Turntable(artUrl = null, names = emptyList(), playing = false, arm = ArmPlace.AT_REST, progress = { 0f }, fit = deck.fit, modifier = Modifier.size(deck.section))
            val (start, top) = when {
                deck == null -> 0.dp to 0.dp
                layout.artAbove -> 0.dp to layout.underArm(layout.height - deck.fit.top - deck.fit.bottom)
                else -> (layout.columnStart - CasaSpace.large) to 0.dp
            }
            Column(
                modifier = Modifier.fillMaxSize().padding(start = start, top = top),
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

private val previewActions = NowPlayingActions({}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, previewPlaylists, {}, { _, _ -> }, {}, {})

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
                WithLyrics(look, state, shown, { 55.0 }, previewActions, panelOpen = false) {
                    NowPlayingScreen(
                        look = look,
                        state = state,
                        quality = previewQuality,
                        noSpeaker = R.string.mini_no_speaker_available,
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
