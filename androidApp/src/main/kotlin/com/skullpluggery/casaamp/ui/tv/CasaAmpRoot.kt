package com.skullpluggery.casaamp.ui.tv

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import androidx.tv.material3.Surface
import androidx.tv.material3.SurfaceDefaults
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType
import com.skullpluggery.casaamp.core.model.PlayOption
import com.skullpluggery.casaamp.core.playback.defaultPlayOption
import com.skullpluggery.casaamp.core.prefs.Preferences
import com.skullpluggery.casaamp.core.session.MaSession
import com.skullpluggery.casaamp.core.session.SessionState
import com.skullpluggery.casaamp.core.session.baseUrl
import com.skullpluggery.casaamp.core.theme.NowPlayingStyle
import com.skullpluggery.casaamp.core.theme.Themes
import com.skullpluggery.casaamp.ui.common.ConnectViewModel
import com.skullpluggery.casaamp.ui.common.HomeViewModel
import com.skullpluggery.casaamp.ui.common.ItemViewModel
import com.skullpluggery.casaamp.ui.common.LibraryViewModel
import com.skullpluggery.casaamp.ui.common.PlaybackViewModel
import com.skullpluggery.casaamp.ui.common.SearchViewModel
import com.skullpluggery.casaamp.ui.common.SettingsViewModel
import com.skullpluggery.casaamp.ui.common.TrackActions
import com.skullpluggery.casaamp.ui.common.shownMessage
import com.skullpluggery.casaamp.ui.common.effects.ArtBackground
import com.skullpluggery.casaamp.ui.common.effects.LocalArtwork
import com.skullpluggery.casaamp.ui.common.effects.LocalEffects
import com.skullpluggery.casaamp.ui.common.effects.LocalGlassSource
import com.skullpluggery.casaamp.ui.common.effects.glassSource
import com.skullpluggery.casaamp.ui.common.effects.rememberArtwork
import com.skullpluggery.casaamp.ui.common.effects.rememberGlassSource
import com.skullpluggery.casaamp.ui.common.theme.tryRequestFocus
import com.skullpluggery.casaamp.ui.tv.connect.ConnectScreen
import com.skullpluggery.casaamp.ui.tv.frame.BrowseFrame
import com.skullpluggery.casaamp.ui.tv.frame.MiniPlayer
import com.skullpluggery.casaamp.ui.tv.frame.ReconnectBanner
import com.skullpluggery.casaamp.ui.tv.home.HomeScreen
import com.skullpluggery.casaamp.ui.tv.item.ItemActions
import com.skullpluggery.casaamp.ui.tv.item.ItemScreen
import com.skullpluggery.casaamp.ui.tv.library.LibraryScreen
import com.skullpluggery.casaamp.ui.tv.nav.Destination
import com.skullpluggery.casaamp.ui.tv.nowplaying.NowPlayingActions
import com.skullpluggery.casaamp.ui.tv.nowplaying.NowPlayingScreen
import com.skullpluggery.casaamp.ui.tv.panels.QueueActions
import com.skullpluggery.casaamp.ui.tv.panels.QueuePanel
import com.skullpluggery.casaamp.ui.tv.panels.SpeakerActions
import com.skullpluggery.casaamp.ui.tv.panels.SpeakersPanel
import com.skullpluggery.casaamp.ui.tv.search.SearchScreen
import com.skullpluggery.casaamp.ui.tv.settings.SettingsScreen
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

private const val NOW_PLAYING_DIM = 0.35f
private const val BROWSE_DIM = 0.7f
private const val TRANSITION_MILLIS = 220
private const val TRANSITION_OUT_MILLIS = 90

/* Screens share one background, so the outgoing one would show through the incoming one's empty
   areas: it leaves quickly while the incoming one eases in. */
private fun fade(): ContentTransform =
    fadeIn(tween(TRANSITION_MILLIS, easing = LinearOutSlowInEasing)) togetherWith fadeOut(tween(TRANSITION_OUT_MILLIS))

@Composable
fun CasaAmpRoot() {
    val session = koinInject<MaSession>()
    val state by session.state.collectAsStateWithLifecycle()
    Surface(modifier = Modifier.fillMaxSize(), colors = SurfaceDefaults.colors(containerColor = Color.Transparent)) {
        /* Signing out takes SignedInRoot out of composition, and with it the entry decorator's store
           provider, which clears every entry's ViewModels: nothing browsed survives into the next session. */
        if (state is SessionState.SignedOut) ConnectRoute() else SignedInRoot()
    }
}

@Composable
private fun ConnectRoute() {
    val viewModel = koinViewModel<ConnectViewModel>()
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    ConnectScreen(
        address = viewModel.address,
        username = viewModel.username,
        password = viewModel.password,
        ui = ui,
        onSignIn = viewModel::signIn,
    )
}

/* Returns whether the back stack changed: two quick OKs must not open the same page twice. */
private fun NavBackStack<NavKey>.navigate(destination: Destination): Boolean {
    if (lastOrNull() == destination) return false
    val target = when (destination) {
        Destination.Home -> listOf(Destination.Home)
        Destination.Search, Destination.Library, Destination.Settings -> listOf(Destination.Home, destination)
        Destination.NowPlaying, is Destination.Item -> this + destination
    }
    if (target == this) return false
    clear()
    addAll(target)
    return true
}

private enum class Panel { Queue, Speakers }

/* An entry leaving with the pop transition is no longer on the back stack, so the section is remembered from when it opened. */
private fun NavBackStack<NavKey>.railSectionOf(destination: Destination): Destination {
    val stack = filterIsInstance<Destination>()
    return stack.take(stack.indexOf(destination) + 1).lastOrNull { it in railSections } ?: Destination.Home
}

private val railSections = listOf(Destination.Home, Destination.Search, Destination.Library, Destination.Settings)

@Composable
private fun SignedInRoot() {
    val playback = koinViewModel<PlaybackViewModel>()
    var panel by remember { mutableStateOf<Panel?>(null) }
    var returnFocus by remember { mutableStateOf(emptyList<FocusRequester>()) }
    val openPanel = { opened: Panel, targets: List<FocusRequester> ->
        returnFocus = targets
        panel = opened
    }
    val closePanel = { panel = null }
    LaunchedEffect(panel) {
        if (panel == null) {
            returnFocus.firstOrNull { it.tryRequestFocus() }
            returnFocus = emptyList()
        }
    }
    val backStack = rememberNavBackStack(Destination.Home)
    val glass = rememberGlassSource()
    val artUrl by playback.backgroundArt.collectAsStateWithLifecycle()
    // The one background behind every signed-in screen: frames, screens and the rail draw none of their own.
    CompositionLocalProvider(LocalArtwork provides rememberArtwork(artUrl)) {
        Box(modifier = Modifier.fillMaxSize()) {
            BackgroundRoute(backStack, hasArtwork = artUrl != null, panelOpen = panel != null, Modifier.glassSource(glass, LocalEffects.current.blur))
            CompositionLocalProvider(LocalGlassSource provides glass) {
                SignedInNavigation(backStack, playback, panelOpen = panel != null, openPanel = openPanel)
                QueuePanelRoute(visible = panel == Panel.Queue, playback = playback, onClose = closePanel)
                SpeakersPanelRoute(visible = panel == Panel.Speakers, playback = playback, onClose = closePanel)
            }
        }
    }
}

internal fun backgroundDim(top: NavKey?): Float = if (top == Destination.NowPlaying) NOW_PLAYING_DIM else BROWSE_DIM

/* Drifting redraws the screen and re-blurs any glass over it, so it runs only where the artwork is the
   point: now playing, with artwork, and no panel over it. */
internal fun backgroundDrifts(top: NavKey?, hasArtwork: Boolean, panelOpen: Boolean, motion: Boolean): Boolean =
    motion && top == Destination.NowPlaying && hasArtwork && !panelOpen

@Composable
private fun BackgroundRoute(backStack: NavBackStack<NavKey>, hasArtwork: Boolean, panelOpen: Boolean, modifier: Modifier) {
    val top = backStack.lastOrNull()
    ArtBackground(
        dim = backgroundDim(top),
        drifting = backgroundDrifts(top, hasArtwork = hasArtwork, panelOpen = panelOpen, motion = LocalEffects.current.motion),
        modifier = modifier,
    )
}

@Composable
private fun SignedInNavigation(
    backStack: NavBackStack<NavKey>,
    playback: PlaybackViewModel,
    panelOpen: Boolean,
    openPanel: (Panel, List<FocusRequester>) -> Unit,
) {
    val navigate: (Destination) -> Unit = { backStack.navigate(it) }
    val framed: @Composable (Destination, @Composable () -> Unit) -> Unit = { destination, content ->
        val section = remember(destination) { backStack.railSectionOf(destination) }
        FramedRoute(playback, section, backStack::navigate, { openPanel(Panel.Speakers, listOf(it)) }, content)
    }
    NavDisplay(
        backStack = backStack,
        onBack = { backStack.removeLastOrNull() },
        entryDecorators = listOf(rememberSaveableStateHolderNavEntryDecorator(), rememberViewModelStoreNavEntryDecorator()),
        transitionSpec = { fade() },
        popTransitionSpec = { fade() },
        predictivePopTransitionSpec = { fade() },
        entryProvider = entryProvider {
            entry<Destination.Home> { framed(Destination.Home) { HomeRoute(playback, navigate) } }
            entry<Destination.Search> { framed(Destination.Search) { SearchRoute(playback, navigate) } }
            entry<Destination.Library> { framed(Destination.Library) { LibraryRoute(playback, navigate) } }
            entry<Destination.Item> { framed(it) { ItemRoute(it, playback, navigate) } }
            entry<Destination.Settings> { framed(Destination.Settings) { SettingsRoute() } }
            entry<Destination.NowPlaying> {
                NowPlayingRoute(
                    playback = playback,
                    panelOpen = panelOpen,
                    onOpenQueue = { openPanel(Panel.Queue, it) },
                    onOpenSpeakers = { openPanel(Panel.Speakers, it) },
                    onBack = { backStack.removeLastOrNull() },
                )
            }
        },
    )
}

@Composable
private fun FramedRoute(
    playback: PlaybackViewModel,
    destination: Destination,
    onNavigate: (Destination) -> Boolean,
    onOpenSpeakers: (FocusRequester) -> Unit,
    content: @Composable () -> Unit,
) {
    val state by koinInject<MaSession>().state.collectAsStateWithLifecycle()
    val nowPlaying by playback.nowPlaying.collectAsStateWithLifecycle()
    val speaker by playback.selected.collectAsStateWithLifecycle()
    val noSpeaker by playback.noSpeakerMessage.collectAsStateWithLifecycle()
    val message by playback.message.collectAsStateWithLifecycle()
    BrowseFrame(
        current = destination,
        onNavigate = onNavigate,
        banner = { ReconnectBanner(visible = state is SessionState.Connecting) },
        miniPlayer = {
            MiniPlayer(
                nowPlaying = nowPlaying,
                speaker = speaker,
                noSpeaker = noSpeaker,
                message = shownMessage(message, reconnecting = state is SessionState.Connecting),
                onOpen = { onNavigate(Destination.NowPlaying) },
                onPlayPause = { playback.act { playPause() } },
                onOpenSpeakers = onOpenSpeakers,
            )
        },
        content = content,
    )
}

@Composable
private fun HomeRoute(playback: PlaybackViewModel, onNavigate: (Destination) -> Unit) {
    val viewModel = koinViewModel<HomeViewModel>()
    val rows by viewModel.rows.collectAsStateWithLifecycle()
    HomeScreen(
        rows = rows,
        baseUrl = rememberBaseUrl(),
        onItem = { item -> openOrPlay(item, playback, onNavigate) },
        onRetry = viewModel::retry,
    )
}

private fun openOrPlay(item: MediaItem, playback: PlaybackViewModel, onNavigate: (Destination) -> Unit) {
    when (item.mediaType) {
        MediaType.TRACK, MediaType.RADIO -> playback.playMedia(listOf(item.uri), defaultPlayOption(item.mediaType))
        MediaType.ARTIST, MediaType.ALBUM, MediaType.PLAYLIST ->
            onNavigate(Destination.Item(item.mediaType, item.itemId, item.provider, item.name, item.uri, item.art?.proxyId))
        MediaType.FOLDER, MediaType.UNKNOWN -> Unit
    }
}

@Composable
private fun rememberBaseUrl(): String {
    val state by koinInject<MaSession>().state.collectAsStateWithLifecycle()
    return state.baseUrl
}

@Composable
private fun rememberTrackActions(playback: PlaybackViewModel) = remember(playback) {
    TrackActions(
        playNext = { playback.playMedia(listOf(it.uri), PlayOption.NEXT, done = R.string.playback_playing_next) },
        addToQueue = { playback.playMedia(listOf(it.uri), PlayOption.ADD, done = R.string.playback_added_to_queue) },
    )
}

@Composable
private fun LibraryRoute(playback: PlaybackViewModel, onNavigate: (Destination) -> Unit) {
    val viewModel = koinViewModel<LibraryViewModel>()
    val tab by viewModel.tab.collectAsStateWithLifecycle()
    LibraryScreen(
        tab = tab,
        baseUrl = rememberBaseUrl(),
        onSelect = viewModel::select,
        onOpen = viewModel::open,
        onLoadMore = viewModel::loadMore,
        onItem = { item -> openOrPlay(item, playback, onNavigate) },
        trackActions = rememberTrackActions(playback),
    )
}

@Composable
private fun ItemRoute(destination: Destination.Item, playback: PlaybackViewModel, onNavigate: (Destination) -> Unit) {
    val viewModel = koinViewModel<ItemViewModel> { parametersOf(destination) }
    val header by viewModel.header.collectAsStateWithLifecycle()
    val tracks by viewModel.tracks.collectAsStateWithLifecycle()
    val albums by viewModel.albums.collectAsStateWithLifecycle()
    val trackActions = rememberTrackActions(playback)
    val uri = destination.uri
    val actions = remember(playback, viewModel, trackActions) {
        ItemActions(
            play = { playback.playMedia(listOf(uri), PlayOption.REPLACE) },
            playNext = { playback.playMedia(listOf(uri), PlayOption.NEXT, done = R.string.playback_playing_next) },
            addToQueue = { playback.playMedia(listOf(uri), PlayOption.ADD, done = R.string.playback_added_to_queue) },
            playTrack = { track ->
                if (destination.mediaType == MediaType.ARTIST) {
                    playback.playMedia(listOf(track.uri), PlayOption.PLAY)
                } else {
                    playback.playMedia(listOf(uri), PlayOption.REPLACE, startItem = track.uri)
                }
            },
            openAlbum = { album -> openOrPlay(album, playback, onNavigate) },
            retry = viewModel::retry,
            track = trackActions,
        )
    }
    ItemScreen(header = header, tracks = tracks, albums = albums, baseUrl = rememberBaseUrl(), actions = actions)
}

@Composable
private fun SearchRoute(playback: PlaybackViewModel, onNavigate: (Destination) -> Unit) {
    val viewModel = koinViewModel<SearchViewModel>()
    val results by viewModel.results.collectAsStateWithLifecycle()
    val shown by viewModel.shown.collectAsStateWithLifecycle()
    SearchScreen(
        query = viewModel.query,
        results = results,
        shown = shown,
        baseUrl = rememberBaseUrl(),
        onItem = { item -> openOrPlay(item, playback, onNavigate) },
        onSearchNow = viewModel::searchNow,
        onRetry = viewModel::retry,
    )
}

@Composable
private fun SettingsRoute() {
    val viewModel = koinViewModel<SettingsViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val signingOut by viewModel.signingOut.collectAsStateWithLifecycle()
    SettingsScreen(state = state, signingOut = signingOut, onSignOut = viewModel::signOut)
}

@Composable
private fun NowPlayingRoute(
    playback: PlaybackViewModel,
    panelOpen: Boolean,
    onOpenQueue: (List<FocusRequester>) -> Unit,
    onOpenSpeakers: (List<FocusRequester>) -> Unit,
    onBack: () -> Unit,
) {
    val state by koinInject<MaSession>().state.collectAsStateWithLifecycle()
    val nowPlaying by playback.nowPlaying.collectAsStateWithLifecycle()
    val noSpeaker by playback.noSpeakerMessage.collectAsStateWithLifecycle()
    val message by playback.message.collectAsStateWithLifecycle()
    val quality by playback.quality.collectAsStateWithLifecycle()
    val theme by koinInject<Preferences>().theme.collectAsStateWithLifecycle()
    val actions = remember(playback) {
        NowPlayingActions(
            playPause = { playback.act { playPause() } },
            next = { playback.act { next() } },
            previous = { playback.act { previous() } },
            skip = { seconds -> playback.act { skip(seconds) } },
            toggleShuffle = { playback.act { toggleShuffle() } },
            cycleRepeat = { playback.act { cycleRepeat() } },
        )
    }
    NowPlayingScreen(
        state = nowPlaying,
        quality = quality,
        noSpeaker = noSpeaker,
        message = shownMessage(message, reconnecting = state is SessionState.Connecting),
        reconnecting = state is SessionState.Connecting,
        position = playback::position,
        actions = actions,
        panelOpen = panelOpen,
        onOpenQueue = onOpenQueue,
        onOpenSpeakers = onOpenSpeakers,
        onBack = onBack,
        vinylMode = Themes.byId(theme).nowPlaying == NowPlayingStyle.VINYL,
    )
}

@Composable
private fun QueuePanelRoute(visible: Boolean, playback: PlaybackViewModel, onClose: () -> Unit) {
    val queue by playback.queueList.collectAsStateWithLifecycle()
    val nowPlaying by playback.nowPlaying.collectAsStateWithLifecycle()
    val actions = remember(playback) {
        QueueActions(
            watch = playback::watchQueue,
            loadMore = playback::loadMoreQueue,
            retry = playback::retryQueue,
            play = { id -> playback.act { play(id) } },
            playNext = { id -> playback.act { playNext(id) } },
            move = { id, shift -> playback.act { move(id, shift) } },
            remove = { id -> playback.act { remove(id) } },
            clear = { playback.act { clearQueue() } },
        )
    }
    QueuePanel(
        visible = visible,
        queue = queue,
        baseUrl = nowPlaying?.baseUrl.orEmpty(),
        actions = actions,
        onClose = onClose,
    )
}

@Composable
private fun SpeakersPanelRoute(visible: Boolean, playback: PlaybackViewModel, onClose: () -> Unit) {
    val speakers by playback.speakers.collectAsStateWithLifecycle()
    val loaded by playback.speakersLoaded.collectAsStateWithLifecycle()
    val actions = remember(playback) {
        SpeakerActions(
            select = playback::select,
            changeVolume = { id, delta -> playback.act { changeVolume(id, delta) } },
            toggleMuted = { id -> playback.act { toggleMuted(id) } },
            toggleGroup = { id -> playback.act { toggleGroup(id) } },
            moveQueueTo = { id -> playback.act { moveQueueTo(id) } },
            retryThisTv = playback::retryThisTv,
        )
    }
    SpeakersPanel(visible = visible, loaded = loaded, speakers = speakers.rows, thisTv = speakers.thisTv, actions = actions, onClose = onClose)
}
