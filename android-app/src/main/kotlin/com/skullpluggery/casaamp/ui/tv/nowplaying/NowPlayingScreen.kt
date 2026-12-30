package com.skullpluggery.casaamp.ui.tv.nowplaying

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.spring
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.HourglassEmpty
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.audio.FormatParts
import com.skullpluggery.casaamp.core.audio.QualityLine
import com.skullpluggery.casaamp.core.audio.QualityTier
import com.skullpluggery.casaamp.core.image.ArtSize
import com.skullpluggery.casaamp.core.library.PlayingLike
import com.skullpluggery.casaamp.core.library.canBeLiked
import com.skullpluggery.casaamp.core.lyrics.LyricLine
import com.skullpluggery.casaamp.core.lyrics.Lyrics
import com.skullpluggery.casaamp.core.model.Chapter
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType
import com.skullpluggery.casaamp.core.model.RepeatMode
import com.skullpluggery.casaamp.core.model.formatTime
import com.skullpluggery.casaamp.core.playback.MoreAction
import com.skullpluggery.casaamp.core.playback.NowPlaying
import com.skullpluggery.casaamp.core.playback.armPlace
import com.skullpluggery.casaamp.core.playback.PlayingFrom
import com.skullpluggery.casaamp.core.playback.SleepTimer
import com.skullpluggery.casaamp.core.playback.moreActions
import com.skullpluggery.casaamp.core.playback.skipSeconds
import com.skullpluggery.casaamp.core.playback.transportActions
import com.skullpluggery.casaamp.core.providers.ProviderSource
import com.skullpluggery.casaamp.core.theme.NowPlayingLook
import com.skullpluggery.casaamp.core.theme.Themes
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaThemePreview
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.theme.CoverStage
import com.skullpluggery.casaamp.theme.NowPlayingArt
import com.skullpluggery.casaamp.theme.RunsOff
import com.skullpluggery.casaamp.theme.TurntableFit
import com.skullpluggery.casaamp.theme.ThemedBackdrop
import com.skullpluggery.casaamp.ui.common.Artwork
import com.skullpluggery.casaamp.ui.common.CasaPill
import com.skullpluggery.casaamp.ui.common.CasaSurface
import com.skullpluggery.casaamp.ui.common.FittedQualityMark
import com.skullpluggery.casaamp.ui.common.FittedText
import com.skullpluggery.casaamp.ui.common.LinkSeparator
import com.skullpluggery.casaamp.ui.common.LocalWindowLayout
import com.skullpluggery.casaamp.ui.common.PlaybackMessage
import com.skullpluggery.casaamp.ui.common.PlayingFromLine
import com.skullpluggery.casaamp.ui.common.PlaylistChoice
import com.skullpluggery.casaamp.ui.common.TextFit
import com.skullpluggery.casaamp.ui.common.TextLink
import com.skullpluggery.casaamp.ui.common.TextLinkRoom
import com.skullpluggery.casaamp.ui.common.TitleGap
import com.skullpluggery.casaamp.ui.common.TrackTitleFits
import com.skullpluggery.casaamp.ui.common.TrackTitleFitsOneLine
import com.skullpluggery.casaamp.ui.common.byTouch
import com.skullpluggery.casaamp.ui.common.onTouched
import com.skullpluggery.casaamp.ui.common.previewItem
import com.skullpluggery.casaamp.ui.common.previewPlaylists
import com.skullpluggery.casaamp.ui.common.sharedWidths
import com.skullpluggery.casaamp.ui.common.showsPointerControls
import com.skullpluggery.casaamp.ui.common.textOf
import com.skullpluggery.casaamp.ui.common.theme.CasaAmpTheme
import com.skullpluggery.casaamp.ui.common.theme.CasaFocus
import com.skullpluggery.casaamp.ui.common.theme.InitialFocusEffect
import com.skullpluggery.casaamp.ui.common.theme.tryRequestFocus
import com.skullpluggery.casaamp.ui.tv.frame.color
import com.skullpluggery.casaamp.ui.tv.frame.previewNowPlaying
import com.skullpluggery.casaamp.ui.tv.frame.pulledDown
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.roundToInt

private const val DETAILS_WIDTH_FRACTION = 0.46f
private const val LYRICS_START_FRACTION = 0.525f
private const val LYRICS_WIDTH_FRACTION = 0.36f
private const val TITLE_MAX_LINES = 2
private const val TITLE_BLOCK_MAX_LINES = 3
private val messageMaxWidth = 480.dp
private val placeholderArtSize = 200.dp
private val pausedIconSize = 28.dp
private val timesHeight = 24.dp

private val revealOnlyKeys = setOf(
    Key.DirectionUp,
    Key.DirectionDown,
    Key.DirectionLeft,
    Key.DirectionRight,
    Key.DirectionCenter,
    Key.Enter,
    Key.NumPadEnter,
)

class NowPlayingActions(
    val playPause: () -> Unit,
    val next: () -> Unit,
    val previous: () -> Unit,
    val skip: (Int) -> Unit,
    val seek: (seconds: Int) -> Unit,
    val toggleShuffle: () -> Unit,
    val cycleRepeat: () -> Unit,
    val cycleSleepTimer: () -> Unit,
    val openPage: (MediaItem) -> Unit,
    val toggleLike: (PlayingLike) -> Unit,
    val playlists: PlaylistChoice,
    val browse: () -> Unit,
)

internal enum class ControlsFocus { Screen, Browse, FirstControl }

/* Where focus goes when the controls show or hide, or the arrangement changes under them. With nothing playing the
   controls always show, and Browse music is the first of them. Null with a panel
   open: the panel holds focus, and closing it returns focus where it came from. */
internal fun controlsFocus(controlsVisible: Boolean, hasTrack: Boolean, panelOpen: Boolean): ControlsFocus? = when {
    panelOpen -> null
    !hasTrack -> ControlsFocus.Browse
    !controlsVisible -> ControlsFocus.Screen
    else -> ControlsFocus.FirstControl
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
    like: PlayingLike?,
    actions: NowPlayingActions,
    panelOpen: Boolean,
    onOpenQueue: (returnFocus: List<FocusRequester>) -> Unit,
    onOpenSpeakers: (returnFocus: List<FocusRequester>) -> Unit,
    onOpenAudioPath: (returnFocus: List<FocusRequester>) -> Unit,
    partyOffered: Boolean,
    onOpenParty: (returnFocus: List<FocusRequester>) -> Unit,
    onBack: () -> Unit,
    controls: ControlsVisibility = rememberControlsVisibility(),
    onHold: (() -> Unit)? = null,
) {
    val track = state?.takeIf { it.hasTrack }
    val screenFocus = remember { FocusRequester() }
    val firstControlFocus = remember { FocusRequester() }
    val speakerFocus = remember { FocusRequester() }
    val browseFocus = remember { FocusRequester() }
    val queueFocus = remember { FocusRequester() }
    val qualityFocus = remember { FocusRequester() }
    val barFocus = remember { FocusRequester() }
    val swallowed = remember { mutableSetOf<Key>() }
    val layout = LocalWindowLayout.current
    val pointer = showsPointerControls()
    val vinyl = look == NowPlayingLook.VINYL
    /* The artwork stands apart from a column with the text and the controls: always so for a turntable. */
    val column = vinyl || !layout.coverBehindText
    val more = remember { MoreMenu() }
    val controlsShown = remember(controls) { derivedStateOf { controls.visible } }
    val controlsVisible = controls.visible || track == null
    /* With nothing playing the timer's button shows only for a timer that runs. It stays once it is off: it has focus then. */
    var timerSeen by remember { mutableStateOf(false) }
    LaunchedEffect(sleepTimer) { if (sleepTimer != SleepTimer.Off) timerSeen = true }

    val layers = LocalPlayerLayers.current
    layers.Holds(PlayerLayer.More, isOpen = { more.open }, close = more::close)
    if (layout.television) BackHandler { if (controls.visible && track != null) controls.hide() else onBack() }
    InitialFocusEffect { (if (track == null) browseFocus else screenFocus).requestFocus() }
    var menuOpen by remember { mutableStateOf(false) }
    val lyricsPlace = lyricsPlaceOf(track, lyrics, layout.television)
    val lyricsShow = lyricsPlace == LyricsPlace.InPlayer
    val lyricsStage = LocalLyricsStage.current
    val cardEase = rememberCardEase()
    val arrangement = if (column) LyricsArrangement.UnderControls else LyricsArrangement.BesideControls
    val lyricsUse = remember { LyricsUse() }
    val pane = lyrics.takeIf { lyricsShow }
    val lyricsFocus = lyricsUse.lines.takeIf { pane?.lyrics is Lyrics.Synced }
    /* A touch layout keeps so few controls on its surface that they never need to make way. */
    val stays = !layout.television
    val scrub = remember(track?.speakerId, track?.trackRef, track?.title, track?.duration) { Scrub() }
    LaunchedEffect(panelOpen, menuOpen, stays, scrub.held) { controls.hold(panelOpen || menuOpen || stays || scrub.held) }
    /* A change of look while the controls show replaces the focused control with the other arrangement's, and the queue
       ending removes the transport, so both place focus again. */
    LaunchedEffect(controlsVisible, column, track != null) {
        when (controlsFocus(controlsVisible, hasTrack = track != null, panelOpen)) {
            ControlsFocus.Screen -> screenFocus.tryRequestFocus()
            ControlsFocus.Browse -> browseFocus.tryRequestFocus()
            ControlsFocus.FirstControl -> firstControlFocus.tryRequestFocus()
            null -> Unit
        }
    }
    /* The next track can have no page behind the line or name that had focus, or no synced lyrics, and then nothing gives
       the focus back. */
    val controlFocused = remember { AtomicBoolean() }
    LaunchedEffect(track?.artistPage != null, track?.albumPage != null, track?.sourceBeyondTrack?.page != null, lyricsFocus != null) {
        withFrameNanos { }
        if (controls.visible && !panelOpen && !controlFocused.get()) firstControlFocus.tryRequestFocus()
    }

    /* A touch layout's controls never hide, so no key reveals them: the first one after a finger brings the focus itself. */
    val touch = byTouch()
    LaunchedEffect(touch) {
        withFrameNanos { }
        if (touch || layout.television || panelOpen || controlFocused.get()) return@LaunchedEffect
        (if (more.open) more.firstFocus else if (track == null) browseFocus else firstControlFocus).tryRequestFocus()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pulledDown { layers?.close(PlayerLayer.Sheet) == true }
            .then(if (lyricsStage == null) Modifier else Modifier.behindLyrics(lyricsStage))
            .onTouched { if (controls.visible) controls.poke() }
            .pointerInput(controls) { detectTapGestures { controls.poke() } }
            .then(if (onHold == null || more.open) Modifier else Modifier.heldStill(onHold))
            .onPreviewKeyEvent { event ->
                when {
                    event.key == Key.Back -> false
                    event.type == KeyEventType.KeyDown -> {
                        val revealing = !controlsVisible
                        controls.poke()
                        when {
                            event.key in swallowed -> true
                            revealing && event.key in revealOnlyKeys -> swallowed.add(event.key)
                            else -> false
                        }
                    }
                    event.type == KeyEventType.KeyUp -> swallowed.remove(event.key)
                    else -> false
                }
            }
            .onFocusChanged { controlFocused.set(it.hasFocus && !it.isFocused) }
            .focusRequester(screenFocus)
            .focusable(),
    ) {
        if (track == null) {
            NothingPlaying(
                title = stringResource(noSpeaker.takeIf { state == null } ?: R.string.mini_nothing_playing),
                vinyl = vinyl,
                onBrowse = actions.browse,
                browseModifier = Modifier.focusRequester(browseFocus).focusProperties {
                    right = speakerFocus
                    down = speakerFocus
                },
            )
        }
        val speakerName = state?.let { speakerLabel(it) } ?: stringResource(R.string.action_speakers)
        val speakerAvailable = state?.speakerAvailable != false
        val modes = track?.takeIf { it.canReorder }?.let { PlaybackModes(it.shuffle, it.repeat) }
        val openSpeakers = { onOpenSpeakers(listOf(speakerFocus, screenFocus)) }
        val sideButtons: @Composable (Modifier) -> Unit = { placement ->
            AnimatedVisibility(
                visible = sideButtonsShow(arrangement, controlsVisible, lyricsUse.focused),
                enter = slideInHorizontally { it / 4 },
                exit = slideOutHorizontally { it / 4 },
                modifier = placement,
            ) {
                SideButtons(
                    modifier = fadeWithoutLayer(),
                    speakerName = speakerName,
                    speakerAvailable = speakerAvailable,
                    labels = when {
                        column && track != null -> SideLabels.AboveRow
                        pane != null -> SideLabels.OverLyrics
                        else -> SideLabels.Beside
                    },
                    modes = modes,
                    lyrics = track?.takeIf { it.canHaveLyrics }?.let { lyrics },
                    sleepTimer = sleepTimer.takeIf { track != null || timerSeen },
                    showQueue = track == null || track.hasQueue,
                    playingItem = track?.playingItem?.takeIf { it.canBeLiked },
                    like = like.takeIf { track != null },
                    speakerFocus = speakerFocus,
                    queueFocus = queueFocus,
                    lyricsFocus = lyricsFocus,
                    onOpenSpeakers = openSpeakers,
                    onToggleLike = actions.toggleLike,
                    playlists = actions.playlists,
                    onMenu = { menuOpen = it },
                    onCycleSleepTimer = actions.cycleSleepTimer,
                    onToggleShuffle = actions.toggleShuffle,
                    onCycleRepeat = actions.cycleRepeat,
                    onOpenQueue = { onOpenQueue(listOf(queueFocus, speakerFocus, screenFocus)) },
                )
            }
        }
        val speakerLine: @Composable (Modifier) -> Unit = { SpeakerLine(speakerName, speakerAvailable, openSpeakers, it.focusRequester(speakerFocus)) }
        if (track != null) {
            val sideFocus = if (track.hasQueue) queueFocus else speakerFocus
            val qualityLine = QualityLineShown(quality, qualityFocus) { onOpenAudioPath(listOf(qualityFocus, firstControlFocus, screenFocus)) }
            val view = TrackView(track, qualityLine, position, actions, controls.visible || pointer, firstControlFocus, speakerFocus, sideFocus, message, sideButtons, pane, arrangement, lyricsUse, controlsShown, barFocus, scrub, PlayerButtonState(track, like, actions, firstControlFocus), more, speakerLine)
            if (column) view.ColumnLayout(look, cardEase) else view.CoverLayout()
        }
        if (track == null && !layout.television) {
            speakerLine(Modifier.align(Alignment.BottomCenter).padding(bottom = layout.edges.bottom))
            MoreButton(more, MoreSize, Modifier.align(Alignment.BottomEnd).padding(end = layout.textEdges.end, bottom = layout.edges.bottom))
        }
        if (lyricsStage != null && lyricsPlace == LyricsPlace.InCard && layout.lyricsCard > 0.dp) Box(modifier = Modifier.fillMaxSize().cardComesIn(cardEase)) { LyricsCard(lyricsStage, lyrics.lyrics, lyrics.shiftMs, position) }
        if (!layout.television) {
            SheetHandle(R.string.now_playing_close, { layers?.close(PlayerLayer.Sheet) }, Modifier.align(Alignment.TopCenter).padding(top = layout.insets.top))
            val back = listOf(more.focus, screenFocus)
            MoreActions(
                menu = more,
                actions = moreActions(
                    playing = state,
                    lyricsUseful = !lyrics.on || lyrics.present,
                    timerOffered = track != null || timerSeen,
                    streamKnown = quality != null,
                    partyOffered = partyOffered,
                ),
                state = MoreState(speakerName, modes, lyrics, sleepTimer, track?.playingItem, actions.playlists),
            ) { action ->
                when (action) {
                    MoreAction.SPEAKER -> onOpenSpeakers(back)
                    MoreAction.QUEUE -> onOpenQueue(back)
                    MoreAction.SHUFFLE -> actions.toggleShuffle()
                    MoreAction.REPEAT -> actions.cycleRepeat()
                    MoreAction.SLEEP_TIMER -> actions.cycleSleepTimer()
                    MoreAction.LYRICS -> if (lyricsStage != null && lyricsPlace == LyricsPlace.InCard && layout.lyricsCard == 0.dp) {
                        more.close()
                        lyricsStage.show()
                    } else {
                        lyrics.toggle()
                    }
                    MoreAction.AUDIO_PATH -> onOpenAudioPath(back)
                    MoreAction.PARTY -> onOpenParty(back)
                    MoreAction.ADD_TO_PLAYLIST -> Unit
                }
            }
        }
        if (layout.television && (track == null || !column)) {
            sideButtons(
                Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = layout.textEdges.end, bottom = layout.edges.bottom),
            )
        }
    }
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
)

/* What both arrangements show for a track. Cover and vinyl mode place the same pieces, so the focus
   order and the remote model are the same in both. Each arrangement keeps its pieces at the same place in
   the composition with lyrics and without, so a focused control keeps focus when the lyrics come or go. */
private class TrackView(
    val track: NowPlaying,
    val quality: QualityLineShown,
    val position: () -> Double,
    val actions: NowPlayingActions,
    val controlsVisible: Boolean,
    val playPauseFocus: FocusRequester,
    val speakerFocus: FocusRequester,
    val sideFocus: FocusRequester,
    val message: PlaybackMessage?,
    val sideButtons: @Composable (Modifier) -> Unit,
    val pane: LyricsShown?,
    val arrangement: LyricsArrangement,
    val lyricsUse: LyricsUse,
    val controlsShown: State<Boolean>,
    val barFocus: FocusRequester,
    val scrub: Scrub,
    val buttons: PlayerButtonState,
    val more: MoreMenu,
    val speakerLine: @Composable (Modifier) -> Unit,
) {
    val seekable: Boolean = controlsVisible && track.canSeek && (track.duration ?: 0) > 0
}

/* With lyrics, the mockup's arrangement: the cover at the left, the details under it, the lyrics on the
   right. Without, the cover and the details stand in the middle and the message moves to the left. */
@Composable
private fun TrackView.CoverLayout() {
    val centred = pane == null
    val layout = LocalWindowLayout.current
    val screenWidth = layout.width
    val (start, top, end, bottom) = layout.textEdges
    val detailsWidth = screenWidth * DETAILS_WIDTH_FRACTION
    var detailsTop by remember { mutableFloatStateOf(1f) }
    Box(modifier = Modifier.fillMaxSize()) {
        NowPlayingArt(
            look = NowPlayingLook.COVER,
            artUrl = track.artUrl(ArtSize.S1024),
            playing = track.isHeard,
            centred = centred,
            textTop = { detailsTop },
            modifier = Modifier.lyricsArt(),
        )
        Column(
            horizontalAlignment = if (centred) Alignment.CenterHorizontally else Alignment.Start,
            modifier = Modifier
                .align(if (centred) Alignment.BottomCenter else Alignment.BottomStart)
                .onPlaced { placed -> placed.parentLayoutCoordinates?.let { detailsTop = placed.positionInParent().y / it.size.height } }
                .width(detailsWidth)
                .padding(start = if (centred) 0.dp else start, bottom = bottom),
        ) {
            Source(centred)
            Title(centred)
            Quality(centred, below = barFocus.takeIf { seekable })
            Spacer(modifier = Modifier.height(CasaSpace.medium))
            Playback(aboveBar = quality.focus.takeIf { track.hasQueue })
        }
        if (pane != null) {
            Row(modifier = Modifier.fillMaxSize()) {
                Spacer(modifier = Modifier.weight(LYRICS_START_FRACTION))
                Lyrics(pane, Modifier.weight(LYRICS_WIDTH_FRACTION).fillMaxHeight().padding(top = top, bottom = bottom))
                Spacer(modifier = Modifier.weight(1 - LYRICS_START_FRACTION - LYRICS_WIDTH_FRACTION))
            }
        }
        Message(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(
                    start = if (centred) start else detailsWidth + CasaSpace.large,
                    bottom = bottom,
                )
                .width(if (centred) (screenWidth - detailsWidth) / 2 - end - CasaSpace.large else messageMaxWidth)
                .height(TransportHeight),
            overLyrics = pane != null,
        )
    }
}

@Composable
private fun TrackView.Lyrics(shown: LyricsShown, modifier: Modifier) {
    val duration = track.duration?.takeIf { it > 0 && track.canSeek }
    /* In the column the lyrics are out of sight while a message shows, and nothing unseen takes a tap. */
    val covered = message != null && arrangement != LyricsArrangement.BesideControls
    val onSeek: ((Int) -> Unit)? = remember(scrub, actions, duration, covered) {
        duration?.takeUnless { covered }?.let {
            { seconds ->
                scrub.goTo(seconds.toDouble() / it)
                actions.seek(seconds)
            }
        }
    }
    LyricsView(
        shown = shown,
        position = position,
        duration = track.duration,
        controlsShown = controlsShown,
        arrangement = arrangement,
        use = lyricsUse,
        focusable = controlsVisible,
        left = playPauseFocus,
        up = when {
            arrangement == LyricsArrangement.BesideControls -> FocusRequester.Cancel
            track.hasQueue -> quality.focus
            else -> FocusRequester.Default
        },
        right = if (arrangement == LyricsArrangement.UnderControls) playPauseFocus else speakerFocus,
        onSeek = onSeek,
        modifier = modifier,
    )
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
    val fit = vinyl?.fit ?: TurntableFit(RunsOff.START)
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
        !layout.artShown -> column(Modifier.fillMaxSize().padding(start = start, end = end, top = top, bottom = bottom))
        layout.artAbove -> Column(modifier = Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            art(fit, vinyl?.modifier ?: Modifier.heightIn(max = layout.artMaxHeight + top).fillMaxSize())
            column(Modifier.weight(1f).fillMaxWidth().padding(start = start, end = end, top = CasaSpace.medium, bottom = bottom))
        }
        else -> Row(modifier = Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            art(fit, vinyl?.modifier ?: Modifier.fillMaxHeight().widthIn(max = layout.artMaxWidth))
            column(Modifier.weight(1f).fillMaxHeight().then(if (margins) Modifier.padding(start = CasaSpace.large, end = end, top = top, bottom = bottom) else Modifier))
        }
    }
}

/* Title, then the middle (the lyrics, and the side buttons in a row at its bottom while the controls show), then the
   progress bar and transport. The title stays at the top with the controls and without. The message stands at the
   middle's top, clear of the side buttons; the lyrics step aside for it. */
@Composable
private fun TrackView.ColumnLayout(look: NowPlayingLook, cardEase: CardEase) {
    val artUrl = track.artUrl(ArtSize.S1024)
    if (look == NowPlayingLook.COVER) LocalWindowLayout.current.let { CoverStage(artUrl = artUrl, place = coverPlace(it), statusBar = it.insets.top) }
    ArtAndColumn(
        look = look,
        art = { fit, modifier ->
            when (look) {
                NowPlayingLook.COVER -> Spacer(modifier = modifier.fillMaxSize().lyricsArt())
                NowPlayingLook.VINYL -> NowPlayingArt(
                    look = look,
                    artUrl = artUrl,
                    playing = track.isHeard,
                    fit = fit,
                    arm = track.armPlace,
                    drawnHeight = easedTurntableHeight(cardEase, LocalWindowLayout.current),
                    progress = { track.duration?.takeIf { it > 0 }?.let { (position() / it).toFloat() } ?: 0f },
                    names = listOf(track.title, track.artist).filter { it.isNotEmpty() },
                    modifier = modifier.lyricsArt(),
                )
            }
        },
    ) { modifier ->
        val layout = LocalWindowLayout.current
        if (!layout.television) TouchColumn(look, modifier.lyricsColumn().easedOverCard(cardEase, layout)) else Column(modifier = modifier) {
            if (layout.columnHoldsSource) Source()
            Title(fits = if (layout.columnShort) TrackTitleFitsOneLine else TrackTitleFits, blockLines = if (layout.columnShort) TITLE_MAX_LINES else TITLE_BLOCK_MAX_LINES)
            Quality(below = speakerFocus)
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                if (pane != null) Lyrics(pane, Modifier.fillMaxSize().padding(top = CasaSpace.medium).graphicsLayer { alpha = if (message == null) 1f else 0f })
                Message(modifier = Modifier.align(Alignment.TopStart).padding(vertical = CasaSpace.medium))
                sideButtons(
                    Modifier
                        .align(Alignment.BottomStart)
                        .padding(vertical = CasaSpace.small)
                        .focusProperties {
                            if (track.hasQueue) up = quality.focus
                            down = if (seekable) barFocus else playPauseFocus
                        },
                )
            }
            Playback(aboveBar = speakerFocus)
        }
    }
}

/* A touch layout's column: all of it stands at the bottom, right over the lyrics' card, and what is left above is free
   for a message, which may reach over the artwork. */
@Composable
private fun TrackView.TouchColumn(look: NowPlayingLook, modifier: Modifier) {
    val layout = LocalWindowLayout.current
    val plan = columnPlan(look, track.transportActions, layout, timed = (track.duration ?: 0) > 0)
    Column(modifier = modifier) {
        val free = Modifier.weight(1f).fillMaxWidth()
        when (plan.place) {
            /* The controls get their height first, however high the words turn out to be. */
            PrimaryPlace.Row -> Column(modifier = free) {
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) { TouchMessage() }
                Column(modifier = Modifier.reachingUp()) {
                    if (plan.source) Source()
                    TitleAndButtons(plan)
                }
            }
            PrimaryPlace.Stack -> {
                Box(modifier = free) {
                    TouchMessage(Modifier.padding(end = PillsWidth + BesideGap))
                    buttons.Pills(Modifier.align(Alignment.BottomEnd).wrapContentHeight(Alignment.Bottom, unbounded = true))
                }
                Spacer(modifier = Modifier.height(stackGap))
                MoreAndTitle(plan)
            }
            PrimaryPlace.StackBeside -> {
                Row(modifier = free, horizontalArrangement = Arrangement.spacedBy(BesideGap), verticalAlignment = Alignment.Bottom) {
                    Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                        Box(modifier = Modifier.weight(1f).fillMaxWidth()) { TouchMessage() }
                        MoreAndTitle(plan, Modifier.reachingUp())
                    }
                    buttons.Pills()
                }
                if (plan.qualityBelow) Box(modifier = Modifier.padding(start = MoreSize + BesideGap)) { TouchQuality(plan) }
            }
        }
        TouchPlayback(plan)
    }
}

@Composable
private fun TrackView.TouchMessage(modifier: Modifier = Modifier) =
    Message(modifier.fillMaxSize().wrapContentHeight(Alignment.Bottom, unbounded = true).padding(vertical = CasaSpace.small), overLyrics = true)

/* Words higher than their room pass its top, and none of them is cut. */
private fun Modifier.reachingUp() = wrapContentHeight(Alignment.Bottom, unbounded = true)

@Composable
private fun TrackView.TitleAndButtons(plan: ColumnPlan) {
    Row(horizontalArrangement = Arrangement.spacedBy(BesideGap)) {
        Box(modifier = Modifier.weight(1f)) { TouchTitle(plan) }
        buttons.LikeAndMore(more)
    }
    if (plan.words.quality) TouchQuality(plan)
}

@Composable
private fun TrackView.TouchTitle(plan: ColumnPlan) = Title(fits = plan.words.title, blockLines = plan.words.lines, withNames = plan.words.names, nameStyle = plan.words.nameStyle, titleGap = plan.words.titleGap)

@Composable
private fun TrackView.TouchQuality(plan: ColumnPlan) = Quality(below = barFocus.takeIf { seekable } ?: speakerFocus, gap = plan.gap)

@Composable
private fun TrackView.MoreAndTitle(plan: ColumnPlan, modifier: Modifier = Modifier) {
    Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(BesideGap), verticalAlignment = Alignment.CenterVertically) {
        MoreButton(more, MoreSize, Modifier.focusProperties { up = playPauseFocus })
        Column(modifier = Modifier.weight(1f)) {
            if (plan.source) Source()
            TouchTitle(plan)
            if (plan.words.quality && !plan.qualityBelow) TouchQuality(plan)
        }
    }
}

@Composable
private fun TrackView.TouchPlayback(plan: ColumnPlan) {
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
            down = speakerFocus,
            modifier = Modifier.padding(top = plan.gap).neverHeld().focusRequester(barFocus).focusProperties { if (track.hasQueue) up = quality.focus },
        )
    }
    TimesAndSpeaker(
        below = LocalWindowLayout.current.speakerBelowTimes,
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
            speakerLine(
                (if (row) Modifier else Modifier.aboveLyricsCard()).focusProperties {
                    if (seekable) up = barFocus
                    if (row) down = playPauseFocus
                },
            )
        },
    )
    if (row) buttons.TransportRow(Modifier.padding(top = plan.gap).aboveLyricsCard().focusProperties { up = speakerFocus }, most = plan.transport)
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

/* Down goes past the names where neither opens anything: a side button can be nearer than the quality. */
@Composable
private fun TrackView.Source(centred: Boolean = false) {
    val from = track.sourceBeyondTrack ?: return
    PlayingFromLine(
        from = from,
        onOpenPage = actions.openPage,
        focusable = controlsVisible,
        modifier = Modifier
            .then(if (centred) Modifier else Modifier.offset(x = -TextLinkRoom))
            .focusProperties { if (track.artistPage == null && track.albumPage == null) down = quality.focus },
    )
}

/* The title and the names under it share three lines. The artist and the album stand on one line; when they do not
   fit there and the title leaves two, each takes its own, else they share the one, cut short. In a low column the
   title keeps to one line and so do the names. */
@Composable
private fun TrackView.Title(
    centred: Boolean = false,
    fits: List<TextFit> = TrackTitleFits,
    blockLines: Int = TITLE_BLOCK_MAX_LINES,
    withNames: Boolean = true,
    nameStyle: TextStyle = CasaType.rowTitle,
    titleGap: Dp = TitleGap,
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
                textAlign = if (centred) TextAlign.Center else TextAlign.Start,
            )
            LinkSeparator(nameStyle)
            names.forEachIndexed { index, (name, page) ->
                val linkBelow = names.drop(index + 1).any { (_, below) -> below != null }
                TextLink(
                    text = name,
                    style = nameStyle,
                    onClick = page?.let { { actions.openPage(it) } },
                    focusable = controlsVisible,
                    /* In the vinyl arrangement a long name also reaches over the side buttons, which can be nearer. */
                    modifier = Modifier.focusProperties { if (!(stackedNames.get() && linkBelow)) down = quality.focus },
                )
            }
        },
    ) { measurables, constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val ringRoom = TextLinkRoom.roundToPx()
        val lineRoom = loose.maxWidth + ringRoom
        val title = measurables[0].measure(loose)
        val titleLines = (title.height / CasaType.trackTitle.lineHeight.toPx()).roundToInt().coerceIn(1, TITLE_MAX_LINES)
        val dot = measurables[1].measure(loose)
        val links = measurables.drop(2)
        val widths = links.map { it.maxIntrinsicWidth(Constraints.Infinity) }
        val stacked = widths.sum() + dot.width > lineRoom && blockLines - titleLines >= links.size
        stackedNames.set(stacked)
        val shares = if (links.size < 2 || stacked) widths.map { minOf(it, lineRoom) } else sharedWidths(lineRoom - dot.width, widths[0], widths[1]).toList()
        val placed = links.zip(shares) { name, share -> name.measure(loose.copy(maxWidth = share)) }
        val lines = if (stacked) placed.map { listOf(it) } else listOf(if (placed.size == 2) listOf(placed[0], dot, placed[1]) else placed).filter { it.isNotEmpty() }
        val width = maxOf(title.width, lines.maxOfOrNull { line -> line.sumOf { it.width } - ringRoom } ?: 0).coerceAtMost(loose.maxWidth)
        val namesTop = title.height + titleGap.roundToPx()
        layout(width, namesTop + lines.sumOf { line -> line.maxOf { it.height } }) {
            title.place(if (centred) (width - title.width) / 2 else 0, 0)
            lines.fold(namesTop) { y, line ->
                val height = line.maxOf { it.height }
                line.fold(if (centred) (width - line.sumOf { it.width }) / 2 else -ringRoom) { x, part ->
                    part.place(x, y + (height - part.height) / 2)
                    x + part.width
                }
                y + height
            }
        }
    }
}

@Immutable
class QualityLineShown(val line: QualityLine?, val focus: FocusRequester, val open: () -> Unit)

/* What really plays, under the title, shown at rest and never moving. With the controls shown it takes focus and OK
   opens the audio path. For a queue its room is kept while the next stream is not known yet, so the title stays put. */
@Composable
private fun TrackView.Quality(centred: Boolean = false, below: FocusRequester?, gap: Dp = CasaSpace.small) {
    val line = quality.line
    if (line == null && !track.hasQueue) return
    CasaSurface(
        onClick = quality.open,
        pressable = controlsVisible,
        modifier = Modifier
            .padding(top = gap)
            .then(if (centred) Modifier else Modifier.offset(x = -CasaSpace.small))
            .height(LocalWindowLayout.current.qualityHeight)
            .focusRequester(quality.focus)
            .focusProperties {
                canFocus = controlsVisible && (line != null || track.hasQueue)
                below?.let { down = it }
            },
        shape = ClickableSurfaceDefaults.shape(CasaTheme.shapes.pill),
        colors = CasaFocus.colors(container = Color.Transparent),
        border = CasaFocus.border(CasaTheme.shapes.pill),
        scale = CasaFocus.scale,
    ) {
        Box(modifier = Modifier.fillMaxHeight().padding(horizontal = CasaSpace.small), contentAlignment = Alignment.CenterStart) {
            line?.let { FittedQualityMark(it, style = CasaType.body) }
        }
    }
}

@Composable
private fun TrackView.Message(modifier: Modifier = Modifier, overLyrics: Boolean = false) {
    Box(modifier = modifier.semantics { liveRegion = LiveRegionMode.Polite }, contentAlignment = Alignment.CenterStart) {
        message?.let {
            Text(
                text = textOf(it),
                style = CasaType.body,
                color = it.tone.color,
                modifier = Modifier.widthIn(max = messageMaxWidth).then(if (overLyrics) Modifier.labelBacking() else Modifier),
            )
        }
    }
}

@Composable
private fun TrackView.Playback(aboveBar: FocusRequester?) {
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
            down = playPauseFocus,
            modifier = Modifier.neverHeld().focusRequester(barFocus).focusProperties { aboveBar?.let { up = it } },
        )
        Spacer(modifier = Modifier.height(CasaSpace.small))
    } else {
        Spacer(modifier = Modifier.height(CasaSpace.medium))
    }
    TimeRow(
        track = track,
        elapsed = elapsed,
        scrub = scrub,
        duration = duration,
        controlsVisible = controlsVisible,
        playPauseFocus = playPauseFocus,
        up = if (seekable) barFocus else FocusRequester.Default,
        right = sideFocus,
        actions = actions,
    )
}

@Composable
private fun TimeRow(
    track: NowPlaying,
    elapsed: State<Double>,
    scrub: Scrub,
    duration: Int?,
    controlsVisible: Boolean,
    playPauseFocus: FocusRequester,
    up: FocusRequester,
    right: FocusRequester,
    actions: NowPlayingActions,
) {
    // Its own layer: the elapsed time changes every second, and redrawing it must not redraw the screen.
    /* With the two skips the buttons fill the row, so the times stand above them. */
    val height = TransportHeight + if (track.isSpoken) timesHeight else 0.dp
    Box(modifier = Modifier.fillMaxWidth().height(height).graphicsLayer()) {
        if (duration != null) {
            ElapsedTime(position = elapsed, duration = duration, scrub = scrub, modifier = Modifier.align(Alignment.TopStart))
            Text(
                text = formatTime(duration.toDouble()),
                style = CasaType.timecode,
                color = CasaTheme.colors.textSecondary,
                modifier = Modifier.align(Alignment.TopEnd),
            )
        }
        if (track.isRadio) {
            Text(text = stringResource(R.string.now_playing_live_radio), style = CasaType.body, color = CasaTheme.colors.textSecondary, modifier = Modifier.align(Alignment.TopStart))
        }
        if (!track.showsPlaying && !controlsVisible) {
            Icon(
                imageVector = if (track.showsStarting) Icons.Rounded.HourglassEmpty else Icons.Rounded.Pause,
                contentDescription = stringResource(if (track.showsStarting) R.string.playback_starting else R.string.speaker_paused),
                tint = CasaTheme.colors.textSecondary,
                modifier = Modifier.align(Alignment.TopCenter).size(pausedIconSize),
            )
        }
        AnimatedVisibility(
            visible = controlsVisible,
            enter = EnterTransition.None,
            exit = ExitTransition.None,
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            Transport(
                modifier = fadeWithoutLayer().aboveLyricsCard(),
                isPlaying = track.isPlaying,
                showsStarting = track.showsStarting,
                canSkip = track.canSkip,
                skipSeconds = track.skipSeconds.takeIf { track.skipsSeconds },
                playPauseFocus = playPauseFocus,
                up = up,
                right = right,
                onPrevious = actions.previous,
                onPlayPause = actions.playPause,
                onNext = actions.next,
                onSkip = actions.skip,
            )
        }
    }
}

/* The built-in fades draw the content into an offscreen layer the size of its bounds, which cuts a focused
   button that has grown past them, for as long as the fade runs: on a slow TV, long enough to see. This
   fade applies the alpha to each drawing instead, at the built-in fades' speed, so nothing is cut and no layer is
   allocated. */
@Composable
private fun AnimatedVisibilityScope.fadeWithoutLayer(): Modifier {
    val alpha by transition.animateFloat(transitionSpec = { spring(stiffness = Spring.StiffnessMediumLow) }, label = "fade") {
        if (it == EnterExitState.Visible) 1f else 0f
    }
    return Modifier.graphicsLayer {
        this.alpha = alpha
        compositingStrategy = CompositingStrategy.ModulateAlpha
    }
}

@Composable
private fun speakerLabel(state: NowPlaying): String =
    if (state.speakerAvailable) state.speakerName else stringResource(R.string.speaker_name_unavailable, state.speakerName)

/* The empty deck in vinyl, a placeholder cover otherwise. The side buttons name the speaker. */
@Composable
private fun NothingPlaying(title: String, vinyl: Boolean, onBrowse: () -> Unit, browseModifier: Modifier) {
    val words: @Composable () -> Unit = {
        Text(text = title, style = CasaType.screenTitle, color = CasaTheme.colors.text, textAlign = TextAlign.Center)
        CasaPill(text = stringResource(R.string.now_playing_browse), onClick = onBrowse, icon = Icons.Rounded.LibraryMusic, modifier = browseModifier)
    }
    if (vinyl) {
        ArtAndColumn(
            look = NowPlayingLook.VINYL,
            art = { fit, modifier -> NowPlayingArt(look = NowPlayingLook.VINYL, artUrl = null, playing = false, fit = fit, modifier = modifier) },
            margins = false,
        ) { modifier ->
            Column(
                modifier = modifier,
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(CasaSpace.large, Alignment.CenterVertically),
            ) { words() }
        }
    } else {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(CasaSpace.large, Alignment.CenterVertically),
        ) {
            Artwork(url = null, modifier = Modifier.size(placeholderArtSize), shape = CasaTheme.shapes.art)
            words()
        }
    }
}

private val previewActions = NowPlayingActions({}, {}, {}, {}, {}, {}, {}, {}, {}, {}, previewPlaylists, {})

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
private fun NowPlayingPreview(
    state: NowPlaying?,
    controlsVisible: Boolean,
    look: NowPlayingLook = NowPlayingLook.COVER,
    lyrics: Lyrics = previewLyrics,
) {
    CasaThemePreview(Themes.dynamic) {
        CasaAmpTheme {
            Box(modifier = Modifier.fillMaxSize()) {
                ThemedBackdrop()
                NowPlayingScreen(
                    look = look,
                    state = state,
                    quality = previewQuality,
                    noSpeaker = R.string.mini_no_speaker_available,
                    message = null,
                    position = { 55.0 },
                    lyrics = LyricsShown(lyrics, present = lyrics != Lyrics.None, on = true, toggle = {}, shiftMs = 0, stepShift = {}),
                    sleepTimer = SleepTimer.Minutes(27),
                    like = state?.playingItem?.let { PlayingLike(state.speakerId, it) },
                    actions = previewActions,
                    panelOpen = false,
                    onOpenQueue = {},
                    onOpenSpeakers = {},
                    onOpenAudioPath = {},
                    partyOffered = false,
                    onOpenParty = {},
                    onBack = {},
                    controls = rememberControlsVisibility(initiallyVisible = controlsVisible),
                )
            }
        }
    }
}

@Preview(device = "id:tv_1080p")
@Composable
private fun NowPlayingRestingPreview() = NowPlayingPreview(previewTrack, controlsVisible = false)

@Preview(device = "id:tv_1080p")
@Composable
private fun NowPlayingControlsPreview() = NowPlayingPreview(previewTrack, controlsVisible = true)

@Preview(device = "id:tv_1080p")
@Composable
private fun NowPlayingNothingPreview() =
    NowPlayingPreview(previewTrack.copy(title = "", artist = "", album = "", isPlaying = false), controlsVisible = true)

@Preview(device = "id:tv_1080p")
@Composable
private fun NowPlayingExternalPreview() = NowPlayingPreview(
    previewTrack.copy(hasQueue = false, canSeek = false, queueId = null),
    controlsVisible = true,
)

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
    controlsVisible = true,
    lyrics = Lyrics.None,
)

@Preview(device = "id:tv_1080p")
@Composable
private fun NowPlayingNoLyricsPreview() = NowPlayingPreview(previewTrack, controlsVisible = false, lyrics = Lyrics.None)

@Preview(device = "id:tv_1080p")
@Composable
private fun NowPlayingVinylNoLyricsPreview() = NowPlayingPreview(previewTrack, controlsVisible = false, look = NowPlayingLook.VINYL, lyrics = Lyrics.None)

@Preview(device = "id:tv_1080p")
@Composable
private fun NowPlayingVinylPreview() = NowPlayingPreview(previewTrack, controlsVisible = false, look = NowPlayingLook.VINYL)

@Preview(device = "id:tv_1080p")
@Composable
private fun NowPlayingVinylControlsPreview() = NowPlayingPreview(previewTrack.copy(isPlaying = false), controlsVisible = true, look = NowPlayingLook.VINYL)
