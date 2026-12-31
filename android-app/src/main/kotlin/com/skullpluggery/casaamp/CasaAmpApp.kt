package com.skullpluggery.casaamp

import android.app.Application
import android.util.Xml
import co.touchlab.kermit.Logger
import co.touchlab.kermit.platformLogWriter
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.serviceLoaderEnabled
import com.skullpluggery.casaamp.core.api.MaClient
import com.skullpluggery.casaamp.core.diagnostics.DiagnosticsWatch
import com.skullpluggery.casaamp.core.model.onUnreadable
import com.skullpluggery.casaamp.core.network.LocalNetworkPermission
import com.skullpluggery.casaamp.core.network.LocalNetworkSockets
import com.skullpluggery.casaamp.core.playback.SelectedSpeaker
import com.skullpluggery.casaamp.core.players.PlayersRepository
import com.skullpluggery.casaamp.core.prefs.Preferences
import com.skullpluggery.casaamp.core.providers.ProvidersRepository
import com.skullpluggery.casaamp.core.queues.QueuesRepository
import com.skullpluggery.casaamp.core.session.MaSession
import com.skullpluggery.casaamp.core.session.accountEnds
import com.skullpluggery.casaamp.core.statistics.rememberStatistics
import com.skullpluggery.casaamp.core.tls.ServerTls
import com.skullpluggery.casaamp.di.appModule
import com.skullpluggery.casaamp.diagnostics.CrashFile
import com.skullpluggery.casaamp.diagnostics.keepCrashes
import com.skullpluggery.casaamp.playback.LocalSpeaker
import com.skullpluggery.casaamp.playback.LocalSpeakerStatus
import com.skullpluggery.casaamp.playback.PresenceDriver
import com.skullpluggery.casaamp.playback.RingLogWriter
import com.skullpluggery.casaamp.playback.ServiceHold
import com.skullpluggery.casaamp.playback.playbackLog
import com.skullpluggery.casaamp.ui.common.ProviderIconFetcher
import com.skullpluggery.casaamp.ui.common.ProviderIconKeyer
import com.skullpluggery.casaamp.ui.common.forgetProviderIcons
import com.skullpluggery.casaamp.ui.common.isAcceptableSvgIcon
import com.skullpluggery.casaamp.update.thisBuild
import com.skullpluggery.casaamp.widget.PlaybackWidgets
import com.skullpluggery.casaamp.widget.hasHomeScreenWidgets
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus
import okhttp3.OkHttpClient
import org.koin.android.ext.android.get
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin
import org.koin.core.module.Module
import kotlin.random.Random

open class CasaAmpApp : Application(), SingletonImageLoader.Factory {
    protected open val modules: List<Module> = listOf(appModule)

    override fun onCreate() {
        super.onCreate()
        /* kotlin.random.Random initialises lazily, and two threads doing it at once (the audio link's
           crypto here and the first WebSocket nonce on a network thread) can deadlock at start. */
        Random.nextInt()
        onUnreadable = { type, count -> playbackLog("Decoding").w { "$count unreadable $type left out" } }
        startKoin {
            androidContext(this@CasaAmpApp)
            modules(this@CasaAmpApp.modules)
        }
        // The audio module can log the server's host when a connection fails: keep it out of release logs.
        Logger.setLogWriters(listOfNotNull(platformLogWriter().takeIf { BuildConfig.APP_LOGS }, RingLogWriter(get())))
        get<CrashFile>().keepCrashes(get(), thisBuild.identity, System::currentTimeMillis)
        val preferences = get<Preferences>()
        val session = get<MaSession>()
        val selected = get<SelectedSpeaker>()
        get<DiagnosticsWatch>().follow(get(), get<MaClient>().state, session.state, selected.selected, get<PlayersRepository>().players, get<QueuesRepository>().queues, get<QueuesRepository>().stoppedEarly)
        get<LocalNetworkPermission>().state.map { it.access }.distinctUntilChanged().onEach { playbackLog("Permission").i { "local network: $it" } }.launchIn(get<CoroutineScope>())
        session.start(autoSignIn = preferences.autoSignIn.value)
        val scope = get<CoroutineScope>()
        get<LocalNetworkPermission>().allowed.onEach { session.localNetworkAllowed() }.launchIn(scope)
        /* Only now are the accounts loaded; at once and on the main thread, where every choice is made. */
        session.accounts.onEach(preferences.accounts::accountsChanged).launchIn(scope + Dispatchers.Main.immediate)
        /* After the accounts, so an account that gets a new id takes its choices along first. */
        session.state.onEach { preferences.accounts.rememberStatistics(it, session.accounts.value) }.launchIn(scope + Dispatchers.Main.immediate)
        val speaker = get<LocalSpeaker>()
        get<PresenceDriver>().presence.onEach { speaker.setWanted(it.wanted) }.launchIn(scope)
        speaker.status.map { it is LocalSpeakerStatus.Unavailable }.onEach(selected::setOwnSpeakerGaveUp).launchIn(scope)
        accountEnds(session.state, session.accounts)
            .onEach { forgetProviderIcons(SingletonImageLoader.get(this)) }.launchIn(scope)
        selected.waitingForOwn.onEach { playbackLog("Selection").i { "default speaker waits for this device: $it" } }.launchIn(scope)
        scope.launch(Dispatchers.Main) { ServiceHold.of(this@CasaAmpApp).follow(get<PresenceDriver>().serviceWanted) }
        if (hasHomeScreenWidgets(this)) get<PlaybackWidgets>().start()
    }

    /* No service loader, so only the components added here load images: svg icons are drawn by their own fetcher. */
    override fun newImageLoader(context: PlatformContext): ImageLoader = ImageLoader.Builder(context)
        .serviceLoaderEnabled(false)
        .components {
            add(OkHttpNetworkFetcherFactory({ get<LocalNetworkSockets>().installOn(get<ServerTls>().installOn(OkHttpClient.Builder())).build() }))
            add(ProviderIconKeyer())
            add(ProviderIconFetcher.Factory({ get<ProvidersRepository>() }) { isAcceptableSvgIcon(it, Xml.newPullParser()) })
        }
        .build()
}
