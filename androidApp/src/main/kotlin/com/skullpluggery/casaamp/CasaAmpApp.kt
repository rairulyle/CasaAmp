package com.skullpluggery.casaamp

import android.app.Application
import co.touchlab.kermit.Logger
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.svg.SvgDecoder
import com.skullpluggery.casaamp.core.playback.SelectedSpeaker
import com.skullpluggery.casaamp.core.providers.ProvidersRepository
import com.skullpluggery.casaamp.core.session.MaSession
import com.skullpluggery.casaamp.di.appModule
import com.skullpluggery.casaamp.playback.LocalSpeaker
import com.skullpluggery.casaamp.playback.LocalSpeakerStatus
import com.skullpluggery.casaamp.playback.PresenceDriver
import com.skullpluggery.casaamp.playback.playbackLog
import com.skullpluggery.casaamp.ui.common.ProviderIconFetcher
import com.skullpluggery.casaamp.ui.common.ProviderIconKeyer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import org.koin.android.ext.android.get
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin

class CasaAmpApp : Application(), SingletonImageLoader.Factory {
    override fun onCreate() {
        super.onCreate()
        // The audio module can log the server's host when a connection fails: keep it out of release logs.
        if (!BuildConfig.APP_LOGS) Logger.setLogWriters(emptyList())
        startKoin {
            androidContext(this@CasaAmpApp)
            modules(appModule)
        }
        get<MaSession>().start()
        val scope = get<CoroutineScope>()
        val speaker = get<LocalSpeaker>()
        val selected = get<SelectedSpeaker>()
        get<PresenceDriver>().presence.onEach { speaker.setWanted(it.wanted) }.launchIn(scope)
        speaker.status.map { it is LocalSpeakerStatus.Unavailable }.onEach(selected::setOwnSpeakerGaveUp).launchIn(scope)
        selected.waitingForOwn.onEach { playbackLog("Selection").i { "default speaker waits for this TV: $it" } }.launchIn(scope)
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader = ImageLoader.Builder(context)
        .components {
            add(SvgDecoder.Factory())
            add(ProviderIconKeyer())
            add(ProviderIconFetcher.Factory { get<ProvidersRepository>() })
        }
        .build()
}
