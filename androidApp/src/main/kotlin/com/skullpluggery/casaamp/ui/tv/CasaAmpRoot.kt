package com.skullpluggery.casaamp.ui.tv

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import androidx.tv.material3.Surface
import com.skullpluggery.casaamp.core.session.MaSession
import com.skullpluggery.casaamp.core.session.SessionState
import com.skullpluggery.casaamp.ui.common.ConnectViewModel
import com.skullpluggery.casaamp.ui.common.PlaybackViewModel
import com.skullpluggery.casaamp.ui.common.SettingsViewModel
import com.skullpluggery.casaamp.ui.tv.connect.ConnectScreen
import com.skullpluggery.casaamp.ui.tv.frame.BrowseFrame
import com.skullpluggery.casaamp.ui.tv.frame.MiniPlayer
import com.skullpluggery.casaamp.ui.tv.frame.ReconnectBanner
import com.skullpluggery.casaamp.ui.tv.home.HomeScreen
import com.skullpluggery.casaamp.ui.tv.nav.Destination
import com.skullpluggery.casaamp.ui.tv.nowplaying.NowPlayingActions
import com.skullpluggery.casaamp.ui.tv.nowplaying.NowPlayingScreen
import com.skullpluggery.casaamp.ui.tv.panels.QueueActions
import com.skullpluggery.casaamp.ui.tv.panels.QueuePanel
import com.skullpluggery.casaamp.ui.tv.panels.SpeakerActions
import com.skullpluggery.casaamp.ui.tv.panels.SpeakerEntry
import com.skullpluggery.casaamp.ui.tv.panels.SpeakersPanel
import com.skullpluggery.casaamp.ui.tv.settings.SettingsScreen
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

private const val TRANSITION_MILLIS = 220

private fun fade(): ContentTransform =
    fadeIn(tween(TRANSITION_MILLIS)) togetherWith fadeOut(tween(TRANSITION_MILLIS))

@Composable
fun CasaAmpRoot() {
    val session = koinInject<MaSession>()
    val state by session.state.collectAsStateWithLifecycle()
    Surface(modifier = Modifier.fillMaxSize()) {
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

private fun NavBackStack<NavKey>.navigate(destination: Destination) {
    val target = when (destination) {
        Destination.Home -> listOf(Destination.Home)
        Destination.Settings -> listOf(Destination.Home, Destination.Settings)
        Destination.NowPlaying -> this + destination
    }
    if (target == this) return
    clear()
    addAll(target)
}

private enum class Panel { Queue, Speakers }

/* The control that opened a panel can leave the screen while the panel is open, and an unattached requester throws. */
private fun FocusRequester.tryRequestFocus() = runCatching { requestFocus() }.getOrDefault(false)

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
    Box(modifier = Modifier.fillMaxSize()) {
        SignedInNavigation(playback, panelOpen = panel != null, openPanel = openPanel)
        QueuePanelRoute(visible = panel == Panel.Queue, playback = playback, onClose = closePanel)
        SpeakersPanelRoute(visible = panel == Panel.Speakers, playback = playback, onClose = closePanel)
    }
}

@Composable
private fun SignedInNavigation(
    playback: PlaybackViewModel,
    panelOpen: Boolean,
    openPanel: (Panel, List<FocusRequester>) -> Unit,
) {
    val backStack = rememberNavBackStack(Destination.Home)
    val navigate: (Destination) -> Unit = { backStack.navigate(it) }
    val framed: @Composable (Destination, @Composable () -> Unit) -> Unit = { destination, content ->
        FramedRoute(playback, destination, navigate, { openPanel(Panel.Speakers, listOf(it)) }, content)
    }
    NavDisplay(
        backStack = backStack,
        onBack = { backStack.removeLastOrNull() },
        entryDecorators = listOf(rememberSaveableStateHolderNavEntryDecorator(), rememberViewModelStoreNavEntryDecorator()),
        transitionSpec = { fade() },
        popTransitionSpec = { fade() },
        predictivePopTransitionSpec = { fade() },
        entryProvider = entryProvider {
            entry<Destination.Home> { framed(Destination.Home) { HomeScreen() } }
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
    onNavigate: (Destination) -> Unit,
    onOpenSpeakers: (FocusRequester) -> Unit,
    content: @Composable () -> Unit,
) {
    val state by koinInject<MaSession>().state.collectAsStateWithLifecycle()
    val nowPlaying by playback.nowPlaying.collectAsStateWithLifecycle()
    val speaker by playback.selected.collectAsStateWithLifecycle()
    val speakers by playback.speakers.collectAsStateWithLifecycle()
    val message by playback.message.collectAsStateWithLifecycle()
    BrowseFrame(
        current = destination,
        onNavigate = onNavigate,
        banner = { ReconnectBanner(visible = state is SessionState.Connecting) },
        miniPlayer = {
            MiniPlayer(
                nowPlaying = nowPlaying,
                speaker = speaker,
                hasSpeakers = speakers.isNotEmpty(),
                message = message,
                onOpen = { onNavigate(Destination.NowPlaying) },
                onPlayPause = { playback.act { playPause() } },
                onOpenSpeakers = onOpenSpeakers,
            )
        },
        content = content,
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
    val nowPlaying by playback.nowPlaying.collectAsStateWithLifecycle()
    val message by playback.message.collectAsStateWithLifecycle()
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
        message = message,
        position = playback::position,
        actions = actions,
        panelOpen = panelOpen,
        onOpenQueue = onOpenQueue,
        onOpenSpeakers = onOpenSpeakers,
        onBack = onBack,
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
    val selected by playback.selected.collectAsStateWithLifecycle()
    val nowPlaying by playback.nowPlaying.collectAsStateWithLifecycle()
    val hasMusic = (nowPlaying?.queue?.itemCount ?: 0) > 0
    val entries = speakers.map { player ->
        val id = player.playerId
        val grouped = playback.isGrouped(id)
        SpeakerEntry(
            player = player,
            selected = id == selected?.playerId,
            grouped = grouped,
            groupable = grouped || playback.canGroup(id),
            canMoveHere = hasMusic && player.available && id != selected?.playerId,
            leaderName = player.syncedTo?.let { leader -> speakers.firstOrNull { it.playerId == leader }?.name },
        )
    }
    val actions = remember(playback) {
        SpeakerActions(
            select = playback::select,
            changeVolume = { id, delta -> playback.act { changeVolume(id, delta) } },
            toggleMuted = { id -> playback.act { toggleMuted(id) } },
            toggleGroup = { id -> playback.act { toggleGroup(id) } },
            moveQueueTo = { id -> playback.act { moveQueueTo(id) } },
        )
    }
    SpeakersPanel(visible = visible, speakers = entries, actions = actions, onClose = onClose)
}
