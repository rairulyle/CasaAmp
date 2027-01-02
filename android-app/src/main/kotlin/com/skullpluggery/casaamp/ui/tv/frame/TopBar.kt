package com.skullpluggery.casaamp.ui.tv.frame

import androidx.annotation.StringRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imeAnimationTarget
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.diagnostics.SheetFacts
import com.skullpluggery.casaamp.core.layout.BarArrangement
import com.skullpluggery.casaamp.core.model.Player
import com.skullpluggery.casaamp.core.playback.NowPlaying
import com.skullpluggery.casaamp.core.session.Account
import com.skullpluggery.casaamp.core.session.ConnectionNotice
import com.skullpluggery.casaamp.core.theme.Themes
import com.skullpluggery.casaamp.theme.AppIcons
import com.skullpluggery.casaamp.theme.BarInset
import com.skullpluggery.casaamp.theme.CasaMotion
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaThemePreview
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.theme.LocalEffects
import com.skullpluggery.casaamp.theme.ThemedBackdrop
import com.skullpluggery.casaamp.theme.overArtCurrent
import com.skullpluggery.casaamp.ui.common.Avatar
import com.skullpluggery.casaamp.ui.common.CasaIconButton
import com.skullpluggery.casaamp.ui.common.CasaSurface
import com.skullpluggery.casaamp.ui.common.ComingRow
import com.skullpluggery.casaamp.ui.common.ContentScroll
import com.skullpluggery.casaamp.ui.common.FieldButtonSize
import com.skullpluggery.casaamp.ui.common.LocalWindowLayout
import com.skullpluggery.casaamp.ui.common.ScrollRoom
import com.skullpluggery.casaamp.ui.common.TouchTarget
import com.skullpluggery.casaamp.ui.common.WindowLayout
import com.skullpluggery.casaamp.ui.common.theme.CasaAmpTheme
import com.skullpluggery.casaamp.ui.common.theme.CasaFocus
import com.skullpluggery.casaamp.ui.common.theme.tryRequestFocus
import com.skullpluggery.casaamp.ui.tv.nav.Destination
import kotlin.math.roundToInt

/* The bar and the screen under it share focus through this: the bar lives above the navigation, so it keeps
   focus while the screen under it changes. */
@Stable
class FrameState {
    /* The screen in front. Its list goes on under the bar, where a search for what is below the bar does not find it. */
    internal var underBar: FocusRequester? by mutableStateOf(null)

    /* What can be pressed in the message over the bar, while it shows. */
    var overBar: FocusRequester? by mutableStateOf(null)

    val requesters: Map<BarItem, FocusRequester> = BarItem.entries.associateWith { FocusRequester() }
    var focusedBarItem by mutableStateOf<BarItem?>(null)
        internal set
    var barHeight by mutableStateOf(CasaSpace.edgeVertical + BarHeight + BarGap)
        internal set
    /* The room the bottom bar takes, where the window has one. */
    var bottomBarHeight by mutableStateOf(0.dp)
        internal set
    /* Whether Home's hero can be seen, as Home last said: its list keeps its place while another page is in front. */
    var heroInView by mutableStateOf(true)
        internal set
    var heroPage by mutableIntStateOf(0)
        internal set

    /* Whether the lyrics cover now playing. */
    var lyricsOpen by mutableStateOf(false)
        internal set

    /* Set by the root, for the compact player to grow into. */
    internal var playerSheet: PlayerSheet? = null
    internal var risingPlayer by mutableStateOf<State<Float>?>(null)

    /* How far the compact player at the bottom is in its place, from 0 to 1. */
    val playerRisen: Float get() = risingPlayer?.value ?: 0f
    var typing by mutableStateOf(false)

    /* The scrolling of the screen in front. */
    internal var content by mutableStateOf<ContentScroll?>(null)

    /* A page that a screen shows inside itself, by its name: Settings' rows where its categories stand alone. */
    @get:StringRes
    var innerPage by mutableStateOf<Int?>(null)

    /* A key is held: focus that moves now moves by the user's hand. */
    var movingByKey = false
    var keyPresses = 0

    /* The bar item a screen that opens next should leave focus on, instead of taking it into its content. */
    var pendingBarFocus: BarItem? = null

    val barFocused: Boolean get() = focusedBarItem != null

    /* For a report only, and read when one is made. */
    internal var front: (() -> FrontPage)? = null
    internal val sheets = mutableSetOf<() -> SheetFacts>()
    internal var bar: LayoutCoordinates? = null
    internal var contentFocused = false

    fun focusBar(item: BarItem): Boolean = requesters.getValue(item).tryRequestFocus()

    fun takePendingBarFocus(): BarItem? = pendingBarFocus.also { pendingBarFocus = null }
}

val LocalFrame = staticCompositionLocalOf { FrameState() }

private val profileSize = BarItemHeight
private val backIconSize = 24.dp

/* What the bars at the bottom take with the destinations alone, and what a compact player over them adds to that. */
internal fun destinationsRoom(layout: WindowLayout): Dp = BarHeight + layout.edges.bottom + BarGap
internal fun playerRoom(layout: WindowLayout): Dp = miniPlayerFit(layout).height + CasaSpace.small

/* The one bar, as high as the compact player in it needs. */
internal fun barHeight(layout: WindowLayout): Dp = maxOf(BarHeight, miniPlayerFit(layout).height)

/* What the bars at the bottom take in all, from the window's edge to the gap over them; nothing where the bar is at the top. The
   pills stand on that. */
internal fun barsRoom(layout: WindowLayout, hasPlayer: Boolean): Dp = when (layout.bars) {
    BarArrangement.ONE_AT_TOP -> 0.dp
    BarArrangement.ONE_AT_BOTTOM -> (if (hasPlayer) barHeight(layout) else BarHeight) + layout.edges.bottom + BarGap
    BarArrangement.TWO_AT_BOTTOM -> destinationsRoom(layout) + if (hasPlayer) playerRoom(layout) else 0.dp
}

/* What the bars show and do, in either arrangement. */
@Immutable
internal class BarFacts(
    val section: Destination,
    val track: NowPlaying?,
    val position: () -> Double,
    val playerShown: Boolean,
    val silentHere: Boolean,
    val offersStats: Boolean,
    val onPress: (BarItem) -> Unit,
    val onPrevious: () -> Unit,
) {
    val items = barItems(section, hasPlayer = track != null && playerShown, canSkip = track?.canSkip == true, offersStats = offersStats)
}

/* Focus on an item that goes is handed on. */
@Composable
private fun HandFocusOn(facts: BarFacts, frame: FrameState) {
    val handOver = focusWhenItemGoes(frame.focusedBarItem, facts.items, facts.section)
    DisposableEffect(handOver) {
        handOver?.let { if (!frame.focusBar(it)) frame.focusedBarItem = null }
        onDispose {}
    }
}

/* Whether the bar at the top and a page's first `field` under it, with the room for its ring, both show whole over a keyboard. */
internal fun topBarFits(layout: WindowLayout, keyboard: Dp, field: Dp): Boolean =
    layout.television || keyboard == 0.dp || layout.height - keyboard >= layout.edges.top + barHeight(layout) + BarGap + ScrollRoom * 2 + field

/* What stands over a page, which starts under it. Over a keyboard in a low window it gives its place to the field that is typed
   in, and the page then starts clear of the system's own bar. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BarAtTop(frame: FrameState, bar: @Composable () -> Unit) {
    val density = LocalDensity.current
    val layout = LocalWindowLayout.current
    /* Where the keyboard is going: the bar leaves and comes back together with it. */
    val keyboard = with(density) { WindowInsets.imeAnimationTarget.getBottom(this).toDp() }
    val field = with(density) { maxOf(FieldButtonSize, CasaType.rowTitle.lineHeight.toDp() + CasaSpace.control * 2) }
    Column(modifier = Modifier.onSizeChanged { frame.barHeight = with(density) { it.height.toDp() } + BarGap }.heightIn(min = layout.edges.top)) {
        /* Typing in a panel, a window of its own, moves nothing behind it. */
        ComingRow(visible = !LocalWindowInfo.current.isWindowFocused || topBarFits(layout, keyboard, field)) { bar() }
    }
}

/* Across the top, inside the overscan margins: the one bar, and the speaker and the account at the end. Up from a screen
   lands on the screen's own destination; Left and Right stop at the ends; Down goes back into the screen. The bar stands in
   the middle when there is room; a speaker label too long for the room beside it pushes it left, and is cut only when it can
   go no further. */
@Composable
internal fun TopBar(facts: BarFacts, speaker: SpeakerFace, account: Account?, frame: FrameState, modifier: Modifier = Modifier) = BarColors(facts.track) {
    val entry = barEntry(facts.section)
    val edges = LocalWindowLayout.current.edges
    HandFocusOn(facts, frame)
    val wiring = { item: BarItem ->
        frame.follows(item)
            .focusProperties {
                up = frame.overBar ?: FocusRequester.Cancel
                down = target(barMove(facts.items, item, BarKey.Down), frame)
                left = target(barMove(facts.items, item, BarKey.Left), frame)
                right = target(barMove(facts.items, item, BarKey.Right), frame)
            }
    }
    Layout(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = edges.start, end = edges.end, top = edges.top)
            .focusProperties {
                onEnter = {
                    if (requestedFocusDirection == FocusDirection.Up) frame.focusBar(entry)
                }
            }
            .focusGroup(),
        content = {
            JoinedBar(facts, frame, wiring)
            SpeakerAndProfile(speaker, playing = facts.track?.showsPlaying == true, account, facts.section, facts.onPress, wiring)
        },
    ) { (bar, end), constraints ->
        val width = constraints.maxWidth
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val gap = besideBar.roundToPx()
        val right = end.measure(loose.copy(maxWidth = (width - bar.minIntrinsicWidth(0) - gap).coerceAtLeast(0)))
        val joined = bar.measure(loose.copy(maxWidth = (width - right.width - gap).coerceAtLeast(0)))
        val height = maxOf(joined.height, right.height)
        layout(width, height) {
            joined.place(barStart(width, joined.width, right.width, gap), (height - joined.height) / 2)
            right.place(width - right.width, (height - right.height) / 2)
        }
    }
}

internal fun barStart(width: Int, bar: Int, right: Int, gap: Int): Int = ((width - bar) / 2).coerceAtMost(width - right - gap - bar).coerceAtLeast(0)

/* The one bar: the compact player and the destinations beside each other on one surface, without a line between them. While there is no compact player it is as wide as
   the destinations. */
@Composable
private fun JoinedBar(facts: BarFacts, frame: FrameState, wiring: (BarItem) -> Modifier) {
    val track = facts.track
    val shown = track != null && facts.playerShown
    val joining = animateFloatAsState(if (shown) 1f else 0f, if (LocalEffects.current.motion) CasaMotion.barJoins() else snap(), label = "joinedBar")
    val joined by joining
    val player by remember(shown) { derivedStateOf { shown || joined > 0f } }
    if (track != null && !shown) MiniPlayerArtEffect(track)
    val policy = remember { JoinedBarPolicy { joining.value.coerceIn(0f, 1f) } }
    Layout(
        modifier = Modifier.onPlaced { frame.bar = it }.barWithPlayer(frame.playerSheet, hasPlayer = shown),
        content = {
            Destinations(facts.section, facts.items, facts.onPress, wiring, Modifier.padding(BarInset))
            if (track != null && player) {
                MiniPlayer(facts, track, frame, wiring, Modifier.graphicsLayer { alpha = ((joined - CasaMotion.JOINS_FROM) / (1f - CasaMotion.JOINS_FROM)).coerceIn(0f, 1f) })
            }
        },
        measurePolicy = policy,
    )
}

/* The width the compact player has in the one bar, from what the destinations leave of `room`. */
internal fun joinedPlayerWidth(room: Int, least: Int, most: Int): Int = room.coerceIn(least, most)

private class JoinedBarPolicy(private val joined: () -> Float) : MeasurePolicy {
    override fun MeasureScope.measure(measurables: List<Measurable>, constraints: Constraints): MeasureResult {
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val places = measurables[0].measure(loose)
        val width = joinedPlayerWidth(constraints.maxWidth - places.width, MiniPlayerWidth.roundToPx(), MiniPlayerMostWidth.roundToPx())
        val player = measurables.getOrNull(1)?.measure(loose.copy(minWidth = width, maxWidth = width))
        val bar = if (player == null) places.width else places.width + (width * joined()).roundToInt()
        val height = maxOf(places.height, player?.height ?: 0)
        return layout(bar, height) {
            player?.place(0, (height - player.height) / 2)
            places.place(bar - places.width, (height - places.height) / 2)
        }
    }

    /* The least it can be with the compact player, so that what stands beside it does not change with that. */
    override fun IntrinsicMeasureScope.minIntrinsicWidth(measurables: List<IntrinsicMeasurable>, height: Int): Int =
        measurables[0].minIntrinsicWidth(height) + MiniPlayerWidth.roundToPx()
}

@Composable
private fun SpeakerAndProfile(
    speaker: SpeakerFace,
    playing: Boolean,
    account: Account?,
    section: Destination,
    onPress: (BarItem) -> Unit,
    wiring: (BarItem) -> Modifier,
    asPage: Boolean = false,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(besideBar), verticalAlignment = Alignment.CenterVertically) {
        SpeakerButton(
            face = speaker,
            playing = playing,
            onClick = { onPress(BarItem.Speakers) },
            modifier = Modifier.weight(1f, fill = false).then(wiring(BarItem.Speakers)),
            asPage = asPage,
        )
        Profile(account = account, current = section == Destination.Settings, onClick = { onPress(BarItem.Profile) }, modifier = wiring(BarItem.Profile), asPage = asPage)
    }
}

private fun FrameState.follows(item: BarItem): Modifier = Modifier
    .focusRequester(requesters.getValue(item))
    .onFocusChanged {
        if (it.isFocused) focusedBarItem = item else if (focusedBarItem == item) focusedBarItem = null
    }

/* What stays at the top where the destinations are at the bottom. `onBack` is there on a page that Back leaves for
   another. */
@Composable
internal fun TopCorner(
    section: Destination,
    onBack: (() -> Unit)?,
    playing: Boolean,
    speaker: SpeakerFace,
    account: Account?,
    frame: FrameState,
    onPress: (BarItem) -> Unit,
    track: NowPlaying?,
) {
    val edges = LocalWindowLayout.current.edges
    val title = frame.innerPage ?: titleOf(section).takeIf { onBack == null }
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = edges.start, end = edges.end + CasaSpace.small, top = edges.top),
        horizontalArrangement = Arrangement.spacedBy(CasaSpace.small),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        onBack?.let {
            CasaIconButton(AppIcons.Back, stringResource(R.string.action_back), it, size = TouchTarget, iconSize = backIconSize, modifier = Modifier.padding(start = CasaSpace.small))
        }
        Box(modifier = Modifier.weight(1f)) {
            title?.let {
                Text(
                    text = stringResource(it),
                    style = if (onBack == null) CasaType.screenTitle else CasaType.rowTitle,
                    color = CasaTheme.colors.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = if (onBack == null) CasaSpace.control else 0.dp).semantics { heading() },
                )
            }
        }
        val asPage = onBack != null
        BarColors(track, asPage) { SpeakerAndProfile(speaker, playing, account, section, onPress, wiring = { frame.follows(it) }, asPage = asPage) }
    }
}

/* The bars at the bottom. Two of them where the window is narrow: the compact player, while there is one, over the
   destinations; its place is kept while it is away, so that nothing moves with it. */
@Composable
internal fun BottomBar(facts: BarFacts, frame: FrameState) = BarColors(facts.track) {
    val layout = LocalWindowLayout.current
    val edges = layout.edges
    HandFocusOn(facts, frame)
    val wiring = { item: BarItem -> frame.follows(item) }
    val sides = Modifier.fillMaxWidth().padding(start = edges.start, end = edges.end, bottom = edges.bottom)
    if (layout.bars.joined) {
        Box(modifier = sides, contentAlignment = Alignment.BottomCenter) { JoinedBar(facts, frame, wiring) }
        return@BarColors
    }
    val player = @Composable {
        facts.track?.let { track ->
            if (!facts.playerShown) MiniPlayerArtEffect(track)
            RisingPlayer(facts.playerShown, frame) { MiniPlayer(facts, track, frame, wiring, Modifier.fillMaxWidth().barWithPlayer(frame.playerSheet, hasPlayer = true)) }
        }
    }
    val destinations = @Composable { Destinations(facts.section, facts.items, facts.onPress, wiring, Modifier.fillMaxWidth().onPlaced { frame.bar = it }.makesWayForPlayer(below = edges.bottom).barSurface().padding(BarInset)) }
    Column(modifier = sides.padding(horizontal = twoBarsMargin), verticalArrangement = Arrangement.spacedBy(CasaSpace.small)) {
        player()
        destinations()
    }
}

/* With the screen's own margin the two bars stand this far in from its sides, clear of them. */
private val twoBarsMargin = CasaSpace.medium

/* It comes up from behind the destinations and goes back there. */
@Composable
private fun RisingPlayer(shown: Boolean, frame: FrameState, player: @Composable () -> Unit) {
    val rising = animateFloatAsState(if (shown) 1f else 0f, if (LocalEffects.current.motion) CasaMotion.barRise() else snap(), label = "compactPlayer")
    val risen by rising
    DisposableEffect(frame, rising) {
        frame.risingPlayer = rising
        onDispose { frame.risingPlayer = null }
    }
    Box(
        modifier = Modifier.fillMaxWidth().height(miniPlayerFit(LocalWindowLayout.current).height).drawWithContent {
            if (risen >= 1f) drawContent() else clipRect { this@drawWithContent.drawContent() }
        },
    ) {
        if (shown || risen > 0f) Box(modifier = Modifier.graphicsLayer { translationY = (1f - risen.coerceAtMost(1f)) * size.height }) { player() }
    }
}

private fun target(move: BarMove, frame: FrameState): FocusRequester = when (move) {
    is BarMove.To -> frame.requesters.getValue(move.item)
    BarMove.Content -> frame.underBar ?: FocusRequester.Default
    BarMove.Stay -> FocusRequester.Cancel
}

/* The account in use; Settings sit behind it. */
@Composable
private fun Profile(account: Account?, current: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, asPage: Boolean = false) {
    val label = stringResource(R.string.nav_settings)
    CasaSurface(
        onClick = onClick,
        modifier = modifier.size(profileSize).semantics {
            contentDescription = label
            selected = current
        },
        shape = ClickableSurfaceDefaults.shape(CircleShape),
        colors = if (current) CasaFocus.overArt(CasaTheme.colors.overArtCurrent) else besideBarColors(asPage),
        border = CasaFocus.border(CircleShape, resting = if (current) CasaFocus.edge(CircleShape) else besideBarEdge(CircleShape, asPage), aroundPicture = true),
        scale = CasaFocus.pictureScale(),
    ) {
        account?.let { Avatar(account = it, initialStyle = CasaType.rowTitle) }
    }
}

@Composable
private fun TopBarPreview(
    section: Destination,
    track: NowPlaying?,
    speaker: Player? = previewSpeaker,
    notice: ConnectionNotice? = null,
    @StringRes noSpeaker: Int = R.string.mini_no_speakers,
) {
    CasaThemePreview(Themes.dynamic) {
        CasaAmpTheme {
            Box(modifier = Modifier.fillMaxWidth().height(previewHeight)) {
                ThemedBackdrop()
                TopBar(
                    facts = BarFacts(section, track, position = { 55.0 }, playerShown = true, silentHere = false, offersStats = true, onPress = {}, onPrevious = {}),
                    speaker = speakerFace(notice, speaker, noSpeaker),
                    account = previewAccount,
                    frame = FrameState(),
                )
                ConnectionPill(notice, Modifier.align(Alignment.TopCenter))
            }
        }
    }
}

private val previewAccount = Account(
    id = "preview",
    baseUrl = "https://music.example.com",
    username = "listener",
    displayName = null,
    avatarUrl = null,
    signedIn = true,
    active = true,
)

private val previewHeight: Dp = 120.dp

@Preview(widthDp = 960)
@Composable
private fun TopBarHomePreview() = TopBarPreview(Destination.Home, previewNowPlaying)

@Preview(widthDp = 960)
@Composable
private fun TopBarSearchPreview() = TopBarPreview(Destination.Search, previewNowPlaying.copy(isPlaying = false))

@Preview(widthDp = 960)
@Composable
private fun TopBarLibraryNothingQueuedPreview() = TopBarPreview(Destination.Library, track = null)

@Preview(widthDp = 960)
@Composable
private fun TopBarStatsPreview() = TopBarPreview(Destination.Stats, previewNowPlaying)

@Preview(widthDp = 960)
@Composable
private fun TopBarSettingsNoSpeakerPreview() = TopBarPreview(Destination.Settings, track = null, speaker = null)

@Preview(widthDp = 960)
@Composable
private fun TopBarReconnectingPreview() = TopBarPreview(Destination.Home, previewNowPlaying, notice = ConnectionNotice.RECONNECTING)

private val longSpeaker = Player(playerId = "loft", name = "Upstairs Loft Bookshelf Speakers With A Very Long Name")

@Preview(widthDp = 960)
@Composable
private fun TopBarLongSpeakerPreview() = TopBarPreview(Destination.Library, previewNowPlaying, speaker = longSpeaker)

@Preview(widthDp = 960)
@Composable
private fun TopBarNoSpeakerAvailablePreview() =
    TopBarPreview(Destination.Library, previewNowPlaying, speaker = null, noSpeaker = R.string.mini_no_speaker_available)
