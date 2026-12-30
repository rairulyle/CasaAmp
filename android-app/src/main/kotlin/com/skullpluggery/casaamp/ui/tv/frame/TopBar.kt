package com.skullpluggery.casaamp.ui.tv.frame

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.audio.QualityTier
import com.skullpluggery.casaamp.core.model.Player
import com.skullpluggery.casaamp.core.playback.NowPlaying
import com.skullpluggery.casaamp.core.session.Account
import com.skullpluggery.casaamp.core.theme.Themes
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaThemePreview
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.theme.LocalEffects
import com.skullpluggery.casaamp.theme.ThemedBackdrop
import com.skullpluggery.casaamp.theme.overArtCurrent
import com.skullpluggery.casaamp.ui.common.Avatar
import com.skullpluggery.casaamp.ui.common.CasaIconButton
import com.skullpluggery.casaamp.ui.common.CasaPill
import com.skullpluggery.casaamp.ui.common.CasaSurface
import com.skullpluggery.casaamp.ui.common.ContentScroll
import com.skullpluggery.casaamp.ui.common.LocalWindowLayout
import com.skullpluggery.casaamp.ui.common.TouchTarget
import com.skullpluggery.casaamp.ui.common.WindowLayout
import com.skullpluggery.casaamp.ui.common.theme.CasaAmpTheme
import com.skullpluggery.casaamp.ui.common.theme.CasaFocus
import com.skullpluggery.casaamp.ui.common.theme.tryRequestFocus
import com.skullpluggery.casaamp.ui.tv.nav.Destination

private class Place(val item: BarItem, val destination: Destination, val icon: ImageVector, @StringRes val label: Int)

private val places = listOf(
    Place(BarItem.Home, Destination.Home, Icons.Rounded.Home, R.string.nav_home),
    Place(BarItem.Search, Destination.Search, Icons.Rounded.Search, R.string.nav_search),
    Place(BarItem.Library, Destination.Library, Icons.Rounded.LibraryMusic, R.string.nav_library),
    Place(BarItem.Stats, Destination.Stats, Icons.Rounded.BarChart, R.string.nav_stats),
)

@StringRes
private fun titleOf(section: Destination): Int = places.firstOrNull { it.destination == section }?.label ?: R.string.nav_settings

/* The bar and the screen under it share focus through this: the bar lives above the navigation, so it keeps
   focus while the screen under it changes. */
@Stable
class FrameState {
    val requesters: Map<BarItem, FocusRequester> = BarItem.entries.associateWith { FocusRequester() }
    var focusedBarItem by mutableStateOf<BarItem?>(null)
        internal set
    var barHeight by mutableStateOf(CasaSpace.edgeVertical + BarItemHeight + BarGap)
        internal set
    /* The room the bottom bar takes, where the window has one. */
    var bottomBarHeight by mutableStateOf(0.dp)
        internal set
    /* Whether Home's hero can be seen, as Home last said: its list keeps its place while another page is in front. */
    var heroInView by mutableStateOf(true)
        internal set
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

    fun focusBar(item: BarItem): Boolean = requesters.getValue(item).tryRequestFocus()

    fun takePendingBarFocus(): BarItem? = pendingBarFocus.also { pendingBarFocus = null }
}

val LocalFrame = staticCompositionLocalOf { FrameState() }

private val barGap = CasaSpace.medium

/* Between the bar and the content under it: room for a focused item's ring and growth. */
val BarGap = CasaSpace.small
private val profileSize = BarItemHeight
private val sectionIconSize = 24.dp
private val sectionIconMargin = CasaSpace.small / 4

/* A destination at the bottom, high enough for its icon and its name at every size of the font. */
internal fun destinationHeight(layout: WindowLayout): Dp =
    maxOf(BarItemHeight, sectionIconSize + sectionIconMargin * 2 + layout.lineOf(CasaType.caption) + CasaSpace.small)

/* What the bar at the bottom takes with the destinations alone, and what the compact player adds to that. */
internal fun destinationsRoom(layout: WindowLayout): Dp = destinationHeight(layout) + layout.edges.bottom + BarGap
internal fun playerRoom(layout: WindowLayout): Dp = miniPlayerFit(layout).height + CasaSpace.small

/* How much of the page is under the compact player's place, with a bar at the bottom as high as `bottomBar`. */
internal fun roomUnderPlayer(layout: WindowLayout, bottomBar: Dp): Dp = (bottomBar - destinationsRoom(layout)).coerceAtLeast(0.dp)

/* Across the top of every browse screen, inside the overscan margins. It draws no surface of its own across
   the screen: only its items have fills. Up from a screen lands on the screen's own destination; Left and
   Right stop at the ends; Down goes back into the screen. */
@Composable
fun TopBar(
    section: Destination,
    track: NowPlaying?,
    position: () -> Double,
    tier: QualityTier?,
    silentHere: Boolean,
    speaker: Player?,
    @StringRes noSpeaker: Int,
    account: Account?,
    offersStats: Boolean,
    frame: FrameState,
    onPress: (BarItem) -> Unit,
    onPlayPause: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val items = barItems(section, hasPlayer = track != null, offersStats = offersStats)
    val entry = barEntry(section)
    val window = LocalWindowLayout.current
    val edges = window.edges
    val handOver = focusWhenItemGoes(frame.focusedBarItem, items, section)
    DisposableEffect(handOver) {
        handOver?.let { if (!frame.focusBar(it)) frame.focusedBarItem = null }
        onDispose {}
    }
    val wiring = { item: BarItem ->
        frame.follows(item)
            .focusProperties {
                up = FocusRequester.Cancel
                left = target(barMove(items, item, BarKey.Left), frame)
                right = target(barMove(items, item, BarKey.Right), frame)
            }
    }
    /* The compact player's place is kept while it is away, and says so, so the destinations do not move when it comes or
       goes. They stand in the middle when there is room; a speaker label too long for the room beside them
       pushes them left, and is cut only when they can go no further. Only the current destination shows its
       icon: with all four there is no room for the speaker label. By touch the compact player takes the room that is left
       over, and where that is too little to say what plays, the other destinations are icons alone. */
    Layout(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = edges.start + CasaSpace.control, end = edges.end, top = edges.top)
            .focusProperties {
                onEnter = {
                    if (requestedFocusDirection == FocusDirection.Up) frame.focusBar(entry)
                }
            }
            .focusGroup(),
        content = {
            Box {
                if (track != null) {
                    MiniPlayer(track = track, position = position, tier = tier, silentHere = silentHere, onOpen = { onPress(BarItem.Player) }, onPlayPause = onPlayPause, modifier = wiring(BarItem.Player).fillMaxWidth())
                } else {
                    NothingPlayingChip(Modifier.fillMaxWidth())
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(CasaSpace.small), verticalAlignment = Alignment.CenterVertically) {
                places.filter { it.item in items }.forEach { place ->
                    if (window.destinationsNamed || place.destination == section) {
                        CasaPill(
                            text = stringResource(place.label),
                            icon = place.icon.takeIf { place.destination == section },
                            selected = place.destination == section,
                            colors = CasaFocus.overArt(current = place.destination == section),
                            onClick = { onPress(place.item) },
                            modifier = wiring(place.item),
                        )
                    } else {
                        PlaceIcon(place, onClick = { onPress(place.item) }, modifier = wiring(place.item))
                    }
                }
            }
            SpeakerAndProfile(speaker, playing = track?.showsPlaying == true, noSpeaker, account, section, onPress, wiring)
        },
    ) { measurables, constraints ->
        val (leftGroup, centreGroup, rightGroup) = measurables
        val width = constraints.maxWidth
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val gap = barGap.roundToPx()
        val least = MiniPlayerWidth.roundToPx()
        val centre = centreGroup.measure(loose)
        val right = rightGroup.measure(loose.copy(maxWidth = rightRoom(width, least, centre.width, gap)))
        val most = if (window.television) least else MiniPlayerMostWidth.roundToPx()
        val player = playerRoom(width, centre.width, right.width, gap, least, most)
        val left = leftGroup.measure(loose.copy(minWidth = player, maxWidth = player))
        val height = maxOf(left.height, centre.height, right.height)
        layout(width, height) {
            left.place(0, (height - left.height) / 2)
            centre.place(centreStart(width, left.width, centre.width, right.width, gap), (height - centre.height) / 2)
            right.place(width - right.width, (height - right.height) / 2)
        }
    }
}

@Composable
private fun PlaceIcon(place: Place, onClick: () -> Unit, modifier: Modifier) {
    CasaSurface(
        onClick = onClick,
        modifier = modifier.size(TouchTarget).semantics { selected = false },
        shape = ClickableSurfaceDefaults.shape(CircleShape),
        colors = CasaFocus.overArt(),
        border = CasaFocus.border(CircleShape),
        scale = CasaFocus.scale,
    ) {
        Icon(imageVector = place.icon, contentDescription = stringResource(place.label), modifier = Modifier.size(sectionIconSize).align(Alignment.Center))
    }
}

@Composable
private fun SpeakerAndProfile(
    speaker: Player?,
    playing: Boolean,
    @StringRes noSpeaker: Int,
    account: Account?,
    section: Destination,
    onPress: (BarItem) -> Unit,
    wiring: (BarItem) -> Modifier,
    modifier: Modifier = Modifier,
) {
    Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(barGap), verticalAlignment = Alignment.CenterVertically) {
        SpeakerButton(
            speaker = speaker,
            playing = playing,
            noSpeaker = noSpeaker,
            onClick = { onPress(BarItem.Speakers) },
            modifier = Modifier.weight(1f, fill = false).then(wiring(BarItem.Speakers)),
        )
        Profile(account = account, current = section == Destination.Settings, onClick = { onPress(BarItem.Profile) }, modifier = wiring(BarItem.Profile))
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
fun TopCorner(
    section: Destination,
    onBack: (() -> Unit)?,
    playing: Boolean,
    speaker: Player?,
    @StringRes noSpeaker: Int,
    account: Account?,
    frame: FrameState,
    onPress: (BarItem) -> Unit,
) {
    val edges = LocalWindowLayout.current.edges
    val title = frame.innerPage ?: titleOf(section).takeIf { onBack == null }
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = edges.start, end = edges.end + CasaSpace.small, top = edges.top),
        horizontalArrangement = Arrangement.spacedBy(CasaSpace.small),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        onBack?.let {
            CasaIconButton(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.action_back), it, size = TouchTarget, iconSize = sectionIconSize, modifier = Modifier.padding(start = CasaSpace.small))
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
        SpeakerAndProfile(speaker, playing, noSpeaker, account, section, onPress, wiring = { frame.follows(it) })
    }
}

/* The compact player, while there is one, over the destinations with their names. Its place is kept while it is not
   `playerShown`, so that nothing moves with it. */
@Composable
fun BottomBar(section: Destination, track: NowPlaying?, position: () -> Double, playerShown: Boolean, tier: QualityTier?, silentHere: Boolean, offersStats: Boolean, frame: FrameState, onPress: (BarItem) -> Unit, onPlayPause: () -> Unit) {
    val items = barItems(section, hasPlayer = track != null, offersStats = offersStats)
    val edges = LocalWindowLayout.current.edges
    Column(
        modifier = Modifier.fillMaxWidth().padding(start = edges.start, end = edges.end, bottom = edges.bottom),
        verticalArrangement = Arrangement.spacedBy(CasaSpace.small),
    ) {
        if (track != null) {
            if (!playerShown) MiniPlayerArtEffect(track)
            RisingPlayer(playerShown, frame) {
                MiniPlayer(track = track, position = position, tier = tier, silentHere = silentHere, onOpen = { onPress(BarItem.Player) }, onPlayPause = onPlayPause, modifier = frame.follows(BarItem.Player).padding(end = LocalWindowLayout.current.playerEnd).fillMaxWidth())
            }
        }
        Row(modifier = Modifier.fillMaxWidth()) {
            places.filter { it.item in items }.forEach { place ->
                val current = place.destination == section
                CasaSurface(
                    onClick = { onPress(place.item) },
                    modifier = frame.follows(place.item).weight(1f).height(destinationHeight(LocalWindowLayout.current)).semantics { selected = current },
                    shape = ClickableSurfaceDefaults.shape(CasaTheme.shapes.card),
                    colors = CasaFocus.colors(container = Color.Transparent, content = if (current) CasaTheme.colors.text else CasaTheme.colors.textSecondary),
                    border = CasaFocus.border(CasaTheme.shapes.card),
                    scale = CasaFocus.scale,
                ) {
                    Column(modifier = Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                        Box(
                            modifier = Modifier
                                .background(if (current) CasaTheme.colors.fill else Color.Transparent, CasaTheme.shapes.pill)
                                .padding(horizontal = CasaSpace.medium, vertical = sectionIconMargin),
                        ) {
                            Icon(imageVector = place.icon, contentDescription = null, modifier = Modifier.size(sectionIconSize))
                        }
                        Text(text = stringResource(place.label), style = CasaType.caption, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

private const val RISE_MILLIS = 250

/* It comes up from behind the destinations and goes back there. */
@Composable
private fun RisingPlayer(shown: Boolean, frame: FrameState, player: @Composable () -> Unit) {
    val rising = animateFloatAsState(if (shown) 1f else 0f, if (LocalEffects.current.motion) tween(RISE_MILLIS, easing = FastOutSlowInEasing) else snap(), label = "compactPlayer")
    val risen by rising
    DisposableEffect(frame, rising) {
        frame.risingPlayer = rising
        onDispose { frame.risingPlayer = null }
    }
    Box(
        modifier = Modifier.fillMaxWidth().height(miniPlayerFit(LocalWindowLayout.current).height).drawWithContent {
            if (risen == 1f) drawContent() else clipRect { this@drawWithContent.drawContent() }
        },
    ) {
        if (shown || risen > 0f) Box(modifier = Modifier.graphicsLayer { translationY = (1f - risen) * size.height }) { player() }
    }
}

internal fun rightRoom(width: Int, left: Int, centre: Int, gap: Int): Int = (width - left - centre - 2 * gap).coerceAtLeast(0)

/* The compact player's width: what the others leave, within its own bounds. */
internal fun playerRoom(width: Int, centre: Int, right: Int, gap: Int, least: Int, most: Int): Int = (width - centre - right - 2 * gap).coerceIn(least, most)

internal fun centreStart(width: Int, left: Int, centre: Int, right: Int, gap: Int): Int =
    ((width - centre) / 2).coerceAtMost(width - right - gap - centre).coerceAtLeast(left + gap)

private fun target(move: BarMove, frame: FrameState): FocusRequester = when (move) {
    is BarMove.To -> frame.requesters.getValue(move.item)
    BarMove.Content -> FocusRequester.Default
    BarMove.Stay -> FocusRequester.Cancel
}

/* The account in use; Settings sit behind it. */
@Composable
private fun Profile(account: Account?, current: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val label = stringResource(R.string.nav_settings)
    CasaSurface(
        onClick = onClick,
        modifier = modifier.size(profileSize).semantics {
            contentDescription = label
            selected = current
        },
        shape = ClickableSurfaceDefaults.shape(CircleShape),
        colors = CasaFocus.overArt(current = current),
        border = CasaFocus.border(CircleShape, resting = if (current) CasaFocus.edge(CircleShape) else Border.None, aroundPicture = true),
        scale = CasaFocus.pictureScale(),
    ) {
        account?.let { Avatar(account = it, initialStyle = CasaType.rowTitle) }
    }
}

/* Over whatever screen is shown, in the empty strip above the bar's destinations, so it never moves anything. Opaque:
   it can lie over artwork. */
@Composable
fun ReconnectPill(visible: Boolean, modifier: Modifier = Modifier, certificateWanted: Boolean = false) {
    AnimatedVisibility(visible = visible, enter = fadeIn(), exit = fadeOut(), modifier = modifier.padding(top = LocalWindowLayout.current.insets.top + CasaSpace.small / 2)) {
        Text(
            text = stringResource(if (certificateWanted) R.string.error_client_certificate else R.string.frame_reconnecting),
            style = CasaType.caption,
            color = CasaTheme.colors.text,
            modifier = Modifier
                .semantics { liveRegion = LiveRegionMode.Polite }
                .background(CasaTheme.colors.overArtCurrent, CasaTheme.shapes.pill)
                .padding(horizontal = CasaSpace.medium, vertical = CasaSpace.small / 4),
        )
    }
}

@Composable
private fun TopBarPreview(
    section: Destination,
    track: NowPlaying?,
    speaker: Player? = previewSpeaker,
    reconnecting: Boolean = false,
    @StringRes noSpeaker: Int = R.string.mini_no_speakers,
) {
    CasaThemePreview(Themes.dynamic) {
        CasaAmpTheme {
            Box(modifier = Modifier.fillMaxWidth().height(previewHeight)) {
                ThemedBackdrop()
                TopBar(
                    section = section,
                    track = track,
                    position = { 55.0 },
                    tier = QualityTier.LOSSLESS.takeIf { track != null },
                    silentHere = false,
                    speaker = speaker,
                    noSpeaker = noSpeaker,
                    account = previewAccount,
                    offersStats = true,
                    frame = FrameState(),
                    onPress = {},
                    onPlayPause = {},
                )
                ReconnectPill(visible = reconnecting, modifier = Modifier.align(Alignment.TopCenter))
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
private fun TopBarReconnectingPreview() = TopBarPreview(Destination.Home, previewNowPlaying, reconnecting = true)

private val longSpeaker = Player(playerId = "loft", name = "Upstairs Loft Bookshelf Speakers With A Very Long Name")

@Preview(widthDp = 960)
@Composable
private fun TopBarLongSpeakerPreview() = TopBarPreview(Destination.Library, previewNowPlaying, speaker = longSpeaker)

@Preview(widthDp = 960)
@Composable
private fun TopBarNoSpeakerAvailablePreview() =
    TopBarPreview(Destination.Library, previewNowPlaying, speaker = null, noSpeaker = R.string.mini_no_speaker_available)
