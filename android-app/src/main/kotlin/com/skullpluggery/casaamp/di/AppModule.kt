package com.skullpluggery.casaamp.di

import android.content.Context
import android.os.Build
import android.os.SystemClock
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.SavedStateHandle
import com.russhwolf.settings.Settings
import com.russhwolf.settings.SharedPreferencesSettings
import com.skullpluggery.casaamp.BuildConfig
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.api.KtorSocketFactory
import com.skullpluggery.casaamp.car.CarConnected
import com.skullpluggery.casaamp.car.CarIds
import com.skullpluggery.casaamp.core.api.MaClient
import com.skullpluggery.casaamp.core.api.MaSocketFactory
import com.skullpluggery.casaamp.core.api.ServerClock
import com.skullpluggery.casaamp.core.audio.PathFixes
import com.skullpluggery.casaamp.core.audio.PlayingAudio
import com.skullpluggery.casaamp.core.audio.matchesOutput
import com.skullpluggery.casaamp.core.car.CarCatalog
import com.skullpluggery.casaamp.core.car.CarLyrics
import com.skullpluggery.casaamp.core.car.CarPlayback
import com.skullpluggery.casaamp.core.diagnostics.Aliases
import com.skullpluggery.casaamp.core.diagnostics.DiagnosticsWatch
import com.skullpluggery.casaamp.core.diagnostics.LogRing
import com.skullpluggery.casaamp.core.library.HomeRow
import com.skullpluggery.casaamp.core.library.ItemQualities
import com.skullpluggery.casaamp.core.library.HomeRows
import com.skullpluggery.casaamp.core.library.LibraryMembers
import com.skullpluggery.casaamp.core.library.LibraryRepository
import com.skullpluggery.casaamp.core.library.Likes
import com.skullpluggery.casaamp.core.library.ListenedLog
import com.skullpluggery.casaamp.core.library.PlayingLikes
import com.skullpluggery.casaamp.core.lyrics.Lyrics
import com.skullpluggery.casaamp.core.lyrics.LyricsRepository
import com.skullpluggery.casaamp.core.network.LocalNetworkPermission
import com.skullpluggery.casaamp.core.network.LocalNetworkSockets
import com.skullpluggery.casaamp.core.party.PartyRepository
import com.skullpluggery.casaamp.core.playback.ControlsRest
import com.skullpluggery.casaamp.core.playback.Glances
import com.skullpluggery.casaamp.core.playback.OtherSpeaker
import com.skullpluggery.casaamp.core.playback.SelectedSpeaker
import com.skullpluggery.casaamp.core.playback.VolumeHint
import com.skullpluggery.casaamp.core.playback.VolumeKeys
import com.skullpluggery.casaamp.core.playback.otherSpeakerOf
import com.skullpluggery.casaamp.core.players.PlayersRepository
import com.skullpluggery.casaamp.core.players.SpeakerSettings
import com.skullpluggery.casaamp.core.prefs.Preferences
import com.skullpluggery.casaamp.core.providers.ProvidersRepository
import com.skullpluggery.casaamp.core.queues.QueuesRepository
import com.skullpluggery.casaamp.core.server.ServerSource
import com.skullpluggery.casaamp.core.server.confirmServer
import com.skullpluggery.casaamp.core.server.discoveryHttpClient
import com.skullpluggery.casaamp.core.server.serverInfo
import com.skullpluggery.casaamp.core.session.AppReturnLink
import com.skullpluggery.casaamp.core.session.BrowserSignIn
import com.skullpluggery.casaamp.core.session.Handover
import com.skullpluggery.casaamp.core.session.MaSession
import com.skullpluggery.casaamp.core.session.SignInCalls
import com.skullpluggery.casaamp.core.session.SessionState
import com.skullpluggery.casaamp.core.session.SessionStore
import com.skullpluggery.casaamp.core.session.SettingsSessionStore
import com.skullpluggery.casaamp.core.session.baseUrl
import com.skullpluggery.casaamp.core.session.newConnections
import com.skullpluggery.casaamp.core.statistics.StatisticsRepository
import com.skullpluggery.casaamp.core.tags.TagTaps
import com.skullpluggery.casaamp.core.tls.ServerTls
import com.skullpluggery.casaamp.core.update.AppReleases
import com.skullpluggery.casaamp.core.update.ReleaseSite
import com.skullpluggery.casaamp.core.update.releases
import com.skullpluggery.casaamp.diagnostics.CrashFile
import com.skullpluggery.casaamp.diagnostics.ReportSource
import com.skullpluggery.casaamp.diagnostics.TouchRecord
import com.skullpluggery.casaamp.discovery.ServerDiscovery
import com.skullpluggery.casaamp.network.DefaultNetwork
import com.skullpluggery.casaamp.network.isOnSameNetwork
import com.skullpluggery.casaamp.network.localNetworkAccess
import com.skullpluggery.casaamp.playback.GainVolumeControl
import com.skullpluggery.casaamp.playback.LocalSpeaker
import com.skullpluggery.casaamp.playback.OutputDetector
import com.skullpluggery.casaamp.playback.OwnPlayback
import com.skullpluggery.casaamp.playback.PlaybackService
import com.skullpluggery.casaamp.playback.PresenceDriver
import com.skullpluggery.casaamp.playback.OutputWatch
import com.skullpluggery.casaamp.playback.QualityProbe
import com.skullpluggery.casaamp.playback.TrackMixer
import com.skullpluggery.casaamp.playback.mixerControl
import com.skullpluggery.casaamp.playback.outputDetector
import com.skullpluggery.casaamp.playback.playbackLog
import com.skullpluggery.casaamp.playback.playsHere
import com.skullpluggery.casaamp.playback.saveSpeakerName
import com.skullpluggery.casaamp.playback.sendspinPlayerFactory
import com.skullpluggery.casaamp.playback.speakerName
import com.skullpluggery.casaamp.playback.systemVolume
import com.skullpluggery.casaamp.signin.AndroidClientKeys
import com.skullpluggery.casaamp.signin.DeviceSignIn
import com.skullpluggery.casaamp.signin.DeviceSignInServer
import com.skullpluggery.casaamp.signin.DeviceSignInTexts
import com.skullpluggery.casaamp.signin.LoopbackDoor
import com.skullpluggery.casaamp.signin.afterReturnPage
import com.skullpluggery.casaamp.signin.browserCanKeepNothing
import com.skullpluggery.casaamp.signin.hasBrowser
import com.skullpluggery.casaamp.signin.lanAddress
import com.skullpluggery.casaamp.signin.waitForBrowser
import com.skullpluggery.casaamp.ui.common.AccountsViewModel
import com.skullpluggery.casaamp.ui.common.AudioPathViewModel
import com.skullpluggery.casaamp.ui.common.BrowseViewModel
import com.skullpluggery.casaamp.ui.common.ConnectViewModel
import com.skullpluggery.casaamp.ui.common.DiagnosticsViewModel
import com.skullpluggery.casaamp.ui.common.HeroViewModel
import com.skullpluggery.casaamp.ui.common.HomeRowsViewModel
import com.skullpluggery.casaamp.ui.common.HomeViewModel
import com.skullpluggery.casaamp.ui.common.ItemViewModel
import com.skullpluggery.casaamp.ui.common.LibraryViewModel
import com.skullpluggery.casaamp.ui.common.LyricsViewModel
import com.skullpluggery.casaamp.ui.common.NewReleaseViewModel
import com.skullpluggery.casaamp.ui.common.PartyViewModel
import com.skullpluggery.casaamp.ui.common.PlaybackViewModel
import com.skullpluggery.casaamp.ui.common.RowViewModel
import com.skullpluggery.casaamp.ui.common.SearchViewModel
import com.skullpluggery.casaamp.ui.common.SettingsViewModel
import com.skullpluggery.casaamp.ui.common.StatsViewModel
import com.skullpluggery.casaamp.ui.common.isTelevision
import com.skullpluggery.casaamp.ui.tv.nav.Destination
import com.skullpluggery.casaamp.ui.tv.nav.PageRequests
import com.skullpluggery.casaamp.ui.tv.search.SearchRequests
import com.skullpluggery.casaamp.update.isOnline
import com.skullpluggery.casaamp.widget.PlaybackWidgets
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.websocket.WebSockets
import io.music_assistant.sendspin.android.AndroidDecoderFactory
import java.util.TimeZone
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.koin.android.ext.koin.androidContext
import org.koin.core.module.dsl.viewModel
import org.koin.core.module.dsl.viewModelOf
import org.koin.core.qualifier.named
import org.koin.dsl.module

private val sendspinHttp = named("sendspin")
private val discoveryHttp = named("discovery")
private val releasesHttp = named("releases")
val speakerSettings = named("speaker")
val serviceInForeground = named("serviceInForeground")

private val presenceLog = playbackLog("Presence")
private val lyricsLog = playbackLog("Lyrics")
private val updateLog = playbackLog("Update")

private val Lyrics?.kind: String
    get() = when (this) {
        null -> "could not be asked for"
        is Lyrics.Synced -> "synced, ${lines.size} lines"
        is Lyrics.Plain -> "plain text"
        Lyrics.None -> "none"
    }

/* The name Music Assistant lists this device's sign-in under, typed here or on another device. */
private val SESSION_DEVICE_NAME = "CasaAmp on ${Build.MODEL}"

private fun deviceSignInTexts(context: Context, serverBaseUrl: String) = DeviceSignInTexts(
    language = context.resources.configuration.locales[0].toLanguageTag(),
    title = context.getString(R.string.other_device_page_title),
    intro = context.getString(R.string.other_device_page_intro),
    username = context.getString(R.string.connect_username),
    password = context.getString(R.string.connect_password),
    signIn = context.getString(R.string.connect_sign_in),
    signingIn = context.getString(R.string.connect_signing_in),
    done = context.getString(R.string.other_device_page_done),
    credentials = context.getString(R.string.error_wrong_credentials),
    unreachable = context.getString(R.string.other_device_page_unreachable, serverBaseUrl),
    expired = context.getString(R.string.other_device_page_expired),
    setup = context.getString(R.string.other_device_page_setup),
    failed = context.getString(R.string.error_sign_in_failed),
    orphaned = context.getString(R.string.other_device_page_orphaned),
    with = { context.getString(R.string.sign_in_with, it) },
    back = context.getString(R.string.other_device_page_back),
    backToApp = context.getString(R.string.other_device_page_back_to_app),
    privateTab = context.getString(R.string.other_device_page_private_tab),
    code = context.getString(R.string.other_device_page_code),
    toCode = context.getString(R.string.connect_continue),
    wrongCode = context.getString(R.string.other_device_page_wrong_code),
)

/* A device set to a bare offset names its zone "GMT+08:00", which the server refuses. */
private fun zoneName(): String = TimeZone.getDefault().id.takeIf { it in TimeZone.getAvailableIDs() } ?: "UTC"

private fun otherSpeaker(television: Boolean, preferences: Preferences, selected: SelectedSpeaker, local: LocalSpeaker, asked: Flow<Boolean>): Flow<OtherSpeaker> =
    combine(
        preferences.controlsForOtherSpeakers,
        combine(playsHere(selected.ownNowPlaying, local.isPlaying), asked, Boolean::or),
        selected.selectedPlaysHere,
        selected.live,
        selected.nowPlaying,
    ) { switchedOn, neededHere, selectedPlaysHere, live, now -> otherSpeakerOf(television, switchedOn, neededHere, selectedPlaysHere, live, now) }

val appModule = module {
    single { CoroutineScope(SupervisorJob() + Dispatchers.Default) }
    single {
        val tls = get<ServerTls>()
        val localNetwork = get<LocalNetworkSockets>()
        HttpClient(OkHttp) {
            // The ping is what notices a silent network drop, such as the TV sleeping; OkHttp ignores the plugin's ping setting.
            engine { config { localNetwork.installOn(tls.installOn(this)).pingInterval(15, TimeUnit.SECONDS) } }
            install(WebSockets)
        }
    }
    single { LogRing(now = System::currentTimeMillis) }
    single<MaSocketFactory> { KtorSocketFactory(get()) }
    single { Aliases() }
    single { DiagnosticsWatch(get(), get(), System::currentTimeMillis) }
    single { CrashFile(androidContext().filesDir.resolve("last_crash.json")) }
    single {
        val scope = get<CoroutineScope>()
        val network = get<DefaultNetwork>()
        MaClient(get(), scope, watcher = get<DiagnosticsWatch>()).also { client ->
            scope.launch { network.usable.filterNotNull().collect { client.retryNow() } }
        }
    }
    single<SessionStore> {
        SettingsSessionStore(SharedPreferencesSettings(androidContext().getSharedPreferences("session", Context.MODE_PRIVATE)))
    }
    single { MaSession(get(), get(), deviceName = SESSION_DEVICE_NAME, scope = get(), now = System::currentTimeMillis, watcher = get<DiagnosticsWatch>()) }
    single { ServerClock(get(), get(), get()) { SystemClock.elapsedRealtime() / 1000.0 } }
    single { PlayersRepository(get(), get(), get()) }
    single { QueuesRepository(get(), get(), get(), get()) }
    single { PathFixes(get(), get(), get(), get(), get()) }
    single { SpeakerSettings(get(), get(), get<PathFixes>().scopes, get(), get()) }
    single { LibraryRepository(get()) }
    single { Likes(get(), get(), get()) }
    single { ListenedLog(get(), get(), get()) }
    single { HomeRows(get(), account = { get<MaSession>().accountId }) }
    single { LibraryMembers(get(), get(), get()) }
    single { PlayingLikes(get(), get(), get<SelectedSpeaker>().nowPlaying, get()) }
    single { SearchRequests() }
    single { StatisticsRepository(get(), get(), timeZone = ::zoneName) }
    single { ProvidersRepository(get(), get(), get()) }
    single { PartyRepository(get(), get(), get<ProvidersRepository>().names, get<PlayersRepository>().players, get()) }
    single {
        val selected = get<SelectedSpeaker>()
        PlayingAudio(selected.playingNow, selected.isOwnSelected, get<LocalSpeaker>().stage, get<ProvidersRepository>().names, get<PlayersRepository>().players, get())
    }
    single {
        ItemQualities(get(), get(), get<ProvidersRepository>().names, get<PlayingAudio>().now, get<SelectedSpeaker>().queueList.mapNotNull { it?.items }, get())
    }
    single { LyricsRepository(get(), baseUrl = { get<MaSession>().state.value.baseUrl }) }
    single { Preferences(SharedPreferencesSettings(androidContext().getSharedPreferences("preferences", Context.MODE_PRIVATE))) }
    single {
        SelectedSpeaker(
            players = get(),
            queues = get(),
            clock = get(),
            session = get(),
            settings = SharedPreferencesSettings(androidContext().getSharedPreferences("player", Context.MODE_PRIVATE)),
            devicePreferences = get(),
            scope = get(),
        )
    }
    // The audio link has its own liveness check; an engine ping drops it while a stream-start burst delays the pong.
    single(sendspinHttp) {
        val tls = get<ServerTls>()
        val localNetwork = get<LocalNetworkSockets>()
        HttpClient(OkHttp) { engine { config { localNetwork.installOn(tls.installOn(this)) } } }
    }
    single<Settings>(speakerSettings) { SharedPreferencesSettings(androidContext().getSharedPreferences("speaker", Context.MODE_PRIVATE)) }
    single { GainVolumeControl(get(speakerSettings)) }
    single { QualityProbe(AndroidDecoderFactory()) }
    single { OutputWatch(get()) }
    single { TrackMixer(mixerControl(androidContext()), get<Preferences>().highSampleRates, get()) }
    single { outputDetector(androidContext(), get(), get(), get<Preferences>().highSampleRates) }
    single { DefaultNetwork(androidContext(), get()) }
    single {
        val context = androidContext()
        val session = get<MaSession>()
        val selected = get<SelectedSpeaker>()
        val players = get<PlayersRepository>()
        val volume = get<GainVolumeControl>()
        val probe = get<QualityProbe>()
        val detector = get<OutputDetector>()
        val preferences = get<Preferences>()
        val silent = MutableStateFlow(false)
        LocalSpeaker(
            session = session.state,
            token = session::accessToken,
            listedIds = selected.speakers.map { listed -> listed.map { it.playerId } },
            setOwnPlayerId = selected::setOwnPlayerId,
            refreshPlayers = players::refresh,
            pauseOwn = selected::pauseOwn,
            stopOwn = selected::stopOwn,
            resumeOwn = selected::resumeOwn,
            volume = volume,
            probe = probe,
            output = detector.output,
            routedOutput = detector.routed,
            systemVolume = systemVolume(context, detector.output),
            matchOutput = preferences.matchOutput,
            highSampleRates = preferences.highSampleRates,
            takesHighRates = get<TrackMixer>()::takesHighRates,
            streamFormat = preferences.streamFormat,
            prefer24Bit = preferences.prefer24Bit,
            metered = get<DefaultNetwork>().metered,
            delayMs = preferences.speakerDelayMs,
            ownState = selected.ownNowPlaying
                .map { it?.let { now -> OwnPlayback(now.trackRef?.toString() ?: now.title, now.isPlaying, now.isStarting) } }
                .stateIn(get(), SharingStarted.Eagerly, null),
            now = SystemClock::elapsedRealtime,
            name = { speakerName(context, get(speakerSettings)) },
            saveName = { saveSpeakerName(get(speakerSettings), it) },
            sdkInt = Build.VERSION.SDK_INT,
            silent = silent,
            scope = get(),
            playerFactory = sendspinPlayerFactory(context, get(), get(sendspinHttp), get<DefaultNetwork>().online, volume, probe, get(), selected.ownGrouped, selected.ownAlone, selected.playsAskedHere, silent, get()) {
                matchesOutput(detector.routed.value, preferences.matchOutput.value, preferences.streamFormat.value)
            },
        )
    }
    single(serviceInForeground) { MutableStateFlow(false) }
    single {
        val scope = get<CoroutineScope>()
        val selected = get<SelectedSpeaker>()
        val asked = combine(get<CarConnected>().connected, get<CarPlayback>().asked, Boolean::or).stateIn(scope, SharingStarted.Eagerly, false)
        PresenceDriver(
            foreground = ProcessLifecycleOwner.get().lifecycle.currentStateFlow
                .map { it.isAtLeast(Lifecycle.State.STARTED) }
                .stateIn(scope, SharingStarted.Eagerly, false),
            playing = get<LocalSpeaker>().isPlaying,
            asked = asked,
            signedIn = get<MaSession>().state.map { it !is SessionState.SignedOut }.stateIn(scope, SharingStarted.Eagerly, false),
            useAsSpeaker = get<Preferences>().useAsSpeaker,
            other = otherSpeaker(isTelevision(androidContext()), get(), selected, get<LocalSpeaker>(), asked).stateIn(scope, SharingStarted.Eagerly, OtherSpeaker.NONE),
            serviceInForeground = get<MutableStateFlow<Boolean>>(serviceInForeground),
            now = SystemClock::elapsedRealtime,
            scope = scope,
            startService = { PlaybackService.start(androidContext()) },
            pauseUnprotected = {
                scope.launch {
                    try {
                        selected.stopOwn()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        presenceLog.w { "stop failed: ${e::class.simpleName}" }
                    }
                }
            },
        )
    }
    single { Glances(get(), get(), verify = { get<MaClient>().verify() }, scope = get()) }
    single { PlaybackWidgets(androidContext(), get<Glances>().current, get()) }
    single { PageRequests() }
    single { ControlsRest(get<Preferences>().controlsStay) }
    single { ServerDiscovery(androidContext()) }
    single<ServerSource> { get<ServerDiscovery>() }
    single(discoveryHttp) {
        val tls = get<ServerTls>()
        val localNetwork = get<LocalNetworkSockets>()
        discoveryHttpClient(OkHttp) { config { localNetwork.installOn(tls.installOn(this)) } }
    }
    viewModel {
        val http = get<HttpClient>(discoveryHttp)
        val context = androidContext()
        val calls = SignInCalls(get(), SESSION_DEVICE_NAME)
        val localNetwork = get<LocalNetworkPermission>()
        val session = get<MaSession>()
        val end = { unused: Handover -> session.discardToken(unused.server.baseUrl, unused.server.serverId, unused.token) }
        ConnectViewModel(
            session = session,
            serverSource = get(),
            confirmServer = { http.confirmServer(it) },
            serverInfo = { address -> get<DiagnosticsWatch>().checking(address) { onFailure -> http.serverInfo(address, onFailure = onFailure) } },
            newDeviceSignIn = { scope ->
                DeviceSignIn(DeviceSignInServer(), lanAddress = { if (localNetwork.missing) null else lanAddress(context) }, texts = { deviceSignInTexts(context, it) }, calls = calls, end = end, scope = scope)
            },
            newBrowserSignIn = { scope -> BrowserSignIn(calls, get<LoopbackDoor>(), scope, end) },
            calls = calls,
            television = isTelevision(context),
            hasBrowser = hasBrowser(context),
            browserCanKeepNothing = { browserCanKeepNothing(context) },
            deviceName = SESSION_DEVICE_NAME,
            savedState = get(),
            localNetwork = localNetwork,
            watch = get(),
        )
    }
    single { AppReturnLink(scheme = androidContext().packageName) }
    /* One for the whole app: it never lets its port go. */
    single {
        val context = androidContext()
        LoopbackDoor(
            pageAfter = { afterReturnPage(deviceSignInTexts(context, ""), get<AppReturnLink>().next()) },
            pageForOthers = { afterReturnPage(deviceSignInTexts(context, "")) },
            waitForBrowser = context::waitForBrowser,
        )
    }
    single { TagTaps(get(), get(), get(), get()) }
    viewModelOf(::PlaybackViewModel)
    viewModelOf(::HeroViewModel)
    viewModelOf(::AccountsViewModel)
    viewModelOf(::PartyViewModel)
    viewModel { AudioPathViewModel(get<PlayingAudio>().track, get<PlayersRepository>().players, get<PathFixes>().scopes, get<Preferences>().matchOutput, get<Preferences>().highSampleRates, get<Preferences>().streamFormat) }
    viewModel {
        LyricsViewModel(
            nowPlaying = get<SelectedSpeaker>().nowPlaying,
            server = get<MaSession>().state.map { it.baseUrl },
            showLyrics = get<Preferences>().showLyrics,
            newConnections = get<MaSession>().state::newConnections,
            fetch = { itemId, provider -> get<LyricsRepository>().lyrics(itemId, provider).also { lyricsLog.i { it.kind } } },
            accountId = get<MaSession>().run { accounts.map { accountId } },
            preferences = get<Preferences>().accounts,
        )
    }
    viewModel {
        val speaker = get<LocalSpeaker>()
        val selected = get<SelectedSpeaker>()
        val scope = get<CoroutineScope>()
        val http = get<HttpClient>(discoveryHttp)
        val speakerSettings = get<SpeakerSettings>()
        SettingsViewModel(
            session = get(),
            preferences = get(),
            storedSpeakerName = speaker.name,
            ownNowPlaying = selected.ownNowPlaying,
            speakerNameFixed = speakerSettings.nameFixed(selected.ownPlayerId, selected.ownNowPlaying.map { it?.speakerName }.distinctUntilChanged()),
            renameSpeaker = speaker::rename,
            replaceHeldName = { name -> selected.ownPlayerId.value?.let { speakerSettings.replaceHeldName(it, name) } },
            switchSpeaker = { on -> scope.launch { selected.setUseAsSpeaker(on) } },
            serverSource = get(),
            confirmServer = { http.confirmServer(it) },
            localNetwork = get(),
        )
    }
    viewModel { HomeViewModel(homeRows = get<HomeRows>(), library = get<LibraryRepository>(), statistics = get<StatisticsRepository>(), session = get<MaSession>(), changes = get<LibraryMembers>().changes) }
    viewModel { HomeRowsViewModel(get()) }
    viewModel { (listed: Destination.Listed) ->
        val library = get<LibraryRepository>()
        val session = get<MaSession>().state
        val changes = get<LibraryMembers>().changes
        when (listed) {
            is Destination.Row -> HomeRow(listed.itemId, listed.provider, listed.name, subtitle = null).let { row -> RowViewModel(row, { offset, limit -> library.fullRow(row, offset, limit) }, session, changes) }
            is Destination.Folder -> RowViewModel(row = null, library.folderPages(listed.path), session, changes)
        }
    }
    viewModel { LibraryViewModel(library = get<LibraryRepository>(), providers = get<ProvidersRepository>(), preferences = get<Preferences>().accounts, session = get<MaSession>(), changes = get<LibraryMembers>().changes) }
    viewModel { BrowseViewModel(library = get<LibraryRepository>(), providers = get<ProvidersRepository>(), preferences = get<Preferences>().accounts, session = get<MaSession>()) }
    viewModel { StatsViewModel.of(get<StatisticsRepository>(), get<Preferences>(), get<MaSession>(), get<LibraryMembers>().changes) }
    viewModel { SearchViewModel(library = get<LibraryRepository>(), providers = get<ProvidersRepository>(), preferences = get<Preferences>().accounts, session = get<MaSession>(), saved = get<SavedStateHandle>(), changes = get<LibraryMembers>().changes) }
    viewModel { (destination: Destination.Item) ->
        ItemViewModel(
            destination = destination,
            library = get<LibraryRepository>(),
            providers = get<ProvidersRepository>(),
            preferences = get<Preferences>().accounts,
            session = get<MaSession>(),
            changes = get<LibraryMembers>().changes,
        )
    }
    viewModel {
        val source = ReportSource(
            androidContext(), get(), SignInCalls(get(), SESSION_DEVICE_NAME), get(), get(), get(), get(), get(), get(), get(), get(), get(), get(), get(), get(), get(), get(), get(), get(), get(),
        )
        DiagnosticsViewModel(source::ask, source::take, source::reported)
    }
    single { TouchRecord(get()) { playbackLog("Touch").i { it } } }
    single { VolumeKeys(get(), get()) }
    single { VolumeHint(get<SelectedSpeaker>().volumeTarget, get()) }
    single { CarConnected(androidContext(), get()) }
    single {
        val preferences = get<Preferences>().accounts
        CarCatalog(get(), get(), { get<ProvidersRepository>().names.value }) { preferences.of(get<MaSession>().accountId) }
    }
    single { CarPlayback(get(), get(), get(), get(), verify = { get<MaClient>().verify() }, soundsHere = get<LocalSpeaker>().isPlaying, scope = get()) }
    single { CarIds(SharedPreferencesSettings(androidContext().getSharedPreferences("car", Context.MODE_PRIVATE))) }
    single {
        val selected = get<SelectedSpeaker>()
        val preferences = get<Preferences>().accounts
        CarLyrics(selected.ownNowPlaying, { selected.ownPosition() }, get<LyricsRepository>()::lyrics) { itemId, provider ->
            preferences.of(get<MaSession>().accountId).lyricsShift(itemId, provider)
        }
    }
    /* A client of its own: GitHub is no music server, and gets neither its certificates nor its settings. */
    single(releasesHttp) { HttpClient(OkHttp) }
    single {
        AppReleases(
            installed = BuildConfig.VERSION_NAME,
            site = ReleaseSite.github.takeIf { BuildConfig.BUILD_TYPE == "release" && !BuildConfig.PLAY_STORE },
            settings = SharedPreferencesSettings(androidContext().getSharedPreferences("releases", Context.MODE_PRIVATE)),
            enabled = { get<Preferences>().checkForReleases.value },
            online = androidContext()::isOnline,
            fetch = { site -> get<HttpClient>(releasesHttp).releases(site).also { found -> updateLog.i { found?.let { "${it.size} releases listed" } ?: "no usable answer" } } },
            now = System::currentTimeMillis,
        )
    }
    viewModelOf(::NewReleaseViewModel)
    /* The session is looked up only when a connection is made: it needs the clients that need this. */
    single { ServerTls(AndroidClientKeys(androidContext())) { endpoint -> get<MaSession>().certificateFor(endpoint) } }
    single {
        val context = androidContext()
        LocalNetworkPermission(SharedPreferencesSettings(context.getSharedPreferences("preferences", Context.MODE_PRIVATE))) { localNetworkAccess(context) }
    }
    single { LocalNetworkSockets(missing = { get<LocalNetworkPermission>().missing }, sameNetwork = { isOnSameNetwork(androidContext(), it) }) }
}
