package com.skullpluggery.casaamp

import android.app.Application
import com.skullpluggery.casaamp.core.session.MaSession
import com.skullpluggery.casaamp.di.appModule
import org.koin.android.ext.android.get
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin

class CasaAmpApp : Application() {
    override fun onCreate() {
        super.onCreate()
        startKoin {
            androidContext(this@CasaAmpApp)
            modules(appModule)
        }
        get<MaSession>().start()
    }
}
