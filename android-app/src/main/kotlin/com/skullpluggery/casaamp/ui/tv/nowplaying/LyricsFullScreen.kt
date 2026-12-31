/*
 * Contains parts adapted from Mochy Music (https://github.com/realidkroo/Mochy-Music),
 * licensed under the GNU General Public License, version 3. Changed for CasaAmp, 2026.
 */
package com.skullpluggery.casaamp.ui.tv.nowplaying

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.image.ArtSize
import com.skullpluggery.casaamp.core.image.placeholder
import com.skullpluggery.casaamp.core.lyrics.Lyrics
import com.skullpluggery.casaamp.core.lyrics.currentLineIndex
import com.skullpluggery.casaamp.core.lyrics.lineSeekSeconds
import com.skullpluggery.casaamp.core.lyrics.style
import com.skullpluggery.casaamp.core.model.formatTime
import com.skullpluggery.casaamp.core.playback.NowPlaying
import com.skullpluggery.casaamp.core.playback.skipSeconds
import com.skullpluggery.casaamp.core.theme.LyricsLook
import com.skullpluggery.casaamp.core.theme.NowPlayingLook
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.theme.CoverStage
import com.skullpluggery.casaamp.ui.common.LocalWindowLayout
import com.skullpluggery.casaamp.ui.common.TouchTarget
import com.skullpluggery.casaamp.ui.common.WindowLayout
import com.skullpluggery.casaamp.ui.common.byTouch
import com.skullpluggery.casaamp.ui.common.scrolledByKeys
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop

private const val READING_MILLIS = 3_500L

private val pageMargin = 36.dp
private val pageMaxWidth = 600.dp
private val headerCover = 60.dp
internal val headerCoverCorner = 18.dp
private val headerTop = 28.dp
private const val BESIDE_COVER_HEIGHT = 0.47f
private const val BESIDE_WIDTH = 0.42f
private val besideLeast = 280.dp

/* A longer line is hard to follow back to the next one. */
private val linesMaxWidth = 680.dp

/* Lyrics beside the cover and the controls, or between them. */
internal val WindowLayout.lyricsBeside: Boolean get() = !artAbove

/* What the cover and the controls beside the lyrics have of the window: as wide as the cover, and the lines have the rest. */
internal val WindowLayout.lyricsControlsWidth: Dp
    get() = (width * BESIDE_WIDTH).let { most -> (height * BESIDE_COVER_HEIGHT + textEdges.start + CasaSpace.medium).coerceIn(minOf(besideLeast, most), most) }

/* Where the cover and the names above the words end. */
internal fun lyricsHeaderBottom(layout: WindowLayout): Dp =
    layout.handleTop + headerTop + maxOf(headerCover, layout.lineOf(CasaType.rowTitle) + layout.lineOf(CasaType.body)) + CasaSpace.small

/* Beside the cover the words begin where the handle, over the middle of the window, ends. */
internal fun wordsTop(layout: WindowLayout): Dp = maxOf(layout.textEdges.top, layout.handleTop + handleRoom)

/* Around now playing: it makes room for the lyrics' card at the bottom of `player`, and opens the lyrics over it, which then
   hold the focus as a panel does. */
@Composable
fun WithLyrics(
    look: NowPlayingLook,
    state: NowPlaying?,
    lyrics: LyricsShown,
    position: () -> Double,
    actions: NowPlayingActions,
    panelOpen: Boolean,
    player: @Composable (lyricsOpen: Boolean) -> Unit,
) {
    val layout = LocalWindowLayout.current
    val track = state?.takeIf { it.hasTrack }
    val offered = lyrics.offeredFor(track)
    val choice = rememberLyricsChoice()
    val stage = rememberLyricsStage(open = offered && choice.open)
    val carded = offered && layout.holdsLyricsCard(look)
    val scrub = remember(track?.speakerId, track?.trackRef, track?.title, track?.duration) { Scrub() }
    LaunchedEffect(offered) {
        if (!offered) stage.hide() else if (choice.open && !stage.open) stage.show()
        snapshotFlow { stage.open }.drop(1).collect { choice.moved(it, offered) }
    }
    val playersLayout = layout.keepingCardRoom(look, canHaveLyrics = track?.canHaveLyrics == true, lyricsOn = lyrics.on)
    val deck = remember(playersLayout) { playersLayout.vinylDeck }
    WithTravelingCover(stage, look, playersLayout, deck, track?.artUrl(ArtSize.S1024), track?.playingItem.placeholder) {
        if (carded) PageSurface(stage, look, track?.artUrl(ArtSize.S1024))
        CompositionLocalProvider(
            LocalLyricsStage provides stage,
            LocalWindowLayout provides playersLayout,
        ) { player(stage.open) }
        if (track != null) LyricsFullScreen(stage, look, track, lyrics, position, scrub, actions, panelOpen)
    }
}

/* What the lyrics' page stands on, under the player, which fades off it: made ready while the card shows. The turntable's
   page keeps the app's backdrop, as its player does. */
@Composable
private fun PageSurface(stage: LyricsStage, look: NowPlayingLook, artUrl: String?) = when (look) {
    NowPlayingLook.COVER -> CoverStage(artUrl = artUrl, place = null, statusBar = 0.dp, modifier = Modifier.graphicsLayer { alpha = if (stage.progress > 0f) 1f else 0f })
    NowPlayingLook.VINYL -> Unit
}

/* The lyrics over the whole screen. */
@Composable
private fun LyricsFullScreen(
    stage: LyricsStage,
    look: NowPlayingLook,
    track: NowPlaying,
    shown: LyricsShown,
    position: () -> Double,
    scrub: Scrub,
    actions: NowPlayingActions,
    panelOpen: Boolean,
) {
    val layers = LocalPlayerLayers.current
    layers.Holds(PlayerLayer.Lyrics, isOpen = { stage.open }, close = stage::hide)
    if (!stage.shown) return
    val layout = LocalWindowLayout.current
    val colors = CasaTheme.colors
    val playFocus = remember { FocusRequester() }
    val use = remember { LyricsUse() }
    val pull = remember { PagePull() }
    var focused by remember { mutableStateOf(false) }
    KeepsControls(scrub.held || use.timingFocused)
    KeepsFocus(focused, elsewhere = !stage.open || panelOpen, target = playFocus)
    val duration = track.duration?.takeIf { it > 0 && track.canSeek }
    val seek: ((Int) -> Unit)? = remember(scrub, actions, duration) {
        duration?.let {
            { seconds ->
                scrub.goTo(seconds.toDouble() / it)
                actions.seek(seconds)
            }
        }
    }
    val cover: @Composable (Modifier) -> Unit = { modifier -> Spacer(modifier = modifier.lyricsPart(stage) { stage.cover = it }) }
    val handleFocus = remember { FocusRequester() }
    val names: @Composable (Modifier) -> Unit = { modifier ->
        Column(modifier = modifier.comesWithCover(stage)) {
            Text(text = track.title, style = CasaType.rowTitle, fontWeight = FontWeight.Bold, color = colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (track.artist.isNotEmpty()) Text(text = track.artist, style = CasaType.body, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
    val controls: @Composable (Modifier) -> Unit = { modifier -> PageControls(track, position, scrub, actions, playFocus, handleFocus, modifier.risesWithLyrics(stage) { 4 }.restsWhenUnused()) }
    val words: @Composable (Modifier) -> Unit = { modifier -> PageWords(stage, look, shown, track.duration, position, use, pull, playFocus, seek, modifier) }

    val (start, top, end, bottom) = layout.textEdges
    val inCard = Modifier.fillMaxSize().insideGrowingCard(stage)
    Box(modifier = Modifier.fillMaxSize().onFocusChanged { focused = it.hasFocus }.growingGlass(stage, colors.text, colors.scrim).pulledIntoCard(stage, pull)) {
        if (layout.lyricsBeside) {
            /* The card is at the side of the words, so only they come out of it. */
            val across = layout.lyricsControlsWidth
            Column(
                modifier = Modifier.width(across).fillMaxHeight().padding(start = start, top = top, end = CasaSpace.medium, bottom = bottom),
                verticalArrangement = Arrangement.Center,
            ) {
                cover(Modifier.weight(1f, fill = false).heightIn(max = layout.height * BESIDE_COVER_HEIGHT).aspectRatio(1f, matchHeightConstraintsFirst = true))
                names(Modifier.padding(top = CasaSpace.medium, bottom = CasaSpace.control))
                controls(Modifier)
            }
            Box(modifier = inCard) {
                words(Modifier.padding(start = across + CasaSpace.large - blurRoom, top = wordsTop(layout), end = end, bottom = bottom).widthIn(max = linesMaxWidth).fillMaxSize())
            }
        } else {
            Column(modifier = inCard.padding(bottom = bottom), horizontalAlignment = Alignment.CenterHorizontally) {
                val beside = maxOf(pageMargin, start)
                val margin = Modifier.padding(horizontal = beside)
                Column(modifier = Modifier.weight(1f).widthIn(max = pageMaxWidth)) {
                    Row(modifier = margin.padding(top = layout.handleTop + headerTop, bottom = CasaSpace.small), verticalAlignment = Alignment.CenterVertically) {
                        cover(Modifier.size(headerCover))
                        names(Modifier.padding(start = CasaSpace.medium).weight(1f))
                    }
                    words(Modifier.padding(start = beside - blurRoom, end = beside).weight(1f).fillMaxWidth())
                }
                controls(Modifier.widthIn(max = pageMaxWidth).then(margin).padding(bottom = CasaSpace.large))
            }
        }
        SheetHandle(R.string.lyrics_close, { layers?.close(PlayerLayer.Lyrics) }, Modifier.align(Alignment.TopCenter).padding(top = layout.handleTop).graphicsLayer { alpha = smoothStep(stage.progress) }.focusRequester(handleFocus).focusProperties { down = playFocus })
    }
}

/* A drag downwards pushes the page back into the card; over the lines, where `pull` says so. */
@Composable
private fun Modifier.pulledIntoCard(stage: LyricsStage, pull: PagePull): Modifier {
    val fallback = with(LocalDensity.current) { LocalWindowLayout.current.height.toPx() }
    val distance = { (stage.card?.top ?: fallback).coerceAtLeast(1f) }
    val lines = remember(stage, pull) {
        object : NestedScrollConnection {
            private fun moved(by: Offset, source: NestedScrollSource, takes: () -> Boolean): Offset {
                if (source != NestedScrollSource.UserInput) return Offset.Zero
                val held = pull.taken
                if (!takes()) return Offset.Zero
                if (!held) stage.take()
                stage.move(-by.y / distance())
                return by.copy(x = 0f)
            }

            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset = moved(available, source) { pull.takesBefore(available.y) }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset =
                if (pull.taken) Offset.Zero else moved(available, source) { pull.takesAfter(consumed.y, available.y) }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (!pull.letGo()) return Velocity.Zero
                stage.letGo(-available.y / distance())
                return available
            }
        }
    }
    return pointerInput(pull) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                if (event.type == PointerEventType.Press || event.type == PointerEventType.Release) pull.touch(event.changes.any { it.pressed && it.type != PointerType.Mouse })
            }
        }
    }.nestedScroll(lines).draggable(
        orientation = Orientation.Vertical,
        state = rememberDraggableState { by -> stage.move(-by / distance()) },
        onDragStarted = { stage.take() },
        onDragStopped = { speed -> stage.letGo(-speed / distance()) },
    )
}

@Composable
private fun PageControls(track: NowPlaying, position: () -> Double, scrub: Scrub, actions: NowPlayingActions, playFocus: FocusRequester, handleFocus: FocusRequester, modifier: Modifier) {
    val duration = track.duration?.takeIf { it > 0 }
    val elapsed = rememberPosition(position)
    val barFocus = remember { FocusRequester() }
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        if (duration != null) {
            ProgressBar(
                position = elapsed,
                duration = duration,
                seekable = track.canSeek,
                skipSeconds = track.skipSeconds,
                onSkip = actions.skip,
                onSeek = actions.seek,
                scrub = scrub,
                down = playFocus,
                modifier = Modifier.focusRequester(barFocus).focusProperties { up = handleFocus },
            )
            Row(modifier = Modifier.fillMaxWidth().padding(top = CasaSpace.small), horizontalArrangement = Arrangement.SpaceBetween) {
                ElapsedTime(position = elapsed, duration = duration, scrub = scrub)
                Text(text = formatTime(duration.toDouble()), style = CasaType.timecode, color = CasaTheme.colors.textSecondary)
            }
        }
        PlayerButtonState(track, like = null, actions, playFocus).TransportRow(
            Modifier.focusProperties { up = if (duration != null && track.canSeek) barFocus else handleFocus },
        )
    }
}

/* The words with, under them, the room where the timing's control shows while they are used: it never stands over them. */
@Composable
private fun PageWords(
    stage: LyricsStage,
    look: NowPlayingLook,
    shown: LyricsShown,
    duration: Int?,
    position: () -> Double,
    use: LyricsUse,
    pull: PagePull,
    playFocus: FocusRequester,
    onSeek: ((Int) -> Unit)?,
    modifier: Modifier,
) {
    Column(modifier = modifier.onFocusChanged { use.focused = it.hasFocus }) {
        val room = Modifier.weight(1f).fillMaxWidth()
        when (val lyrics = shown.lyrics) {
            Lyrics.None -> Box(modifier = room.padding(start = blurRoom), contentAlignment = Alignment.CenterStart) { BreakDots(usualPageLines.dot) { 0f } }
            is Lyrics.Plain -> {
                val list = rememberLazyListState()
                val touch = byTouch()
                PlainLines(
                    text = lyrics.text,
                    list = list,
                    modifier = room.padding(start = blurRoom).focusProperties {
                        left = playFocus
                        canFocus = !touch && (list.canScrollForward || list.canScrollBackward)
                    }.scrolledByKeys(list),
                ) { index -> Modifier.risesWithLyrics(stage) { index } }
            }
            is Lyrics.Synced -> {
                SyncedWords(stage, look, shown.look, lyrics, shown.shiftMs, duration, position, use, pull, playFocus, onSeek, room.onLetGo(use.touch))
                LaunchedEffect(use.touches) {
                    if (use.touches == 0) return@LaunchedEffect
                    delay(LYRICS_USE_MILLIS)
                    use.touches = 0
                }
                TimingRoom(shown, use, playFocus)
            }
        }
    }
}

@Composable
private fun TimingRoom(shown: LyricsShown, use: LyricsUse, playFocus: FocusRequester) {
    val step = { later: Boolean ->
        use.touch()
        shown.stepShift(later)
    }
    /* Lyrics that go while they have focus do not tell that it is gone. */
    DisposableEffect(use) {
        onDispose {
            use.focused = false
            use.linesFocused = false
            use.timingFocused = false
        }
    }
    /* With the controls at the left there is nothing further right to go to. */
    val right = if (LocalWindowLayout.current.lyricsBeside) FocusRequester.Cancel else playFocus
    Box(modifier = Modifier.fillMaxWidth().height(TouchTarget), contentAlignment = Alignment.CenterEnd) {
        AnimatedVisibility(visible = use.active, enter = fadeIn(), exit = fadeOut()) {
            LyricsTiming(shown.shiftMs, step, use, right, Modifier.restsWhenUnused().focusProperties { up = use.lines })
        }
    }
}

@Composable
private fun SyncedWords(
    stage: LyricsStage,
    look: NowPlayingLook,
    lyricsLook: LyricsLook,
    lyrics: Lyrics.Synced,
    shiftMs: Int,
    duration: Int?,
    position: () -> Double,
    use: LyricsUse,
    pull: PagePull,
    playFocus: FocusRequester,
    onSeek: ((Int) -> Unit)?,
    modifier: Modifier,
) {
    val lines = lyrics.lines
    val state = remember(lines) { LinesState().apply { current = currentLineIndex(lines, (position() * 1_000).toLong(), shiftMs) } }
    val list = remember(lines) { LazyListState(firstVisibleItemIndex = state.current.coerceAtLeast(0)) }
    val now = rememberPosition(position)
    var reading by remember(lines) { mutableStateOf(false) }
    val dragged by list.interactionSource.collectIsDraggedAsState()
    SideEffect { pull.linesFollow = !reading }
    DisposableEffect(pull) { onDispose { pull.linesFollow = false } }
    FollowPosition(state, lines, shiftMs, position)
    LaunchedEffect(state) { state.followAgain() }
    ReadsAround(list, dragged && pull.scrolls, reading) { reading = it }
    val shift by rememberUpdatedState(shiftMs)
    val seek by rememberUpdatedState(onSeek)
    val seekTo = remember(state, duration) {
        { line: Int ->
            if (duration != null) seek?.let { go ->
                state.choose(line, seeks = true)
                reading = false
                go(lineSeekSeconds(lines, line, shift, duration))
            }
        }
    }
    val onCard by rememberLineOnCard(lyrics, shiftMs, now)
    val wordsAt = with(LocalDensity.current) { blurRoom.toPx() }
    val style = lyricsLook.style
    BoxWithConstraints(
        modifier = modifier
            .focusProperties { left = playFocus }
            .linesByKeys(state, lines.size, use, canSeek = onSeek != null, seekTo),
    ) {
        val type = remember(maxWidth, maxHeight, style) { pageLines(maxWidth - blurRoom, maxHeight, style.size) }
        SideEffect { stage.pageLineSize = type.size * style.current.scale }
        FlowingLines(
            lines = lines,
            state = state,
            list = list,
            type = type,
            look = look,
            style = style,
            now = now,
            shiftMs = shiftMs,
            reading = reading,
            /* A finger on the lines ends their own motion, also when the page takes the drag, so they follow anew after it. */
            follows = !reading && !dragged,
            ring = use.linesFocused,
            onTap = onSeek?.let { seekTo },
            modifier = Modifier.fillMaxSize(),
        ) { index ->
            Modifier
                .then(if (index == onCard) Modifier.lyricsPart(stage) { stage.pageLine = it.centerLeft + Offset(wordsAt, 0f) } else Modifier)
                .graphicsLayer {
                    if (stage.progress == 1f) return@graphicsLayer
                    val flies = index == onCard && flyFromCard(stage, Offset(wordsAt, size.height / 2))
                    if (!flies) followFromCard(stage, index - onCard)
                }
        }
    }
}

/* Someone who scrolls is reading elsewhere, and the lines wait for a while after. */
@Composable
private fun ReadsAround(list: LazyListState, dragged: Boolean, reading: Boolean, onReading: (Boolean) -> Unit) {
    val held by rememberUpdatedState(dragged)
    LaunchedEffect(dragged) { if (dragged) onReading(true) }
    LaunchedEffect(list, reading) {
        if (!reading) return@LaunchedEffect
        snapshotFlow { held || list.isScrollInProgress }.collectLatest { moves ->
            if (moves) return@collectLatest
            delay(READING_MILLIS)
            onReading(false)
        }
    }
}
