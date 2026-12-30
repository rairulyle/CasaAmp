/*
 * Contains parts adapted from Mochy Music (https://github.com/realidkroo/Mochy-Music),
 * licensed under the GNU General Public License, version 3. Changed for CasaAmp, 2026.
 */
package com.skullpluggery.casaamp.ui.tv.nowplaying

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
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
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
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
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.image.ArtSize
import com.skullpluggery.casaamp.core.image.placeholder
import com.skullpluggery.casaamp.core.lyrics.LyricLine
import com.skullpluggery.casaamp.core.lyrics.Lyrics
import com.skullpluggery.casaamp.core.lyrics.LyricsBrief
import com.skullpluggery.casaamp.core.lyrics.currentLineIndex
import com.skullpluggery.casaamp.core.lyrics.lineSeekSeconds
import com.skullpluggery.casaamp.core.lyrics.lyricsBriefAt
import com.skullpluggery.casaamp.core.model.formatTime
import com.skullpluggery.casaamp.core.playback.NowPlaying
import com.skullpluggery.casaamp.core.playback.skipSeconds
import com.skullpluggery.casaamp.core.playback.transportActions
import com.skullpluggery.casaamp.core.theme.NowPlayingLook
import com.skullpluggery.casaamp.theme.CasaColors
import com.skullpluggery.casaamp.theme.CasaMotion
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.theme.CoverStage
import com.skullpluggery.casaamp.theme.LocalEffects
import com.skullpluggery.casaamp.theme.lyricNearAlpha
import com.skullpluggery.casaamp.ui.common.LocalWindowLayout
import com.skullpluggery.casaamp.ui.common.TouchTarget
import com.skullpluggery.casaamp.ui.common.WindowLayout
import com.skullpluggery.casaamp.ui.common.byTouch
import com.skullpluggery.casaamp.ui.common.scrolledByKeys
import com.skullpluggery.casaamp.ui.common.theme.LocalFocusShows
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private const val PAGE_LINE_SIZE = 32f
private const val CURRENT_SCALE = 1.06f

/* How much smaller the card draws the line than the page does. */
internal const val CARD_TO_PAGE = 17f / (PAGE_LINE_SIZE * CURRENT_SCALE)

private val pageLineStyle = CasaType.lyric.copy(fontSize = PAGE_LINE_SIZE.sp, lineHeight = 40.sp, lineBreak = LineBreak.Heading)
private val plainStyle = CasaType.rowTitle.copy(fontSize = 22.sp, lineHeight = 34.sp, fontWeight = FontWeight.SemiBold)
private val lineSpace = 14.dp
private val lineCorner = 16.dp
private val pageDot = 12.dp

/* Room at the start of the words for a blurred line, which its layer would cut there. */
private val blurRoom = 12.dp

/* The rest of a line's width is what the current one grows into. */
private const val LINE_WIDTH = 0.93f

/* The current line rests under room for one of two rows, or in a low window for one. */
private const val REST_FRACTION = 0.055f
private val restLeast = 108.dp
private const val ROOM_BELOW_LAST = 0.55f

/* A line fades as a whole, never through its letters: past the top from here on, and gone where the top would cut into them;
   towards the bottom from `GOES_BELOW` of the room on. */
private val goesFrom = 16.dp
private val goneAt = (-8).dp
private const val GOES_BELOW = 0.62f
private const val PLAIN_FADE_TOP = 0.05f
private const val PLAIN_FADE_BOTTOM_FROM = 0.88f

private const val READING_MILLIS = 3_500L
private const val FAR_JUMP = 8
private const val STAGING = 4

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

/* How a line of the page is drawn, by where it stands from the current one. */
internal data class PageLineLook(val alpha: Float, val scale: Float, val blur: Float)

internal fun pageLineLook(index: Int, current: Int, nearAlpha: Float, reading: Boolean): PageLineLook {
    val look = when {
        index == current -> PageLineLook(1f, CURRENT_SCALE, 0f)
        index == current + 1 -> PageLineLook(nearAlpha, 0.98f, 5f)
        index < current -> PageLineLook(0.24f, 0.93f, if (index == current - 1) 5f else 12f)
        else -> PageLineLook(0.38f, 0.95f, 12f)
    }
    return if (reading && index != current) look.copy(alpha = nearAlpha, blur = 0f) else look
}

/* How much of a line shows whose rows are from `top` to `bottom` in a `room` that high. */
internal fun pageLineShows(top: Dp, bottom: Dp, room: Dp): Float =
    minOf((top - goneAt) / (goesFrom - goneAt), (room - bottom) / (room * (1 - GOES_BELOW))).coerceIn(0f, 1f)

/* Lyrics beside the cover and the controls, or between them. */
internal val WindowLayout.lyricsBeside: Boolean get() = !artAbove

/* What the cover and the controls beside the lyrics have of the window: as wide as the cover, and the lines have the rest. */
internal val WindowLayout.lyricsControlsWidth: Dp
    get() = book?.start ?: (width * BESIDE_WIDTH).let { most -> (height * BESIDE_COVER_HEIGHT + textEdges.start + CasaSpace.medium).coerceIn(minOf(besideLeast, most), most) }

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
    val place = primaryPlace(look, track?.transportActions.orEmpty(), playersLayout)
    val deck = remember(playersLayout, place) { playersLayout.vinylDeck(place) }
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
                words(Modifier.padding(start = (layout.book?.end ?: across) + CasaSpace.large - blurRoom, top = wordsTop(layout), end = end, bottom = bottom).widthIn(max = linesMaxWidth).fillMaxSize())
            }
        } else {
            Column(modifier = inCard.padding(bottom = bottom), horizontalAlignment = Alignment.CenterHorizontally) {
                val beside = maxOf(pageMargin, start)
                val margin = Modifier.padding(horizontal = beside)
                Column(modifier = (if (layout.laptop != null) Modifier.height(layout.laptop.start) else Modifier.weight(1f)).widthIn(max = pageMaxWidth)) {
                    Row(modifier = margin.padding(top = layout.handleTop + headerTop, bottom = CasaSpace.small), verticalAlignment = Alignment.CenterVertically) {
                        cover(Modifier.size(headerCover))
                        names(Modifier.padding(start = CasaSpace.medium).weight(1f))
                    }
                    words(Modifier.padding(start = beside - blurRoom, end = beside).weight(1f).fillMaxWidth())
                }
                if (layout.laptop != null) Spacer(modifier = Modifier.weight(1f))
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
            Lyrics.None -> Box(modifier = room.padding(start = blurRoom), contentAlignment = Alignment.CenterStart) { BreakDots(pageDot) { 0f } }
            is Lyrics.Plain -> PlainWords(stage, lyrics.text, playFocus, room.padding(start = blurRoom))
            is Lyrics.Synced -> {
                SyncedWords(stage, look, lyrics, shown.shiftMs, duration, position, use, pull, playFocus, onSeek, room.onLetGo(use.touch))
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
private fun PlainWords(stage: LyricsStage, text: String, playFocus: FocusRequester, modifier: Modifier) {
    val list = rememberLazyListState()
    val touch = byTouch()
    val lines = remember(text) { text.lines().map { it.trim() } }
    BoxWithConstraints(
        modifier = modifier
            .fadedEnds(PLAIN_FADE_TOP, PLAIN_FADE_BOTTOM_FROM)
            .focusProperties {
                left = playFocus
                canFocus = !touch && (list.canScrollForward || list.canScrollBackward)
            }
            .scrolledByKeys(list),
    ) {
        LazyColumn(
            state = list,
            contentPadding = PaddingValues(top = maxHeight * PLAIN_FADE_TOP, bottom = maxHeight * (1 - PLAIN_FADE_BOTTOM_FROM)),
            modifier = Modifier.fillMaxSize(),
        ) {
            itemsIndexed(lines) { index, line ->
                Text(text = line, style = plainStyle, color = CasaTheme.colors.text, modifier = Modifier.fillMaxWidth().risesWithLyrics(stage) { index })
            }
        }
    }
}

@Composable
private fun SyncedWords(
    stage: LyricsStage,
    look: NowPlayingLook,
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
    val motion = LocalEffects.current.motion
    val now = rememberPosition(position)
    var reading by remember(lines) { mutableStateOf(false) }
    val dragged by list.interactionSource.collectIsDraggedAsState()
    SideEffect { pull.linesFollow = !reading }
    DisposableEffect(pull) { onDispose { pull.linesFollow = false } }
    FollowPosition(state, lines, shiftMs, position)
    LaunchedEffect(state) { state.followAgain() }
    ReadsAround(list, dragged && pull.scrolls, reading) { reading = it }
    /* A finger on the lines ends their own motion, also when the page takes the drag, so they follow anew after it. */
    LaunchedEffect(state, reading, dragged, motion) {
        if (!reading && !dragged) snapshotFlow { state.centre.coerceAtLeast(0) }.collectLatest { list.moveOnTo(it, motion) }
    }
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
    /* The card shows the first line through a short intro, when none is current here. */
    val onCard by remember(lyrics, shiftMs, now) {
        derivedStateOf {
            when (val brief = lyricsBriefAt(lyrics, (now.value * 1_000).toLong(), shiftMs)) {
                is LyricsBrief.Line -> brief.index
                is LyricsBrief.Break -> brief.index
                else -> NO_LINE
            }
        }
    }
    val nearAlpha = lyricNearAlpha(
        onCover = when (look) {
            NowPlayingLook.COVER -> true
            NowPlayingLook.VINYL -> false
        },
    )
    val density = LocalDensity.current
    val wordsAt = with(density) { blurRoom.toPx() }
    BoxWithConstraints(
        modifier = modifier
            .focusProperties { left = playFocus }
            .linesByKeys(state, lines.size, use, canSeek = onSeek != null, seekTo),
    ) {
        LazyColumn(
            state = list,
            contentPadding = PaddingValues(top = (maxHeight * REST_FRACTION).coerceAtLeast(minOf(restLeast, maxHeight / 4)), bottom = maxHeight * ROOM_BELOW_LAST),
            modifier = Modifier.fillMaxSize(),
        ) {
            itemsIndexed(lines) { index, line ->
                val lineLook = remember(state, index, nearAlpha) { derivedStateOf { pageLineLook(index, state.centre, nearAlpha, reading) } }
                PageLine(
                    line = line,
                    look = lineLook,
                    motion = motion,
                    shows = { if (index == state.centre) 1f else list.shows(index, density) },
                    focused = use.linesFocused && LocalFocusShows.current && index == state.centre.coerceAtLeast(0),
                    onTap = onSeek?.let { { seekTo(index) } },
                    passed = { breakPassed(LyricsBrief.Break(index, line.timeMs + shiftMs, lines.getOrNull(index + 1)?.let { it.timeMs + shiftMs }), now.value) },
                    modifier = Modifier
                        .then(if (index == onCard) Modifier.lyricsPart(stage) { stage.pageLine = it.centerLeft + Offset(wordsAt, 0f) } else Modifier)
                        .graphicsLayer {
                            if (stage.progress == 1f) return@graphicsLayer
                            val flies = index == onCard && flyFromCard(stage, Offset(wordsAt, size.height / 2), CARD_TO_PAGE)
                            if (!flies) followFromCard(stage, index - onCard)
                        },
                )
            }
        }
    }
}

private fun LazyListState.shows(line: Int, density: Density): Float = with(density) {
    val item = layoutInfo.visibleItemsInfo.firstOrNull { it.index == line } ?: return 1f
    val top = item.offset - layoutInfo.viewportStartOffset
    pageLineShows(top.toDp() + lineSpace, (top + item.size).toDp() - lineSpace, layoutInfo.viewportSize.height.toDp())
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

private suspend fun LazyListState.moveOnTo(line: Int, motion: Boolean) {
    snapshotFlow { layoutInfo.viewportSize.height }.first { it > 0 }
    if (!motion) return scrollToItem(line)
    val seen = layoutInfo.visibleItemsInfo.firstOrNull { it.index == line }
    if (seen == null) {
        if (abs(line - firstVisibleItemIndex) > FAR_JUMP) scrollToItem((line + if (line > firstVisibleItemIndex) -STAGING else STAGING).coerceAtLeast(0))
        animateScrollToItem(line)
        return
    }
    scroll {
        var gone = 0f
        animate(0f, seen.offset.toFloat(), animationSpec = CasaMotion.linesMoveOn) { value, _ -> gone += scrollBy(value - gone) }
    }
}

@Composable
private fun PageLine(line: LyricLine, look: State<PageLineLook>, motion: Boolean, shows: () -> Float, focused: Boolean, onTap: (() -> Unit)?, passed: () -> Float, modifier: Modifier) {
    val target = look.value
    val ring = if (focused) Modifier.lineFocus(CasaTheme.colors) else Modifier
    /* A television's graphics chip has no time left for blur, nor for drawing the letters anew at every size between two. */
    val slow = LocalWindowLayout.current.television
    val spec = if (motion) CasaMotion.lineLights else snap()
    val alpha = animateFloatAsState(target.alpha, spec, label = "lineAlpha")
    val scale = animateFloatAsState(target.scale, if (slow) snap() else spec, label = "lineScale")
    val blur = animateFloatAsState(if (motion && !slow) target.blur else 0f, spec, label = "lineBlur")
    Box(
        modifier = modifier
            .fillMaxWidth()
            .then(if (onTap == null) Modifier else Modifier.pressed(onTap))
            .graphicsLayer {
                this.alpha = alpha.value * shows()
                scaleX = scale.value
                scaleY = scale.value
                transformOrigin = TransformOrigin(blurRoom.toPx() / size.width, 0.5f)
                val radius = blur.value.roundToInt().toFloat()
                renderEffect = if (radius > 0f) BlurEffect(radius, radius, TileMode.Decal) else null
                /* Letters do not overlap, so only a blurred line needs a picture of its own. */
                compositingStrategy = if (radius > 0f) CompositingStrategy.Auto else CompositingStrategy.ModulateAlpha
            }
            .padding(start = blurRoom, top = lineSpace, bottom = lineSpace),
    ) {
        if (line.text.isBlank()) {
            BreakDots(pageDot, Modifier.padding(vertical = lineSpace).then(ring), passed = if (target.alpha == 1f) passed else { { 0f } })
        } else {
            Text(text = line.text, style = pageLineStyle, color = CasaTheme.colors.text, modifier = Modifier.fillMaxWidth(LINE_WIDTH).wrapContentWidth(Alignment.Start).then(ring))
        }
    }
}

/* The focus of a line that has no surface of its own. */
private fun Modifier.lineFocus(colors: CasaColors): Modifier = drawBehind {
    val (across, down) = blurRoom.toPx() / CURRENT_SCALE to lineSpace.toPx() * 0.6f
    val stroke = CasaSpace.focusRingWidth.toPx()
    val topLeft = Offset(stroke / 2 - across, -down)
    val ring = Size(size.width + (across - stroke / 2) * 2, size.height + down * 2)
    val corner = CornerRadius(lineCorner.toPx())
    drawRoundRect(colors.fillFocused, topLeft, ring, corner)
    drawRoundRect(colors.focus, topLeft, ring, corner, style = Stroke(stroke))
}

private fun Modifier.fadedEnds(top: Float, bottomFrom: Float): Modifier = graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
    drawContent()
    drawRect(Brush.verticalGradient(0f to Color.Transparent, top to Color.Black, bottomFrom to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn)
}
