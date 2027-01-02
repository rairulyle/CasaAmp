package com.skullpluggery.casaamp.ui.tv

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.animation.EnterExitState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.scene.Scene
import androidx.navigation3.ui.LocalNavAnimatedContentScope
import androidx.navigation3.ui.NavDisplay
import androidx.tv.material3.Surface
import androidx.tv.material3.SurfaceDefaults
import com.skullpluggery.casaamp.BuildConfig
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.audio.PathFix
import com.skullpluggery.casaamp.core.image.ArtSize
import com.skullpluggery.casaamp.core.image.artworkUrl
import com.skullpluggery.casaamp.core.library.ItemQualities
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType
import com.skullpluggery.casaamp.core.model.PlayOption
import com.skullpluggery.casaamp.core.network.LocalNetworkPermission
import com.skullpluggery.casaamp.core.playback.AskedMusic
import com.skullpluggery.casaamp.core.playback.VolumeKeys
import com.skullpluggery.casaamp.core.playback.compactPlayerShown
import com.skullpluggery.casaamp.core.playback.defaultPlayOption
import com.skullpluggery.casaamp.core.playback.homeHeroOf
import com.skullpluggery.casaamp.core.prefs.Preferences
import com.skullpluggery.casaamp.core.providers.ProvidersRepository
import com.skullpluggery.casaamp.core.session.ChangeAddressError
import com.skullpluggery.casaamp.core.session.ConnectionNotice
import com.skullpluggery.casaamp.core.session.MaSession
import com.skullpluggery.casaamp.core.session.SessionState
import com.skullpluggery.casaamp.core.session.SignInError
import com.skullpluggery.casaamp.core.session.baseUrl
import com.skullpluggery.casaamp.core.statistics.offersStatistics
import com.skullpluggery.casaamp.core.theme.Themes
import com.skullpluggery.casaamp.diagnostics.TouchRecord
import com.skullpluggery.casaamp.playback.LocalSpeaker
import com.skullpluggery.casaamp.playback.LocalSpeakerStatus
import com.skullpluggery.casaamp.playback.canPlay24Bit
import com.skullpluggery.casaamp.playback.canSetMixer
import com.skullpluggery.casaamp.signin.rememberCertificateChooser
import com.skullpluggery.casaamp.tags.rememberOffersTagWriting
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.LocalConnection
import com.skullpluggery.casaamp.theme.LocalEffects
import com.skullpluggery.casaamp.theme.LocalStatusBarGround
import com.skullpluggery.casaamp.theme.PageArt
import com.skullpluggery.casaamp.theme.SteadyColors
import com.skullpluggery.casaamp.theme.ThemedBackdrop
import com.skullpluggery.casaamp.theme.preloadArtwork
import com.skullpluggery.casaamp.ui.common.AccountsViewModel
import com.skullpluggery.casaamp.ui.common.AudioPathViewModel
import com.skullpluggery.casaamp.ui.common.BrowseViewModel
import com.skullpluggery.casaamp.ui.common.CoverFlights
import com.skullpluggery.casaamp.ui.common.HeroViewModel
import com.skullpluggery.casaamp.ui.common.HomeShelf
import com.skullpluggery.casaamp.ui.common.HomeRowsViewModel
import com.skullpluggery.casaamp.ui.common.HomeViewModel
import com.skullpluggery.casaamp.ui.common.IdleConditions
import com.skullpluggery.casaamp.ui.common.IdleWatch
import com.skullpluggery.casaamp.ui.common.ItemViewModel
import com.skullpluggery.casaamp.ui.common.LibraryViewModel
import com.skullpluggery.casaamp.ui.common.Loadable
import com.skullpluggery.casaamp.ui.common.LocalCardActions
import com.skullpluggery.casaamp.ui.common.LocalCoverPage
import com.skullpluggery.casaamp.ui.common.PageColorsFly
import com.skullpluggery.casaamp.ui.common.rememberFlown
import com.skullpluggery.casaamp.ui.common.LocalEmptyItems
import com.skullpluggery.casaamp.ui.common.LocalFocusReporter
import com.skullpluggery.casaamp.ui.common.LocalInputUsed
import com.skullpluggery.casaamp.ui.common.LocalItemQualities
import com.skullpluggery.casaamp.ui.common.LocalLibraryMembers
import com.skullpluggery.casaamp.ui.common.LocalLikes
import com.skullpluggery.casaamp.ui.common.LocalListened
import com.skullpluggery.casaamp.ui.common.LocalMessageShown
import com.skullpluggery.casaamp.ui.common.LocalNewPlaylist
import com.skullpluggery.casaamp.ui.common.LocalPlayingItem
import com.skullpluggery.casaamp.ui.common.LocalProviderNames
import com.skullpluggery.casaamp.ui.common.LocalSays
import com.skullpluggery.casaamp.ui.common.LocalTextFieldFocus
import com.skullpluggery.casaamp.ui.common.LocalTrackSounds
import com.skullpluggery.casaamp.ui.common.LocalTrackStarts
import com.skullpluggery.casaamp.ui.common.LocalWindowLayout
import com.skullpluggery.casaamp.ui.common.LyricsViewModel
import com.skullpluggery.casaamp.ui.common.MediaActions
import com.skullpluggery.casaamp.ui.common.MessageTone
import com.skullpluggery.casaamp.ui.common.NewReleaseViewModel
import com.skullpluggery.casaamp.ui.common.PartyViewModel
import com.skullpluggery.casaamp.ui.common.PlaybackMessage
import com.skullpluggery.casaamp.ui.common.PlaybackViewModel
import com.skullpluggery.casaamp.ui.common.PointerUse
import com.skullpluggery.casaamp.ui.common.ProvideWindowLayout
import com.skullpluggery.casaamp.ui.common.RefreshLike
import com.skullpluggery.casaamp.ui.common.RowViewModel
import com.skullpluggery.casaamp.ui.common.SearchViewModel
import com.skullpluggery.casaamp.ui.common.SettingsViewModel
import com.skullpluggery.casaamp.ui.common.StatsViewModel
import com.skullpluggery.casaamp.ui.common.StatusBarIcons
import com.skullpluggery.casaamp.ui.common.artworkInView
import com.skullpluggery.casaamp.ui.common.byTouch
import com.skullpluggery.casaamp.ui.common.heroShelves
import com.skullpluggery.casaamp.ui.common.onTouched
import com.skullpluggery.casaamp.ui.common.opensNowPlaying
import com.skullpluggery.casaamp.ui.common.rememberVoiceInput
import com.skullpluggery.casaamp.ui.common.shownMessage
import com.skullpluggery.casaamp.ui.common.showsHero
import com.skullpluggery.casaamp.ui.common.showsPointerControls
import com.skullpluggery.casaamp.ui.common.theme.CasaAmpTheme
import com.skullpluggery.casaamp.ui.common.theme.tryRequestFocus
import com.skullpluggery.casaamp.ui.tv.accounts.AccountPickerScreen
import com.skullpluggery.casaamp.ui.tv.connect.EntryFlow
import com.skullpluggery.casaamp.ui.tv.connect.SignedOutReport
import com.skullpluggery.casaamp.ui.tv.connect.WithProblemLink
import com.skullpluggery.casaamp.ui.tv.frame.AsksForLocalNetwork
import com.skullpluggery.casaamp.ui.tv.frame.BarAction
import com.skullpluggery.casaamp.ui.tv.frame.BarAtTop
import com.skullpluggery.casaamp.ui.tv.frame.BarFacts
import com.skullpluggery.casaamp.ui.tv.frame.BarItem
import com.skullpluggery.casaamp.ui.tv.frame.BottomBar
import com.skullpluggery.casaamp.ui.tv.frame.BrowseFrame
import com.skullpluggery.casaamp.ui.tv.frame.ConnectionPill
import com.skullpluggery.casaamp.ui.tv.frame.FrameState
import com.skullpluggery.casaamp.ui.tv.frame.FrontPage
import com.skullpluggery.casaamp.ui.tv.frame.HomeHeroActions
import com.skullpluggery.casaamp.ui.tv.frame.LocalFrame
import com.skullpluggery.casaamp.ui.tv.frame.LocalTouchRecord
import com.skullpluggery.casaamp.ui.tv.frame.MessageArea
import com.skullpluggery.casaamp.ui.tv.frame.MessageChip
import com.skullpluggery.casaamp.ui.tv.frame.OpeningBack
import com.skullpluggery.casaamp.ui.tv.frame.PillOver
import com.skullpluggery.casaamp.ui.tv.frame.PlayerGrows
import com.skullpluggery.casaamp.ui.tv.frame.PlayerSheetHost
import com.skullpluggery.casaamp.ui.tv.frame.TopBar
import com.skullpluggery.casaamp.ui.tv.frame.TopCorner
import com.skullpluggery.casaamp.ui.tv.frame.UpdatedPill
import com.skullpluggery.casaamp.ui.tv.frame.VolumeIndicator
import com.skullpluggery.casaamp.ui.tv.frame.VolumeTravels
import com.skullpluggery.casaamp.ui.tv.frame.barPress
import com.skullpluggery.casaamp.ui.tv.frame.barsRoom
import com.skullpluggery.casaamp.ui.tv.frame.VolumeHintPill
import com.skullpluggery.casaamp.ui.tv.frame.VolumePlace
import com.skullpluggery.casaamp.ui.tv.frame.kindOf
import com.skullpluggery.casaamp.ui.tv.frame.partAt
import com.skullpluggery.casaamp.ui.tv.frame.pillPlace
import com.skullpluggery.casaamp.ui.tv.frame.pillsStandOn
import com.skullpluggery.casaamp.ui.tv.frame.volumePlace
import com.skullpluggery.casaamp.ui.tv.frame.recordsTouches
import com.skullpluggery.casaamp.ui.tv.frame.rememberPlayerSheet
import com.skullpluggery.casaamp.ui.tv.frame.speakerFace
import com.skullpluggery.casaamp.ui.tv.frame.underPlayer
import com.skullpluggery.casaamp.ui.tv.home.HomeRowsEditing
import com.skullpluggery.casaamp.ui.tv.home.HomeScreen
import com.skullpluggery.casaamp.ui.tv.home.OwnHero
import com.skullpluggery.casaamp.ui.tv.item.ItemActions
import com.skullpluggery.casaamp.ui.tv.item.ItemScreen
import com.skullpluggery.casaamp.ui.tv.item.Playing
import com.skullpluggery.casaamp.ui.tv.item.rememberPageArt
import com.skullpluggery.casaamp.ui.tv.library.BrowseActions
import com.skullpluggery.casaamp.ui.tv.library.LibraryScreen
import com.skullpluggery.casaamp.ui.tv.library.RowScreen
import com.skullpluggery.casaamp.ui.tv.nav.CarriedPage
import com.skullpluggery.casaamp.ui.tv.nav.Destination
import com.skullpluggery.casaamp.ui.tv.nav.PageBack
import com.skullpluggery.casaamp.ui.tv.nav.PageRequests
import com.skullpluggery.casaamp.ui.tv.nav.PagesBack
import com.skullpluggery.casaamp.ui.tv.nav.activityResumed
import com.skullpluggery.casaamp.ui.tv.nav.askedOf
import com.skullpluggery.casaamp.ui.tv.nav.opening
import com.skullpluggery.casaamp.ui.tv.nav.openingOver
import com.skullpluggery.casaamp.ui.tv.nav.pageChange
import com.skullpluggery.casaamp.ui.tv.nav.pageWay
import com.skullpluggery.casaamp.ui.tv.nav.sectionOf
import com.skullpluggery.casaamp.ui.tv.nav.sections
import com.skullpluggery.casaamp.ui.tv.nav.transform
import com.skullpluggery.casaamp.ui.tv.nowplaying.LookPicker
import com.skullpluggery.casaamp.ui.tv.nowplaying.LyricsShown
import com.skullpluggery.casaamp.ui.tv.nowplaying.NowPlayingActions
import com.skullpluggery.casaamp.ui.tv.nowplaying.NowPlayingScreen
import com.skullpluggery.casaamp.ui.tv.nowplaying.RestingControls
import com.skullpluggery.casaamp.ui.tv.nowplaying.WithLyrics
import com.skullpluggery.casaamp.ui.tv.panels.AboutPanel
import com.skullpluggery.casaamp.ui.tv.panels.AboutText
import com.skullpluggery.casaamp.ui.tv.panels.AudioPathPanel
import com.skullpluggery.casaamp.ui.tv.panels.HomeRowsActions
import com.skullpluggery.casaamp.ui.tv.panels.HomeRowsPanel
import com.skullpluggery.casaamp.ui.tv.panels.LocalSheetPills
import com.skullpluggery.casaamp.ui.tv.panels.NewPlaylistPanel
import com.skullpluggery.casaamp.ui.tv.panels.NewReleasePanel
import com.skullpluggery.casaamp.ui.tv.panels.QueueActions
import com.skullpluggery.casaamp.ui.tv.panels.QueuePanel
import com.skullpluggery.casaamp.ui.tv.panels.ReleasePage
import com.skullpluggery.casaamp.ui.tv.panels.ReleasePagePanel
import com.skullpluggery.casaamp.ui.tv.panels.SpeakerActions
import com.skullpluggery.casaamp.ui.tv.panels.SpeakersPanel
import com.skullpluggery.casaamp.ui.tv.panels.TagPanel
import com.skullpluggery.casaamp.ui.tv.panels.TagSubject
import com.skullpluggery.casaamp.ui.tv.panels.installedPage
import com.skullpluggery.casaamp.ui.tv.panels.pageOf
import com.skullpluggery.casaamp.ui.tv.panels.problemPage
import com.skullpluggery.casaamp.ui.tv.search.SearchKeyUse
import com.skullpluggery.casaamp.ui.tv.search.SearchRequest
import com.skullpluggery.casaamp.ui.tv.search.SearchRequests
import com.skullpluggery.casaamp.ui.tv.search.SearchScreen
import com.skullpluggery.casaamp.ui.tv.search.searchKeyUse
import com.skullpluggery.casaamp.ui.tv.settings.DiagnosticsRoute
import com.skullpluggery.casaamp.ui.tv.settings.ApacheLicenceRoute
import com.skullpluggery.casaamp.ui.tv.settings.GplRoute
import com.skullpluggery.casaamp.ui.tv.settings.LicencesRoute
import com.skullpluggery.casaamp.ui.tv.settings.OtherLicencesRoute
import com.skullpluggery.casaamp.ui.tv.settings.ReleaseChecks
import com.skullpluggery.casaamp.ui.tv.settings.ReportProblemRoute
import com.skullpluggery.casaamp.ui.tv.settings.Setting
import com.skullpluggery.casaamp.ui.tv.settings.SettingsActions
import com.skullpluggery.casaamp.ui.tv.settings.SettingsScreen
import com.skullpluggery.casaamp.ui.tv.settings.SettingsValues
import com.skullpluggery.casaamp.ui.tv.stats.StatsScreen
import com.skullpluggery.casaamp.update.openPage
import com.skullpluggery.casaamp.update.thisBuild
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

@Composable
fun CasaAmpRoot() {
    val session = koinInject<MaSession>()
    val storedAccounts by session.accounts.collectAsStateWithLifecycle()
    val state by session.state.collectAsStateWithLifecycle()
    val preferences = koinInject<Preferences>()
    val reduceEffects by preferences.reduceEffects.collectAsStateWithLifecycle()
    val colorSource by preferences.colorSource.collectAsStateWithLifecycle()
    val playback = koinViewModel<PlaybackViewModel>()
    val heroes = koinViewModel<HeroViewModel>()
    val accounts = koinViewModel<AccountsViewModel>()
    val playingArt by playback.backgroundArt.collectAsStateWithLifecycle()
    val colours by heroes.focused.colours.collectAsStateWithLifecycle()
    var top by remember { mutableStateOf<NavKey?>(null) }
    val signedOut = state is SessionState.SignedOut
    var reporting by remember(signedOut) { mutableStateOf(false) }
    val artUrl = artworkInView(top, colours, playingArt).takeUnless { signedOut }
    /* Around the theme too: it asks again for the artwork its colours come from. */
    CompositionLocalProvider(LocalConnection provides (state as? SessionState.Ready)?.seq) { CasaTheme(spec = Themes.dynamic, artUrl = artUrl, reduceEffects = reduceEffects, colorSource = colorSource) {
        CasaAmpTheme {
            PointerUse { ProvideWindowLayout { AsksForLocalNetwork(koinInject()) {
                // Test tags show as resource ids, so a screen dump can tell the mini-player from a track row.
                Surface(modifier = Modifier.fillMaxSize().semantics { testTagsAsResourceId = true }, colors = SurfaceDefaults.colors(containerColor = Color.Transparent)) {
                    /* Signing out takes SignedInRoot out of composition, and with it the entry decorator's store
                       provider, which clears every entry's ViewModels: nothing browsed survives into the next session.
                       The key does the same for a switch so quick that signed out never reached a frame. */
                    if (signedOut) ThemedBackdrop()
                    when {
                        !signedOut -> key(storedAccounts.firstOrNull { it.active }?.id) {
                            SignedInRoot(playback, heroes, accounts, onTop = { top = it })
                        }
                        reporting -> SignedOutReport(koinViewModel(), onClose = { reporting = false })
                        else -> WithProblemLink(onReport = { reporting = true }) { EntryFlow(accounts) { AccountsRoute(accounts, onClose = {}) } }
                    }
                }
            } } }
        }
    } }
}

/* Asks for the local network once `wanted` says that something the user is after cannot go on without it. */
@Composable
private fun LocalNetworkNeed(wanted: Boolean) {
    val permission = koinInject<LocalNetworkPermission>()
    LaunchedEffect(wanted) { if (wanted) permission.needed() }
}

@Composable
private fun AccountsRoute(viewModel: AccountsViewModel, onClose: () -> Unit) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val chooser = rememberCertificateChooser()
    LocalNetworkNeed(ui.failure?.error == SignInError.LOCAL_NETWORK)
    AccountPickerScreen(
        ui = ui,
        onPick = { viewModel.pick(it, onInUse = onClose) },
        onAdd = viewModel::add,
        onChooseCertificate = chooser?.let { { account -> it.choose(account.baseUrl) { alias -> viewModel.certificateChosen(account.id, alias) } } },
    )
}

/* Returns whether the back stack changed: two quick OKs must not open the same page twice. */
private fun NavBackStack<NavKey>.navigate(destination: Destination, target: List<NavKey> = opening(destination)): Boolean {
    if (target == this) return false
    clear()
    addAll(target)
    return true
}

private enum class Panel { Queue, Speakers, AudioPath, Tag, Party, About, NewPlaylist, NewRelease, ReleasePage, HomeRows }

/* Screens that fill the whole frame, without the top bar. */
private val fullScreens = setOf<NavKey>(Destination.NowPlaying, Destination.Accounts)

/* By touch no screen takes the focus kept for it, and a later one, opened with keys, would. */
internal fun FrameState.dropBarFocus(touch: Boolean) {
    if (touch) pendingBarFocus = null
}

private val directionKeys = setOf(Key.DirectionUp, Key.DirectionDown, Key.DirectionLeft, Key.DirectionRight)

@Composable
private fun SignedInRoot(playback: PlaybackViewModel, heroes: HeroViewModel, accounts: AccountsViewModel, onTop: (NavKey?) -> Unit) {
    val lyrics = koinViewModel<LyricsViewModel>()
    val audio = koinViewModel<AudioPathViewModel>()
    val preferences = koinInject<Preferences>()
    val frame = remember { FrameState() }
    val idle = remember { IdleWatch() }
    /* The last of them is in front; the others are still open under it. */
    var panels by remember { mutableStateOf(emptyList<Panel>()) }
    val panel = panels.lastOrNull()
    var returnFocus by remember { mutableStateOf(emptyList<FocusRequester>()) }
    /* Whether now playing or the speakers' panel was opened for the volume, and starts on it. */
    var atVolume by remember { mutableStateOf(false) }
    val openPanel = { opened: Panel, targets: List<FocusRequester> ->
        atVolume = false
        returnFocus = targets
        panels = listOf(opened)
    }
    val openOver = { opened: Panel -> panels = panels + opened }
    val closePanel = { panels = panels.dropLast(1) }
    var panelShowsLevel by remember { mutableStateOf(false) }
    var tagSubject by remember { mutableStateOf<TagSubject?>(null) }
    val openTag = { subject: TagSubject ->
        tagSubject = subject
        openOver(Panel.Tag)
    }.takeIf { rememberOffersTagWriting() }
    var aboutText by remember { mutableStateOf<AboutText?>(null) }
    val openAbout = { about: AboutText ->
        aboutText = about
        openOver(Panel.About)
    }
    var newPlaylistFor by remember { mutableStateOf<MediaItem?>(null) }
    val askForPlaylist = remember {
        { track: MediaItem, returnTo: FocusRequester? ->
            newPlaylistFor = track
            openPanel(Panel.NewPlaylist, listOfNotNull(returnTo))
        }
    }
    LaunchedEffect(panel) {
        if (panel == null) {
            returnFocus.firstOrNull { it.tryRequestFocus() }
            returnFocus = emptyList()
        }
    }
    val backOnPicker = remember { accounts.takeReturnToPicker() }
    /* Settings under that picker is new, so it is told where it was left. */
    var settingsStart by remember { mutableStateOf(Setting.SwitchAccount.takeIf { backOnPicker }) }
    val start = remember {
        if (backOnPicker) arrayOf(Destination.Home, Destination.Settings, Destination.Accounts) else arrayOf(Destination.Home)
    }
    val backStack = rememberNavBackStack(*start)
    val top = backStack.lastOrNull()
    val layout = LocalWindowLayout.current
    val pages = backStack.filter { it != Destination.NowPlaying }
    /* The page in front, or right under now playing. */
    val page = pages.lastOrNull()
    val sheet = rememberPlayerSheet(open = top == Destination.NowPlaying)
    frame.playerSheet = sheet
    frame.front = { FrontPage(kindOf(backStack.lastOrNull() as? Destination), backStack.size - 1, panels.map { it.name }) }
    val touch = byTouch()
    LaunchedEffect(top, page) {
        onTop(top)
        heroes.focused.setHeroOnTop(showsHero(page), settled = touch || page == Destination.Home)
    }
    LaunchedEffect(top, touch) { frame.dropBarFocus(touch) }
    val nowPlaying by playback.nowPlaying.collectAsStateWithLifecycle()
    val message by playback.message.collectAsStateWithLifecycle()
    val whenIdle by preferences.showNowPlayingWhenIdle.collectAsStateWithLifecycle()
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsState()
    /* Back from now playing comes back to the screen, and to the bar item that had focus if one had, also after a page was
       opened from now playing in between. */
    var nowPlayingOpenedFrom by remember { mutableStateOf<BarItem?>(null) }
    val closeNowPlaying: () -> Unit = {
        /* It is still there while it leaves: a second press then must not close the page under it. */
        if (backStack.lastOrNull() == Destination.NowPlaying) {
            frame.pendingBarFocus = nowPlayingOpenedFrom
            backStack.removeLastOrNull()
        }
    }
    val dispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
    val openingBack = remember(dispatcher) { dispatcher?.let { OpeningBack(it, closeNowPlaying) } }
    DisposableEffect(openingBack) { onDispose { openingBack?.leave() } }
    LaunchedEffect(openingBack, top) { if (top != Destination.NowPlaying) openingBack?.leave() }
    val openNowPlaying = {
        val from = frame.focusedBarItem
        if (backStack.navigate(Destination.NowPlaying)) {
            atVolume = false
            nowPlayingOpenedFrom = from
            openingBack?.take(playerThere = !sheet.gone)
        }
    }
    val showVolume by preferences.showVolumeInPlayer.collectAsStateWithLifecycle()
    val placeOfVolume = volumePlace(showVolume, layout, hasTrack = nowPlaying?.hasTrack == true, duration = nowPlaying?.duration)
    val openVolume = {
        when (placeOfVolume) {
            VolumePlace.PLAYER -> {
                openNowPlaying()
                /* Up from there led to the hint. */
                nowPlayingOpenedFrom = BarItem.Home
            }
            VolumePlace.SPEAKERS -> openPanel(Panel.Speakers, listOf(frame.requesters.getValue(BarItem.Home)))
        }
        atVolume = true
    }
    LaunchedEffect(playback) {
        playback.played.collect { option ->
            val open = backStack.lastOrNull() == Destination.NowPlaying
            if (opensNowPlaying(option, enabled = preferences.openNowPlayingOnPlay.value, nowPlayingOpen = open)) openNowPlaying()
        }
    }
    LaunchedEffect(idle) {
        val conditions = snapshotFlow {
            IdleConditions(
                playing = nowPlaying?.isPlaying == true,
                browsing = backStack.lastOrNull() != Destination.NowPlaying,
                typing = frame.typing,
                panelOpen = panel != null,
                enabled = whenIdle,
                resumed = lifecycle.isAtLeast(Lifecycle.State.RESUMED),
            )
        }
        idle.watch(conditions, onIdle = openNowPlaying)
    }
    /* The page takes focus itself, not the button that opened the panel. */
    val leavePanel = {
        returnFocus = emptyList()
        panels = emptyList()
    }
    val openFromNowPlaying: (Destination) -> Unit = { destination ->
        leavePanel()
        backStack.navigate(destination)
    }
    val newRelease = koinViewModel<NewReleaseViewModel>()
    val openNewRelease = { openPanel(Panel.NewRelease, listOfNotNull(frame.focusedBarItem?.let(frame.requesters::getValue))) }
    val atHome = top == Destination.Home && lifecycle.isAtLeast(Lifecycle.State.RESUMED)
    /* Only on coming to Home: whoever has gone on with something in the meantime is told the next time. */
    LaunchedEffect(newRelease, atHome) {
        if (!atHome) return@LaunchedEffect
        val release = idle.ifUntouched { newRelease.due() } ?: return@LaunchedEffect
        if (panel != null) return@LaunchedEffect
        newRelease.show(release)
        openNewRelease()
    }
    val activity = LocalContext.current
    var releasePage by remember { mutableStateOf(installedPage) }
    val openReleasePage = { opened: ReleasePage, returnTo: List<FocusRequester> ->
        if (!layout.television && activity.openPage(opened.url)) {
            closePanel()
        } else {
            releasePage = opened
            openPanel(Panel.ReleasePage, returnTo)
        }
    }
    val openInstalledPage = { returnTo: List<FocusRequester> -> openReleasePage(installedPage, returnTo) }.takeUnless { BuildConfig.PLAY_STORE }
    val homeRows = koinViewModel<HomeRowsViewModel>()
    var renamedRow by remember { mutableStateOf<String?>(null) }
    val editHomeRows = remember(homeRows) {
        HomeRowsEditing(
            hide = { homeRows.show(it, false) },
            open = { returnTo, rename ->
                renamedRow = rename
                openPanel(Panel.HomeRows, listOfNotNull(returnTo))
            },
        )
    }
    val searches = koinInject<SearchRequests>()
    val resumed = activityResumed()
    val search = searches.pending.askedOf(resumed)
    LaunchedEffect(search) {
        if (search == null) return@LaunchedEffect
        if (top == Destination.Accounts) accounts.closed()
        openFromNowPlaying(Destination.Search)
    }
    val pageRequests = koinInject<PageRequests>()
    LaunchedEffect(pageRequests.pending, resumed) {
        val page = pageRequests.take(resumed) ?: return@LaunchedEffect
        if (top == Destination.Accounts) accounts.closed()
        if (page != Destination.NowPlaying) return@LaunchedEffect openFromNowPlaying(page)
        leavePanel()
        openNowPlaying()
    }
    val pointer = showsPointerControls()
    val motion = LocalEffects.current.motion
    val scope = rememberCoroutineScope()
    val onPress: (BarItem) -> Unit = { item ->
        when (val action = barPress(item)) {
            is BarAction.Navigate -> if (backStack.navigate(action.destination)) {
                frame.pendingBarFocus = item
                heroes.focused.openedFromBar()
            } else if (item == BarItem.Search) {
                searches.pending = SearchRequest.Field
            } else if (pointer) {
                scope.launch { frame.content?.target?.toTop(animated = motion) }
            }
            BarAction.OpenNowPlaying -> openNowPlaying()
            BarAction.PlayPause -> playback.act { playPause() }
            BarAction.Next -> playback.act { next() }
            BarAction.OpenSpeakers -> openPanel(Panel.Speakers, listOf(frame.requesters.getValue(BarItem.Speakers)))
        }
    }
    val reportTyping = remember(frame) { { typing: Boolean -> frame.typing = typing } }
    val providerNames by koinInject<ProvidersRepository>().names.collectAsStateWithLifecycle()
    val session = koinInject<MaSession>()
    val state by session.state.collectAsStateWithLifecycle()
    /* This is composed anew for every account. */
    val accountId = remember { session.accountId }
    val likes by playback.knownLikes.collectAsStateWithLifecycle()
    val emptyItems by playback.emptyItems.collectAsStateWithLifecycle()
    val listened by playback.knownListened.collectAsStateWithLifecycle()
    val members by playback.libraryMembers.collectAsStateWithLifecycle()
    val notice by session.connectionNotice.collectAsStateWithLifecycle()
    LocalNetworkNeed(notice == ConnectionNotice.LOCAL_NETWORK_WANTED)
    CompositionLocalProvider(
        LocalFrame provides frame,
        LocalTextFieldFocus provides reportTyping,
        LocalProviderNames provides providerNames,
        LocalItemQualities provides koinInject<ItemQualities>(),
        LocalPlayingItem provides nowPlaying?.playingItem,
        LocalTrackStarts provides (nowPlaying?.run { isPlaying && showsStarting } == true),
        LocalTrackSounds provides (nowPlaying?.isHeard == true),
        LocalLikes provides likes,
        LocalEmptyItems provides emptyItems,
        LocalListened provides listened,
        LocalLibraryMembers provides members,
        LocalNewPlaylist provides askForPlaylist,
        LocalMessageShown provides playback.messageShown,
        LocalSays provides playback::show,
        LocalInputUsed provides idle::keyPressed,
        LocalTouchRecord provides koinInject<TouchRecord>(),
    ) {
        // The one backdrop behind every signed-in screen: the bar, frames and screens draw none of their own.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .onTouched(idle::keyPressed)
                .recordsTouches(frame::partAt)
                .onPreviewKeyEvent { event ->
                    when (event.type) {
                        KeyEventType.KeyDown -> {
                            frame.keyPresses++
                            frame.movingByKey = event.key in directionKeys
                            idle.keyPressed()
                        }
                        KeyEventType.KeyUp -> frame.movingByKey = false
                    }
                    val use = searchKeyUse(event.key, event.type, event.nativeKeyEvent.repeatCount)
                    if (use == SearchKeyUse.Open) searches.pending = SearchRequest.Voice
                    use != SearchKeyUse.NotOurs
                },
        ) {
            ThemedBackdrop()
            val heroTarget by heroes.focused.target.collectAsStateWithLifecycle()
            val context = LocalContext.current
            LaunchedEffect(heroTarget?.smallArt) {
                val small = heroTarget?.smallArt ?: return@LaunchedEffect
                preloadArtwork(context, small, shown = heroTarget?.cardArt)
                heroes.focused.coloursReady(small)
            }
            val player: @Composable () -> Unit = {
                NowPlayingRoute(
                    playback = playback,
                    lyricsModel = lyrics,
                    audio = audio,
                    panelOpen = panel != null,
                    atVolume = atVolume,
                    onOpenQueue = { openPanel(Panel.Queue, it) },
                    onOpenSpeakers = { openPanel(Panel.Speakers, it) },
                    onOpenAudioPath = { openPanel(Panel.AudioPath, it) },
                    onOpenParty = { openPanel(Panel.Party, it) },
                    onNavigate = openFromNowPlaying,
                    onBack = closeNowPlaying,
                )
            }
            val volumeKeys = koinInject<VolumeKeys>()
            val keysChange by volumeKeys.shown.collectAsStateWithLifecycle()
            val inLine by volumeKeys.inLine.collectAsStateWithLifecycle()
            VolumeTravels(sheet, keysChange, inLine) { volumePill ->
            PlayerGrows(sheet, nowPlaying?.takeIf { it.hasTrack }) { Box(modifier = Modifier.fillMaxSize().underPlayer(sheet)) {
                val serverUrl = rememberBaseUrl()
                PagesBack { back -> CoverFlights(flies = { back?.carried == null }, held = { back?.byFinger == true }, colorsOf = { artworkUrl(serverUrl, it.art, ArtSize.S80) }) {
                    SignedInNavigation(back, backStack, pages, playback, heroes, accounts, panelOpen = panel != null, underPlayer = sheet.open, openTag = openTag, openAbout = openAbout, settingsStart = settingsStart, onSettingsStarted = { settingsStart = null }, newRelease = newRelease, onNewRelease = {
                        if (panel == null && backStack.lastOrNull() == Destination.Settings) openNewRelease()
                    }, openInstalledPage = openInstalledPage?.let { open -> { open(emptyList()) } }, openProblemPage = { openReleasePage(problemPage(it), emptyList()) }, editHomeRows = editHomeRows)
                } }
                if (page is Destination && page !in fullScreens) BarArea(backStack.sectionOf(page), subpage = page !in sections, playback, audio, frame, preferences.accounts.offersStatistics(state, accountId), notice, onPress)
            }
            PlayerSheetHost(sheet, panelOpen = { panel != null }, player) }
            val levelInPanel = panelShowsLevel && (panel == Panel.Speakers || panel == Panel.Party)
            CompositionLocalProvider(LocalSheetPills provides {
                ConnectionPill(notice)
                VolumeIndicator(volumePill, hidden = levelInPanel, travel = null)
            }) {
                QueuePanelRoute(
                    visible = panel == Panel.Queue,
                    playback = playback,
                    message = message,
                    onNavigate = openFromNowPlaying,
                    onClose = closePanel,
                )
                SpeakersPanelRoute(visible = Panel.Speakers in panels || Panel.Party in panels, atParty = Panel.Party in panels, playback = playback, message = message, openTag = openTag, atVolume = atVolume, onClose = closePanel, onLevelShown = { panelShowsLevel = it })
                TagPanelRoute(visible = panel == Panel.Tag, subject = tagSubject, playback = playback, message = message, onClose = closePanel)
                HomeRowsPanelRoute(homeRows, visible = panel == Panel.HomeRows, rename = renamedRow, message = message, onClose = closePanel)
                AboutPanel(visible = panel == Panel.About, about = aboutText, message = message, onClose = closePanel)
                NewPlaylistPanel(
                    visible = panel == Panel.NewPlaylist,
                    track = newPlaylistFor,
                    message = message,
                    onCreate = { name, on, track, onRefused -> playback.createPlaylist(name, on, track) { made -> if (made) closePanel() else onRefused() } },
                    onClose = closePanel,
                )
                newRelease.release.collectAsStateWithLifecycle().value?.let { release ->
                    NewReleasePanel(
                        visible = panel == Panel.NewRelease,
                        release = release,
                        onOpenPage = {
                            newRelease.decline()
                            openReleasePage(pageOf(release), returnFocus)
                        },
                        onDecline = {
                            newRelease.decline()
                            closePanel()
                        },
                    )
                }
                ReleasePagePanel(visible = panel == Panel.ReleasePage, page = releasePage, onClose = closePanel)
                AudioPathPanelRoute(
                    visible = panel == Panel.AudioPath,
                    audio = audio,
                    playback = playback,
                    message = message,
                    onOpenSetting = {
                        settingsStart = it
                        leavePanel()
                        backStack.navigate(Destination.Settings, backStack.openingOver(Destination.Settings))
                    },
                    onClose = closePanel,
                )
            }
            val ground = LocalStatusBarGround.current
            StatusBarIcons(dark = { ground.bright && (sheet.gone || sheet.offset > 0.5f) })
            val playerThere by remember(frame) { derivedStateOf { frame.playerRisen > 0.5f } }
            val pillOver = if (top != Destination.NowPlaying || volumePill.travels) PillOver.PAGE else if (frame.lyricsOpen) PillOver.LYRICS else PillOver.PLAYER
            val place = pillPlace(layout, pillOver, pillsStandOn(layout, frame.bottomBarHeight, playerThere))
            val silentHere by playback.shownIsSilentHere.collectAsStateWithLifecycle()
            /* On every other page the compact player tells it. */
            val silence = PlaybackMessage(R.string.speaker_silent_here, MessageTone.Info).takeIf { silentHere && pillOver == PillOver.PLAYER }
            val pageMessage = shownMessage(message ?: silence, noticeShown = notice != null, panelOpen = panel != null).takeUnless { top == Destination.Accounts }
            MessageArea(place) {
                MessageChip(pageMessage)
                openInstalledPage?.let { open -> UpdatedPill(onHome = atHome && panel == null, onOpenNotes = { open(listOf(frame.requesters.getValue(BarItem.Home))) }) }
                /* The account picker tells itself how signing in goes. */
                ConnectionPill(notice.takeUnless { panel != null || top == Destination.Accounts })
                VolumeIndicator(volumePill, hidden = panel != null)
                VolumeHintPill(
                    listens = panel == null && top != Destination.Accounts,
                    place = placeOfVolume,
                    onAdjust = openVolume.takeUnless { top == Destination.NowPlaying },
                )
            }
            }
        }
    }
}

@Composable
private fun BarArea(
    section: Destination,
    subpage: Boolean,
    playback: PlaybackViewModel,
    audio: AudioPathViewModel,
    frame: FrameState,
    offersStats: Boolean,
    notice: ConnectionNotice?,
    onPress: (BarItem) -> Unit,
) {
    val playing by audio.playing.collectAsStateWithLifecycle()
    val session = koinInject<MaSession>()
    val accounts by session.accounts.collectAsStateWithLifecycle()
    val chosen by playback.selected.collectAsStateWithLifecycle()
    val noSpeaker by playback.noSpeakerMessage.collectAsStateWithLifecycle()
    val speaker = speakerFace(notice, chosen, noSpeaker)
    val silentHere by playback.shownIsSilentHere.collectAsStateWithLifecycle()
    val layout = LocalWindowLayout.current
    val track = playing?.track?.takeIf { it.hasTrack }
    val playingNow by rememberUpdatedState(playing?.now)
    /* Another one for another track only: the server tells of the position all the time, which must not lay out the bar again. */
    val position = remember(playback, track) { { playback.position(playingNow) } }
    val account = accounts.firstOrNull { it.active }
    val previous = remember(playback) { { playback.act { previous() }; Unit } }
    val playerShown = compactPlayerShown(onHome = section == Destination.Home && !subpage, hero = homeHeroOf(track, shelves = null), page = frame.heroPage, heroInView = frame.heroInView)
    val facts = BarFacts(section, track, position, playerShown, silentHere = silentHere, offersStats = offersStats, onPress = onPress, onPrevious = previous)
    Box(modifier = Modifier.fillMaxSize()) {
        BarAtTop(frame) {
            if (layout.sectionsBelow) {
                val back = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
                TopCorner(section, onBack = { back?.onBackPressed(); Unit }.takeIf { subpage || frame.innerPage != null }, playing = track?.showsPlaying == true, speaker = speaker, account = account, frame = frame, onPress = onPress, track = track)
            } else {
                TopBar(facts, speaker = speaker, account = account, frame = frame)
            }
        }
        if (layout.sectionsBelow) {
            Box(modifier = Modifier.align(Alignment.BottomStart)) {
                val room = barsRoom(layout, hasPlayer = track != null)
                DisposableEffect(frame, room) {
                    frame.bottomBarHeight = room
                    onDispose { frame.bottomBarHeight = 0.dp }
                }
                BottomBar(facts, frame)
            }
        }
    }
}

@Composable
private fun SignedInNavigation(
    back: PageBack?,
    backStack: NavBackStack<NavKey>,
    pages: List<NavKey>,
    playback: PlaybackViewModel,
    heroes: HeroViewModel,
    accounts: AccountsViewModel,
    panelOpen: Boolean,
    underPlayer: Boolean,
    openTag: ((TagSubject) -> Unit)?,
    openAbout: (AboutText) -> Unit,
    settingsStart: Setting?,
    onSettingsStarted: () -> Unit,
    newRelease: NewReleaseViewModel,
    onNewRelease: () -> Unit,
    openInstalledPage: (() -> Unit)?,
    openProblemPage: (url: String) -> Unit,
    editHomeRows: HomeRowsEditing,
) {
    val navigate: (Destination) -> Unit = { backStack.navigate(it) }
    val cardActions = rememberTrackActions(playback, navigate, openTag = openTag)
    val motion = LocalEffects.current.motion
    /* By an entry's key, also of one that has left the back stack and is still on screen. */
    val pageSections = remember { mutableMapOf<Any, Destination>() }
    val itemPages = remember { mutableMapOf<Any, String>() }
    /* The page that was opened from a card of each page, until that is back. */
    val openedOver = remember { mutableMapOf<NavKey, String>() }
    val flown = rememberFlown()
    val playingArt by playback.backgroundArt.collectAsStateWithLifecycle()
    val change = { from: Scene<NavKey>, to: Scene<NavKey>, goesBack: Boolean, byFinger: Boolean ->
        val way = pageWay(pageSections.of(from), pageSections.of(to), goesBack)
        val deeper = itemPages[(if (goesBack) from else to).entries.last().contentKey]
        pageChange(motion, byFinger, flies = deeper != null && flown(deeper)).transform(way)
    }
    val artBehind: @Composable (Destination.Item) -> () -> String? = { destination ->
        val under = remember { mutableStateOf<NavKey?>(null) }
        val place = backStack.indexOf(destination)
        if (place > 0) under.value = backStack[place - 1].also { openedOver[it] = destination.uri }
        val playingNow by rememberUpdatedState(playingArt);
        { artworkInView(under.value, heroes.focused.artBefore(destination.uri), playingNow) }
    }
    val framed: @Composable (Destination, @Composable () -> Unit) -> Unit = { destination, content ->
        val section = remember(destination) { backStack.sectionOf(destination) }
        val pagesChange = LocalNavAnimatedContentScope.current.transition
        val comes = pagesChange.targetState == EnterExitState.Visible
        val over = openedOver[destination]
        val flies = destination is Destination.Item && flown(destination.uri)
        val isBack = comes && pagesChange.currentState == EnterExitState.Visible
        if (isBack && backStack.lastOrNull() == destination) SideEffect { openedOver.remove(destination) }
        SteadyColors(
            leaves = !comes,
            comes = comes && !isBack && over != null,
            art = over?.let { artworkInView(destination, heroes.focused.artBefore(it), playingArt) },
        ) { CarriedPage(back, inFront = backStack.lastOrNull() == destination, flies = flies) { carried ->
            Box(modifier = carried.fillMaxSize()) {
                BrowseFrame(
                    screen = destination,
                    section = section,
                    onGoHome = { backStack.navigate(Destination.Home) },
                    onTop = { backStack.lastOrNull() == destination },
                    covered = panelOpen,
                    underPlayer = underPlayer,
                    content = { CompositionLocalProvider(LocalCardActions provides cardActions, LocalTrackSounds provides (LocalTrackSounds.current && !underPlayer), content = content) },
                )
            }
        } }
    }
    NavDisplay(
        backStack = pages,
        onBack = { backStack.removeLastOrNull() },
        entryDecorators = listOf(rememberSaveableStateHolderNavEntryDecorator(), rememberViewModelStoreNavEntryDecorator()),
        transitionSpec = { change(initialState, targetState, false, false) },
        popTransitionSpec = { change(initialState, targetState, true, false) },
        predictivePopTransitionSpec = { change(initialState, targetState, true, true) },
        entryProvider = entryProvider<NavKey> {
            entry<Destination.Home> {
                framed(Destination.Home) { HomeRoute(playback, heroes, navigate, editHomeRows) }
            }
            entry<Destination.Row> { framed(it) { ListedRoute(it, playback, navigate) } }
            entry<Destination.Folder> { framed(it) { ListedRoute(it, playback, navigate) } }
            entry<Destination.Search> {
                framed(Destination.Search) {
                    CompositionLocalProvider(LocalFocusReporter provides heroes.focused) { SearchRoute(playback, navigate) }
                }
            }
            entry<Destination.Library> {
                framed(Destination.Library) {
                    CompositionLocalProvider(LocalFocusReporter provides heroes.focused) { LibraryRoute(playback, navigate) }
                }
            }
            entry<Destination.Stats> { framed(Destination.Stats) { StatsRoute(playback, navigate) } }
            entry<Destination.Item> { framed(it) { CompositionLocalProvider(LocalCoverPage provides it.uri) { ItemRoute(it, onTop = backStack.lastOrNull() == it, playback, heroes, navigate, openAbout, behind = artBehind(it), left = { it !in backStack }, onGone = { if (backStack.lastOrNull() == it) backStack.removeLastOrNull() }) } } }
            entry<Destination.Settings> { framed(Destination.Settings) { SettingsRoute(accounts, navigate, settingsStart, onSettingsStarted, newRelease, onNewRelease, openInstalledPage, openHomeRows = { editHomeRows.open(null, null) }) } }
            entry<Destination.Licences> { framed(Destination.Licences) {
                LicencesRoute(
                    onOpenGpl = { navigate(Destination.Gpl) },
                    onOpenApache = { navigate(Destination.ApacheLicence) },
                    onOpenOther = { navigate(Destination.OtherLicences) },
                )
            } }
            entry<Destination.Gpl> { framed(Destination.Gpl) { GplRoute() } }
            entry<Destination.ApacheLicence> { framed(Destination.ApacheLicence) { ApacheLicenceRoute() } }
            entry<Destination.OtherLicences> { framed(Destination.OtherLicences) { OtherLicencesRoute() } }
            entry<Destination.Diagnostics> { framed(Destination.Diagnostics) { DiagnosticsRoute(koinViewModel(), onReport = { navigate(Destination.ReportProblem) }) } }
            entry<Destination.ReportProblem> { framed(Destination.ReportProblem) { ReportProblemRoute(koinViewModel(), openProblemPage) } }
            entry<Destination.Accounts> {
                /* The entry is still there while it fades out: a second press then must not close the screen under it. */
                val open = backStack.lastOrNull() == Destination.Accounts
                val close = {
                    if (backStack.lastOrNull() == Destination.Accounts) {
                        accounts.closed()
                        backStack.removeLastOrNull()
                    }
                }
                CarriedPage(back, inFront = open) { carried ->
                    BackHandler(enabled = open, onBack = close)
                    Box(modifier = carried.fillMaxSize()) { AccountsRoute(accounts, onClose = close) }
                }
            }
        }.let { entryOf ->
            { key ->
                entryOf(key).also {
                    if (key is Destination) pageSections[it.contentKey] = backStack.sectionOf(key)
                    if (key is Destination.Item) itemPages[it.contentKey] = key.uri
                }
            }
        },
    )
}

private fun Map<Any, Destination>.of(scene: Scene<NavKey>): Destination = this[scene.entries.last().contentKey] ?: Destination.Home

@Composable
private fun HomeRoute(playback: PlaybackViewModel, heroes: HeroViewModel, onNavigate: (Destination) -> Unit, editRows: HomeRowsEditing) {
    val viewModel = koinViewModel<HomeViewModel>()
    val rows by viewModel.rows.collectAsStateWithLifecycle()
    val topArtists by viewModel.topArtists.collectAsStateWithLifecycle()
    HomeScreen(
        rows = rows,
        topArtists = topArtists,
        baseUrl = rememberBaseUrl(),
        onItem = { item -> openOrPlay(item, playback, onNavigate) },
        onStats = { onNavigate(Destination.Stats) },
        onRow = { onNavigate(Destination.Row(it.itemId, it.provider, it.name)) },
        editRows = editRows,
        onRetry = viewModel::retry,
        hero = rememberOwnHero(rows, playback, heroes, onNavigate),
    )
}

@Composable
private fun rememberOwnHero(rows: Loadable<List<HomeShelf>>, playback: PlaybackViewModel, heroes: HeroViewModel, onNavigate: (Destination) -> Unit): OwnHero {
    val playingNow = playback.playingNow.collectAsStateWithLifecycle()
    val nowPlaying by remember(playingNow) { derivedStateOf { playingNow.value?.track } }
    val awaited by playback.awaitedMusic.collectAsStateWithLifecycle()
    val shows = remember(nowPlaying, rows, awaited) { homeHeroOf(nowPlaying, heroShelves(rows), awaited) }
    val silentHere by playback.shownIsSilentHere.collectAsStateWithLifecycle()
    val actions = remember(playback, onNavigate) {
        HomeHeroActions(
            openPlaying = { onNavigate(Destination.NowPlaying) },
            playPause = { playback.act { playPause() } },
            open = { openOrPlay(it, playback, onNavigate) },
            play = { playback.playMedia(listOf(it.uri), defaultPlayOption(it.mediaType)) },
        )
    }
    val playing = remember(playback, playingNow, nowPlaying) { Playing(nowPlaying) { playback.position(playingNow.value) } }
    return OwnHero(shows, silentHere, playing, heroes.focused, actions)
}

@Composable
private fun ListedRoute(destination: Destination.Listed, playback: PlaybackViewModel, onNavigate: (Destination) -> Unit) {
    val viewModel = koinViewModel<RowViewModel> { parametersOf(destination) }
    val page by viewModel.page.collectAsStateWithLifecycle()
    RowScreen(
        title = destination.name,
        page = page,
        baseUrl = rememberBaseUrl(),
        onLoadMore = viewModel::loadMore,
        onItem = { item -> openOrPlay(item, playback, onNavigate) },
    )
}

private fun openOrPlay(item: MediaItem, playback: PlaybackViewModel, onNavigate: (Destination) -> Unit) {
    when (item.mediaType) {
        MediaType.TRACK, MediaType.RADIO, MediaType.PODCAST_EPISODE -> playback.playMedia(listOf(item.uri), defaultPlayOption(item.mediaType))
        MediaType.ARTIST, MediaType.ALBUM, MediaType.PLAYLIST, MediaType.GENRE, MediaType.AUDIOBOOK, MediaType.PODCAST -> openPage(item, onNavigate)
        MediaType.FOLDER -> item.path?.let { onNavigate(Destination.Folder(it, item.name)) }
        MediaType.UNKNOWN -> Unit
    }
}

private fun openPage(item: MediaItem, onNavigate: (Destination) -> Unit) =
    onNavigate(Destination.Item(item.mediaType, item.itemId, item.provider, item.name, item.uri, item.art?.proxyId, item.totalEpisodes))

@Composable
private fun rememberBaseUrl(): String {
    val state by koinInject<MaSession>().state.collectAsStateWithLifecycle()
    return state.baseUrl
}

@Composable
private fun rememberTrackActions(playback: PlaybackViewModel, onNavigate: (Destination) -> Unit, page: MediaItem? = null, openTag: ((TagSubject) -> Unit)? = null) = remember(playback, page, openTag != null) {
    MediaActions(
        playNext = { playback.playMedia(listOf(it.uri), PlayOption.NEXT, done = R.string.playback_playing_next) },
        addToQueue = { playback.playMedia(listOf(it.uri), PlayOption.ADD, done = R.string.playback_added_to_queue) },
        shuffle = { playback.playMedia(listOf(it.uri), PlayOption.REPLACE, shuffled = true) },
        startMix = { playback.startMix(it.uri) },
        openPage = { openPage(it, onNavigate) },
        toggleLike = playback::toggleLike,
        toggleDislike = playback::toggleDislike,
        refreshLike = playback::refreshLike,
        playlists = playback.playlists,
        page = page,
        writeTag = openTag?.let { open -> { open(TagSubject(it.name, item = it.uri)) } },
        checkEmpty = playback::checkEmpty,
        mark = playback::mark,
        addToLibrary = playback::addToLibrary,
        removeFromLibrary = playback::removeFromLibrary,
    )
}

@Composable
private fun LibraryRoute(playback: PlaybackViewModel, onNavigate: (Destination) -> Unit) {
    val viewModel = koinViewModel<LibraryViewModel>()
    val tab by viewModel.tab.collectAsStateWithLifecycle()
    val browser = koinViewModel<BrowseViewModel>()
    val browse by browser.tab.collectAsStateWithLifecycle()
    val browseActions = remember(browser, viewModel, playback) {
        BrowseActions(
            select = {
                viewModel.leave()
                browser.select()
            },
            open = browser::open,
            up = browser::up,
            loadMore = browser::loadMore,
            playFolder = { playback.playMedia(listOf(it.uri), PlayOption.REPLACE) },
        )
    }
    LibraryScreen(
        tab = tab,
        browse = browse,
        browseActions = browseActions,
        baseUrl = rememberBaseUrl(),
        onSelect = {
            browser.leave()
            viewModel.select(it)
        },
        onOpen = {
            browser.leave()
            viewModel.open(it)
        },
        onLoadMore = viewModel::loadMore,
        onLoadBefore = viewModel::loadBefore,
        onSort = viewModel::sort,
        onSource = viewModel::showSource,
        onLikedOnly = viewModel::showLikedOnly,
        onJump = viewModel::jumpTo,
        onToTop = viewModel::toTop,
        onItem = { item -> openOrPlay(item, playback, onNavigate) },
        trackActions = rememberTrackActions(playback, onNavigate),
    )
}

@Composable
private fun StatsRoute(playback: PlaybackViewModel, onNavigate: (Destination) -> Unit) {
    val viewModel = koinViewModel<StatsViewModel>()
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    StatsScreen(
        ui = ui,
        baseUrl = rememberBaseUrl(),
        onSelect = viewModel::select,
        onItem = { item -> openOrPlay(item, playback, onNavigate) },
        onRetry = viewModel::retry,
    )
}

@Composable
private fun ItemRoute(destination: Destination.Item, onTop: Boolean, playback: PlaybackViewModel, heroes: HeroViewModel, onNavigate: (Destination) -> Unit, openAbout: (AboutText) -> Unit, behind: () -> String?, left: () -> Boolean, onGone: () -> Unit) {
    val viewModel = koinViewModel<ItemViewModel> { parametersOf(destination) }
    val header by viewModel.header.collectAsStateWithLifecycle()
    val gone by viewModel.gone.collectAsStateWithLifecycle()
    LaunchedEffect(gone, onTop) { if (gone && onTop) onGone() }
    val baseUrl = rememberBaseUrl()
    val art = rememberPageArt(header, baseUrl)
    LaunchedEffect(heroes, header, art, onTop) { if (onTop) heroes.focused.opened(destination.uri, header, art) }
    val leaves by rememberUpdatedState(left)
    DisposableEffect(heroes, destination, onTop) {
        onDispose { if (onTop) heroes.focused.closed(destination.uri, left = leaves()) }
    }
    val tracks by viewModel.tracks.collectAsStateWithLifecycle()
    val releases by viewModel.releases.collectAsStateWithLifecycle()
    val source by viewModel.source.collectAsStateWithLifecycle()
    val tracksSort by viewModel.tracksSort.collectAsStateWithLifecycle()
    val tracksKind by viewModel.tracksKind.collectAsStateWithLifecycle()
    val guestOn by viewModel.guestOn.collectAsStateWithLifecycle()
    val similar by viewModel.similar.collectAsStateWithLifecycle()
    val albumRows by viewModel.albumRows.collectAsStateWithLifecycle()
    val trackRows by viewModel.trackRows.collectAsStateWithLifecycle()
    val genre by viewModel.genre.collectAsStateWithLifecycle()
    LaunchedEffect(viewModel, onTop) { if (onTop) viewModel.shown() }
    val awaited by playback.awaitedMusic.collectAsStateWithLifecycle()
    val playingNow by playback.playingNow.collectAsStateWithLifecycle()
    val nowPlaying = playingNow?.track
    LaunchedEffect(viewModel, nowPlaying?.playingItem?.uri, nowPlaying?.isPlaying, tracks is Loadable.Ready) { viewModel.playingChanged(nowPlaying) }
    RefreshLike(header, playback::refreshLike)
    val trackActions = rememberTrackActions(playback, onNavigate, page = header)
    val uri = destination.uri
    val actions = remember(playback, viewModel, trackActions) {
        ItemActions(
            play = { playback.playMedia(listOf(uri), defaultPlayOption(destination.mediaType)) },
            shuffle = { playback.playMedia(listOf(uri), PlayOption.REPLACE, shuffled = true) },
            playNext = { playback.playMedia(listOf(uri), PlayOption.NEXT, done = R.string.playback_playing_next) },
            addToQueue = { playback.playMedia(listOf(uri), PlayOption.ADD, done = R.string.playback_added_to_queue) },
            startMix = { playback.startMix(uri) },
            playTrack = { track ->
                playback.playOnPage(destination.mediaType, uri, track.uri) { (viewModel.tracks.value as? Loadable.Ready)?.value.orEmpty().map { it.uri } }
            },
            playChapter = { playback.playOnPage(destination.mediaType, uri, it.position.toString()) },
            openPage = { openOrPlay(it, playback, onNavigate) },
            toggleLike = { playback.toggleLike(viewModel.header.value) },
            sort = viewModel::sort,
            showSource = viewModel::showSource,
            retry = viewModel::retry,
            track = trackActions,
            openAbout = openAbout,
        )
    }
    val pageColors = remember(baseUrl, art) { artworkUrl(baseUrl, art, ArtSize.S80)?.let { PageArt(it, shown = artworkUrl(baseUrl, art, ArtSize.S256)) } }
    PageColorsFly(pageColors, behind) { ItemScreen(
        header = header,
        tracks = tracks,
        releases = releases,
        source = source,
        pageArt = art,
        baseUrl = baseUrl,
        actions = actions,
        tracksKind = tracksKind,
        tracksSort = tracksSort,
        guestOn = guestOn,
        similar = similar,
        albumRows = albumRows,
        trackRows = trackRows,
        genre = genre,
        starting = awaited == AskedMusic.Media(listOf(uri), defaultPlayOption(destination.mediaType)),
        playing = remember(playback, playingNow) { playingNow.let { now -> Playing(now?.track) { playback.position(now) } } },
    ) }
}

@Composable
private fun SearchRoute(playback: PlaybackViewModel, onNavigate: (Destination) -> Unit) {
    val viewModel = koinViewModel<SearchViewModel>()
    val results by viewModel.results.collectAsStateWithLifecycle()
    val shown by viewModel.shown.collectAsStateWithLifecycle()
    val recent by viewModel.recent.collectAsStateWithLifecycle()
    val source by viewModel.source.collectAsStateWithLifecycle()
    val searches = koinInject<SearchRequests>()
    val voice = rememberVoiceInput(prompt = stringResource(R.string.search_voice_prompt), field = viewModel.query, onHeard = viewModel::searchFor)
    SearchScreen(
        query = viewModel.query,
        results = results,
        shown = shown,
        recent = recent,
        source = source,
        baseUrl = rememberBaseUrl(),
        voice = voice,
        request = searches.pending.askedOf(activityResumed()),
        onRequestTaken = { searches.pending = null },
        onItem = { item ->
            viewModel.resultOpened()
            openOrPlay(item, playback, onNavigate)
        },
        onSearchFor = viewModel::searchFor,
        onSource = viewModel::showSource,
        onClearRecent = viewModel::clearRecent,
        onSearchNow = viewModel::searchNow,
        onRetry = viewModel::retry,
    )
}

@Composable
private fun SettingsRoute(accounts: AccountsViewModel, onNavigate: (Destination) -> Unit, startAt: Setting?, onStarted: () -> Unit, newRelease: NewReleaseViewModel, onNewRelease: () -> Unit, openInstalledPage: (() -> Unit)?, openHomeRows: () -> Unit) {
    LaunchedEffect(Unit) {
        onStarted()
        newRelease.forgetCheck()
    }
    val viewModel = koinViewModel<SettingsViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val displayName by viewModel.displayName.collectAsStateWithLifecycle()
    val storedAccounts by accounts.ui.collectAsStateWithLifecycle()
    val signingOut by viewModel.signingOut.collectAsStateWithLifecycle()
    val addressCheck by viewModel.addressCheck.collectAsStateWithLifecycle()
    LocalNetworkNeed(addressCheck == SettingsViewModel.AddressCheck.Failed(ChangeAddressError.LOCAL_NETWORK))
    val servers by viewModel.servers.collectAsStateWithLifecycle()
    val speakerName by viewModel.speakerName.collectAsStateWithLifecycle()
    val speakerNameFixed by viewModel.speakerNameFixed.collectAsStateWithLifecycle()
    val renameFailure by viewModel.renameFailure.collectAsStateWithLifecycle()
    val speakerStatus by koinInject<LocalSpeaker>().status.collectAsStateWithLifecycle()
    val colorSource by viewModel.colorSource.collectAsStateWithLifecycle()
    val homeLook by viewModel.homeLook.collectAsStateWithLifecycle()
    val nowPlayingLook by viewModel.nowPlayingLook.collectAsStateWithLifecycle()
    val lyricsLook by viewModel.lyricsLook.collectAsStateWithLifecycle()
    val libraryLook by viewModel.libraryLook.collectAsStateWithLifecycle()
    val openOnPlay by viewModel.openNowPlayingOnPlay.collectAsStateWithLifecycle()
    val whenIdle by viewModel.showNowPlayingWhenIdle.collectAsStateWithLifecycle()
    val volumeInPlayer by viewModel.showVolumeInPlayer.collectAsStateWithLifecycle()
    val television = LocalWindowLayout.current.television
    val touches = koinInject<TouchRecord>()
    val recordTouches by touches.on.collectAsStateWithLifecycle()
    val controlsForOthers by viewModel.controlsForOtherSpeakers.collectAsStateWithLifecycle()
    val controlsStay by viewModel.controlsStay.collectAsStateWithLifecycle()
    val showLyrics by viewModel.showLyrics.collectAsStateWithLifecycle()
    val reduceEffects by viewModel.reduceEffects.collectAsStateWithLifecycle()
    val useAsSpeaker by viewModel.useAsSpeaker.collectAsStateWithLifecycle()
    val matchOutput by viewModel.matchOutput.collectAsStateWithLifecycle()
    val highSampleRates by viewModel.highSampleRates.collectAsStateWithLifecycle()
    val streamFormat by viewModel.streamFormat.collectAsStateWithLifecycle()
    val prefer24Bit by viewModel.prefer24Bit.collectAsStateWithLifecycle()
    val speakerDelayMs by viewModel.speakerDelayMs.collectAsStateWithLifecycle()
    val autoSignIn by viewModel.autoSignIn.collectAsStateWithLifecycle()
    val clientCertificate by viewModel.clientCertificate.collectAsStateWithLifecycle()
    val certificateWanted by viewModel.certificateWanted.collectAsStateWithLifecycle()
    val chooser = rememberCertificateChooser()
    val checkForReleases by viewModel.checkForReleases.collectAsStateWithLifecycle()
    val checkNote by newRelease.checkNote.collectAsStateWithLifecycle()
    val found by rememberUpdatedState(onNewRelease)
    val openInstalled by rememberUpdatedState(openInstalledPage)
    val actions = remember(viewModel, chooser) {
        SettingsActions(
            signOut = viewModel::signOut,
            removeAccount = accounts::remove,
            changeAddress = viewModel::changeAddress,
            forgetAddressFailure = viewModel::forgetAddressFailure,
            findServers = viewModel::findServers,
            rename = viewModel::rename,
            setColorSource = viewModel::setColorSource,
            setHomeLook = viewModel::setHomeLook,
            setNowPlayingLook = viewModel::setNowPlayingLook,
            setLyricsLook = viewModel::setLyricsLook,
            setLibraryLook = viewModel::setLibraryLook,
            setOpenNowPlayingOnPlay = viewModel::setOpenNowPlayingOnPlay,
            setShowNowPlayingWhenIdle = viewModel::setShowNowPlayingWhenIdle,
            setShowVolumeInPlayer = viewModel::setShowVolumeInPlayer,
            setControlsForOtherSpeakers = viewModel::setControlsForOtherSpeakers,
            setControlsStay = viewModel::setControlsStay,
            setShowLyrics = viewModel::setShowLyrics,
            setReduceEffects = viewModel::setReduceEffects,
            setUseAsSpeaker = viewModel::setUseAsSpeaker,
            setMatchOutput = viewModel::setMatchOutput,
            setHighSampleRates = viewModel::setHighSampleRates,
            setStreamFormat = viewModel::setStreamFormat,
            setPrefer24Bit = viewModel::setPrefer24Bit,
            stepSpeakerDelay = viewModel::stepSpeakerDelay,
            switchAccount = { onNavigate(Destination.Accounts) },
            setAutoSignIn = viewModel::setAutoSignIn,
            openLicences = { onNavigate(Destination.Licences) },
            openDiagnostics = { onNavigate(Destination.Diagnostics) },
            reportProblem = { onNavigate(Destination.ReportProblem) },
            openHomeRows = openHomeRows,
            openReleaseNotes = openInstalled?.let { { openInstalled?.invoke() } },
            setCheckForReleases = viewModel::setCheckForReleases,
            checkNow = { newRelease.checkNow { found() } },
            setRecordTouches = touches::set,
            removeCertificate = viewModel::removeCertificate,
            chooseCertificate = chooser?.let { { it.choose(viewModel.certificateFor, viewModel::certificateChosen) } },
        )
    }
    SettingsScreen(
        values = SettingsValues(
            session = state,
            displayName = displayName,
            accounts = storedAccounts,
            signingOut = signingOut,
            addressCheck = addressCheck,
            servers = servers,
            speakerName = speakerName,
            speakerCannotConnect = speakerStatus == LocalSpeakerStatus.Unavailable(R.string.speaker_cannot_connect),
            colorSource = colorSource,
            homeLook = homeLook,
            nowPlayingLook = nowPlayingLook,
            lyricsLook = lyricsLook,
            libraryLook = libraryLook,
            openNowPlayingOnPlay = openOnPlay,
            showNowPlayingWhenIdle = whenIdle,
            showVolumeInPlayer = volumeInPlayer,
            controlsStay = controlsStay,
            showLyrics = showLyrics,
            reduceEffects = reduceEffects,
            useAsSpeaker = useAsSpeaker,
            matchOutput = matchOutput,
            highSampleRates = highSampleRates.takeIf { canSetMixer(Build.VERSION.SDK_INT) },
            streamFormat = streamFormat,
            prefer24Bit = prefer24Bit,
            canPlay24Bit = canPlay24Bit(Build.VERSION.SDK_INT),
            speakerDelayMs = speakerDelayMs,
            autoSignIn = autoSignIn,
            appVersion = thisBuild.identity,
            speakerNameFixed = speakerNameFixed,
            renameFailure = renameFailure,
            clientCertificate = clientCertificate,
            certificateWanted = certificateWanted,
            releases = ReleaseChecks(daily = checkForReleases, note = checkNote).takeIf { newRelease.offered },
            controlsForOtherSpeakers = controlsForOthers.takeUnless { television },
            recordTouches = recordTouches.takeUnless { television },
        ),
        actions = actions,
        startAt = startAt,
    )
}

@Composable
private fun NowPlayingRoute(
    playback: PlaybackViewModel,
    lyricsModel: LyricsViewModel,
    audio: AudioPathViewModel,
    panelOpen: Boolean,
    atVolume: Boolean,
    onOpenQueue: (List<FocusRequester>) -> Unit,
    onOpenSpeakers: (List<FocusRequester>) -> Unit,
    onOpenAudioPath: (List<FocusRequester>) -> Unit,
    onOpenParty: (List<FocusRequester>) -> Unit,
    onNavigate: (Destination) -> Unit,
    onBack: () -> Unit,
) {
    val playing by audio.playing.collectAsStateWithLifecycle()
    val nowPlaying = playing?.track
    val noSpeaker by playback.noSpeakerMessage.collectAsStateWithLifecycle()
    val frame = LocalFrame.current
    val sleepTimer by playback.sleepTimer.collectAsStateWithLifecycle()
    val canStopAtEnd by playback.canStopAtEnd.collectAsStateWithLifecycle()
    val preferences = koinInject<Preferences>()
    val volumeKeys = koinInject<VolumeKeys>()
    val latestLyrics by lyricsModel.lyrics.collectAsStateWithLifecycle()
    val lyrics = latestLyrics.of(nowPlaying)
    val showLyrics by preferences.showLyrics.collectAsStateWithLifecycle()
    val actions = remember(playback) {
        NowPlayingActions(
            playPause = { playback.act { playPause() } },
            next = { playback.act { next() } },
            previous = { playback.act { previous() } },
            skip = { seconds -> playback.act { skip(seconds) } },
            seek = { seconds -> playback.act { seek(seconds) } },
            toggleShuffle = { playback.act { toggleShuffle() } },
            cycleRepeat = { playback.act { cycleRepeat() } },
            setSpeed = { speed -> playback.act { setSpeed(speed) } },
            stop = { playback.nowPlaying.value?.let { playback.stop(it.speakerId) } },
            setSleepTimer = { timer -> playback.act { setSleepTimer(timer) } },
            openPage = { openOrPlay(it, playback, onNavigate) },
            toggleLike = playback::togglePlayingLike,
            playlists = playback.playlists,
            browse = { onNavigate(Destination.Home) },
            moveVolume = { target, by -> playback.act { moveVolume(target, by) } },
            toggleMuted = { target -> playback.act { toggleMuted(target) } },
            volumeInLine = { volumeKeys.inLine.value = it },
        )
    }
    val like by playback.playingLike.collectAsStateWithLifecycle()
    like?.item?.let { RefreshLike(it, playback::refreshLike) }
    val position = remember(playback, playing?.now) { playing?.now.let { now -> { playback.position(now) } } }
    val partyOffered by koinViewModel<PartyViewModel>().offered.collectAsStateWithLifecycle()
    val look by preferences.nowPlayingLook.collectAsStateWithLifecycle()
    val toggleLyrics = remember(preferences) { { preferences.setShowLyrics(!preferences.showLyrics.value) } }
    val lyricsShift by lyricsModel.shiftMs.collectAsStateWithLifecycle()
    val lyricsLook by preferences.lyricsLook.collectAsStateWithLifecycle()
    val lyricsShown = remember(lyrics.lyrics, lyrics.present, showLyrics, lyricsShift, lyricsLook) {
        LyricsShown(lyrics.lyrics, present = lyrics.present, on = showLyrics, toggle = toggleLyrics, shiftMs = lyricsShift, stepShift = lyricsModel::stepShift, resetShift = lyricsModel::resetShift, look = lyricsLook)
    }
    val volumeTarget by volumeKeys.target.collectAsStateWithLifecycle()
    val showVolume by preferences.showVolumeInPlayer.collectAsStateWithLifecycle()
    RestingControls(
        rest = koinInject(),
        playing = nowPlaying?.showsPlaying == true,
        panelOpen = panelOpen,
        onKey = { actions.act(it, nowPlaying) },
    ) { LookPicker(
        look = look,
        hasTrack = nowPlaying?.hasTrack == true,
        panelOpen = panelOpen,
        onChoose = preferences::setNowPlayingLook,
        onLeave = onBack,
    ) { shown ->
        WithLyrics(
            look = shown.look,
            state = nowPlaying,
            lyrics = lyricsShown,
            position = position,
            actions = actions,
            panelOpen = panelOpen,
        ) { lyricsOpen ->
            DisposableEffect(frame, lyricsOpen) {
                frame.lyricsOpen = lyricsOpen
                onDispose { frame.lyricsOpen = false }
            }
            NowPlayingScreen(
                look = shown.look,
                state = nowPlaying,
                quality = playing?.quality,
                noSpeaker = noSpeaker,
                position = position,
                lyrics = lyricsShown,
                sleepTimer = sleepTimer,
                canStopAtEnd = canStopAtEnd,
                like = like,
                volume = volumeTarget.takeIf { showVolume },
                atVolume = atVolume,
                actions = actions,
                covered = panelOpen || shown.picking || lyricsOpen,
                onOpenQueue = onOpenQueue,
                onOpenSpeakers = onOpenSpeakers,
                onOpenAudioPath = onOpenAudioPath,
                partyOffered = partyOffered,
                onOpenParty = onOpenParty,
                onHold = shown.onHold,
            )
        }
    } }
}

@Composable
private fun AudioPathPanelRoute(
    visible: Boolean,
    audio: AudioPathViewModel,
    playback: PlaybackViewModel,
    message: PlaybackMessage?,
    onOpenSetting: (Setting) -> Unit,
    onClose: () -> Unit,
) {
    val playing by audio.playing.collectAsStateWithLifecycle()
    val fixes by audio.fixes.collectAsStateWithLifecycle()
    AudioPathPanel(
        visible = visible,
        playing = playing,
        fixes = fixes,
        message = message,
        onFix = { fix ->
            when (fix) {
                is PathFix.Server -> playback.fix(fix)
                PathFix.MatchOutput -> onOpenSetting(Setting.MatchOutput)
                PathFix.HighSampleRates -> onOpenSetting(Setting.HighSampleRates)
                PathFix.StreamFormat -> onOpenSetting(Setting.StreamFormat)
            }
        },
        onClose = onClose,
    )
}

@Composable
private fun QueuePanelRoute(
    visible: Boolean,
    playback: PlaybackViewModel,
    message: PlaybackMessage?,
    onNavigate: (Destination) -> Unit,
    onClose: () -> Unit,
) {
    val queue by playback.queueList.collectAsStateWithLifecycle()
    val nowPlaying by playback.nowPlaying.collectAsStateWithLifecycle()
    val partyOn by koinViewModel<PartyViewModel>().offered.collectAsStateWithLifecycle()
    val actions = remember(playback) {
        QueueActions(
            watch = playback::watchQueue,
            loadMore = playback::loadMoreQueue,
            retry = playback::retryQueue,
            play = { id -> playback.act { play(id) } },
            playNext = { id -> playback.act { playNext(id) } },
            move = { id, shift -> playback.act { move(id, shift) } },
            moveToEnd = { id -> playback.act { moveToEnd(id) } },
            remove = { id -> playback.act { remove(id) } },
            save = playback::saveQueue,
            clear = { playback.act { clearQueue() } },
            toggleAutoplay = { playback.act { toggleAutoplay() } },
            openPage = { openPage(it, onNavigate) },
        )
    }
    QueuePanel(
        visible = visible,
        queue = queue,
        partyOn = partyOn,
        endlessMix = nowPlaying?.ordersItself == true,
        playingFrom = nowPlaying?.playingFrom,
        baseUrl = nowPlaying?.baseUrl.orEmpty(),
        message = message,
        actions = actions,
        onClose = onClose,
    )
}

@Composable
private fun SpeakersPanelRoute(visible: Boolean, atParty: Boolean, playback: PlaybackViewModel, message: PlaybackMessage?, openTag: ((TagSubject) -> Unit)?, atVolume: Boolean, onClose: () -> Unit, onLevelShown: (Boolean) -> Unit) {
    val speakers by playback.speakers.collectAsStateWithLifecycle()
    val loaded by playback.speakersLoaded.collectAsStateWithLifecycle()
    val group by playback.speakerGroup.collectAsStateWithLifecycle()
    val settingsOffer by playback.speakerSettingsOffer.collectAsStateWithLifecycle()
    val openSettings by playback.openSpeakerSettings.collectAsStateWithLifecycle()
    val party = koinViewModel<PartyViewModel>()
    val partyOffered by party.offered.collectAsStateWithLifecycle()
    var partyOpen by remember { mutableStateOf(false) }
    /* Opened at the party, Back leaves the panel: the speakers were never shown. */
    val openedAtParty by rememberUpdatedState(atParty)
    val close by rememberUpdatedState(onClose)
    LaunchedEffect(visible, atParty) { if (visible) partyOpen = atParty }
    val actions = remember(playback, openTag != null) {
        SpeakerActions(
            select = playback::select,
            changeVolume = { id, delta -> playback.act { changeVolume(id, delta) } },
            stepGroupVolume = { up -> playback.act { stepGroupVolume(up) } },
            toggleMuted = { id -> playback.act { toggleMuted(id) } },
            toggleGroup = { leaderId, choice -> playback.act { toggleGroup(leaderId, choice) } },
            moveQueueTo = { id -> playback.act { moveQueueTo(id) } },
            retryThisTv = playback::retryThisTv,
            playPause = { id -> playback.act { playPauseSpeaker(id) } },
            stop = playback::stop,
            openSettings = playback::openSpeakerSettings,
            closeSettings = playback::closeSpeakerSettings,
            rename = playback::renameSpeaker,
            setChannels = playback::setOutputChannels,
            setNormalization = playback::setNormalization,
            setCrossfade = playback::setCrossfade,
            stepCrossfadeLength = playback::stepCrossfadeLength,
            showParty = { if (!it && openedAtParty) close() else partyOpen = it },
            writeTag = openTag?.let { open -> { open(TagSubject(it.name, speakerId = it.playerId)) } },
        )
    }
    SpeakersPanel(
        visible = visible,
        loaded = loaded,
        speakers = speakers.rows,
        thisTv = speakers.thisTv,
        group = group,
        settingsOffer = settingsOffer,
        openSettings = openSettings,
        partyOffered = partyOffered,
        party = if (partyOpen && partyOffered) party.code.collectAsStateWithLifecycle().value else null,
        message = message,
        actions = actions,
        atVolume = atVolume,
        onClose = onClose,
        onLevelShown = onLevelShown,
    )
}

@Composable
private fun HomeRowsPanelRoute(viewModel: HomeRowsViewModel, visible: Boolean, rename: String?, message: PlaybackMessage?, onClose: () -> Unit) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val say by rememberUpdatedState(LocalSays.current)
    LaunchedEffect(viewModel) { viewModel.notSaved.collect { say(PlaybackMessage(R.string.home_rows_not_saved, MessageTone.Error)) } }
    val actions = remember(viewModel) { HomeRowsActions(viewModel::read, viewModel::show, viewModel::reorder, viewModel::rename, viewModel::reset) }
    HomeRowsPanel(visible, ui, message, actions, onClose, rename)
}

@Composable
private fun TagPanelRoute(visible: Boolean, subject: TagSubject?, playback: PlaybackViewModel, message: PlaybackMessage?, onClose: () -> Unit) {
    val speakers by playback.speakers.collectAsStateWithLifecycle()
    TagPanel(visible = visible, subject = subject, speakers = speakers.rows.map { it.player }, message = message, onClose = onClose)
}
