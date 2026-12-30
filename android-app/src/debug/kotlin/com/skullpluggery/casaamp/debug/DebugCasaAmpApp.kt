package com.skullpluggery.casaamp.debug

import android.content.Context
import com.russhwolf.settings.SharedPreferencesSettings
import com.skullpluggery.casaamp.CasaAmpApp
import com.skullpluggery.casaamp.core.server.ServerSource
import com.skullpluggery.casaamp.discovery.ServerDiscovery
import org.koin.android.ext.koin.androidContext
import org.koin.dsl.module

private val debugModule = module {
    single {
        val saved = androidContext().getSharedPreferences("debug", Context.MODE_PRIVATE)
        DevServersSwitch(SharedPreferencesSettings(saved, commit = true), BuildFacts.ofThisDevice.isEmulator)
    }
    single<ServerSource> { DebugServerSource(get(), DevServersSource()) { get<ServerDiscovery>() } }
}

class DebugCasaAmpApp : CasaAmpApp() {
    override val modules get() = super.modules + debugModule
}
