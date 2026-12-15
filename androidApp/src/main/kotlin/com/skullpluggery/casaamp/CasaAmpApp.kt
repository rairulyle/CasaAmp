package com.skullpluggery.casaamp

import android.app.Application
import android.content.pm.ApplicationInfo
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import co.touchlab.kermit.Logger
import com.skullpluggery.casaamp.core.session.MaSession
import com.skullpluggery.casaamp.di.appModule
import com.skullpluggery.casaamp.playback.LocalSpeaker
import org.koin.android.ext.android.get
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin

class CasaAmpApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // The audio module can log the server's host when a connection fails: keep it out of release logs.
        if (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE == 0) Logger.setLogWriters(emptyList())
        startKoin {
            androidContext(this@CasaAmpApp)
            modules(appModule)
        }
        get<MaSession>().start()
        val speaker = get<LocalSpeaker>()
        ProcessLifecycleOwner.get().lifecycle.addObserver(
            object : DefaultLifecycleObserver {
                override fun onStart(owner: LifecycleOwner) = speaker.setWanted(true)

                override fun onStop(owner: LifecycleOwner) = speaker.setWanted(false)
            },
        )
    }
}
